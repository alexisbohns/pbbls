package app.pbbls.android.features.path.people

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.CompleteSnapshotStoring
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.storedNothing
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.changedPeople
import app.pbbls.android.core.model.settledPeople
import app.pbbls.android.core.model.touchedPeople
import app.pbbls.android.core.ui.momentWriteErrorRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val TAG = "who-was-there"

/** The open "Who was there?" sheet. The choice itself is the chooser's until Done. */
data class WhoWasThereState(
    val momentId: String,
    val pebbleId: String?,
    /** The people the choice started from. */
    val before: List<SoulRef>,
    /** Whoever a write without an answer added or took off: it may still land, so until one is answered every Done writes. */
    val unsure: Set<String> = emptySet(),
    /** The moment could not be read since that write: what the page shows may be old. */
    val isUnread: Boolean = false,
    val isSaving: Boolean = false,
    /** The last Done failed: the choice stands, and the button retries. */
    @StringRes val errorRes: Int? = null,
)

sealed interface WhoWasThereEffect {
    /** `set_moment_souls` landed. */
    data class Saved(
        val momentId: String,
        val people: List<SoulRef>,
    ) : WhoWasThereEffect

    /** A write did not land, and the moment read again has [people]. */
    data class Reread(
        val momentId: String,
        val people: List<SoulRef>,
    ) : WhoWasThereEffect

    /** The sheet closed on a write that may have landed: what the page shows may be old. */
    data class Unknown(
        val momentId: String,
    ) : WhoWasThereEffect

    /** The moment itself is gone, deleted on another device. */
    data class MomentGone(
        val momentId: String,
    ) : WhoWasThereEffect
}

/** Who was at a moment, for the opened page's row (#1871), with or without a pebble. Scoped to the page's entry. */
@HiltViewModel
class WhoWasThereViewModel
    @Inject
    constructor(
        private val reads: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val refs: ReferenceDataServicing,
        private val snapshots: CompleteSnapshotStoring,
        private val supabase: SupabaseServicing,
        private val karma: KarmaNotificationService,
        private val achievements: AchievementsServicing,
        private val haptics: HapticsPreference,
    ) : ViewModel() {
        private val _sheet = MutableStateFlow<WhoWasThereState?>(null)

        /** The open sheet; null when there is none. */
        val sheet: StateFlow<WhoWasThereState?> = _sheet.asStateFlow()

        private val effectsOut = UiEffects<WhoWasThereEffect>(viewModelScope)
        val effects: Flow<WhoWasThereEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23). */
        val hapticsOn: Boolean get() = haptics.isOn

        fun open(detail: MomentDetail) {
            if (_sheet.value != null) return
            _sheet.value = WhoWasThereState(detail.id, detail.pebble?.id, detail.people)
        }

        /** Ignored while a save runs: what it did must be said. */
        fun close() {
            val state = _sheet.value ?: return
            if (state.isSaving) return
            _sheet.value = null
            if (state.isUnread) effectsOut.emit(WhoWasThereEffect.Unknown(state.momentId))
        }

        /** A person created from the chooser can earn a badge. */
        fun onAchievementCheck() = achievements.fireCheck()

        /**
         * Done with [chosen]. The same people write nothing. `set_moment_souls` replaces the whole set and the page may be old,
         * so the moment is read first, only the change made here is applied to it, and nothing is written when that read fails.
         */
        fun save(chosen: List<String>) {
            val opened = _sheet.value ?: return
            if (opened.isSaving) return
            if (opened.unsure.isEmpty() && chosen.toSet() == opened.before.ids().toSet()) {
                _sheet.value = null
                return
            }
            _sheet.value = opened.copy(isSaving = true, errorRes = null)
            viewModelScope.launch { withContext(NonCancellable) { write(opened, chosen) } }
        }

        private suspend fun write(
            opened: WhoWasThereState,
            chosen: List<String>,
        ) {
            val now =
                readPeople(opened.momentId).getOrElse {
                    if (it is NoSuchElementException) {
                        gone(opened.momentId)
                    } else {
                        _sheet.value = opened.copy(errorRes = momentWriteErrorRes(it.toDataError()))
                    }
                    return
                }
            val state = opened.settledOn(now)
            val people = named(changedPeople(state.before.ids(), chosen, now.ids()), state.before + now)
            if (state.unsure.isEmpty() && people.ids().toSet() == now.ids().toSet()) {
                saved(state, now, people, karmaBefore = null)
                return
            }
            // An old pebble is brought up to the karma scale by this write: the difference is this one's, as Edit pebble's.
            val karmaBefore = state.pebbleId?.let { writes.karmaTotal(it) }
            runCatchingCancellable { writes.setMomentSouls(state.momentId, people.ids()) }
                .onSuccess { saved(state, now, people, karmaBefore) }
                .onFailure { onSaveFailed(state, chosen, karmaBefore, it) }
        }

        /** The moment's people now; a failure is a [NoSuchElementException] when there is no such moment any more. */
        private suspend fun readPeople(momentId: String): Result<List<SoulRef>> =
            runCatchingCancellable { reads.loadMoment(momentId).people }
                .onFailure { Log.w(TAG, "the moment's people could not be read", it) }

        /** The choice starts from what [now] says of the writes that had no answer. */
        private fun WhoWasThereState.settledOn(now: List<SoulRef>): WhoWasThereState {
            val known = (before + now).associateBy { it.id }
            return copy(before = settledPeople(before.ids(), unsure, now.ids()).mapNotNull { known[it] }, isUnread = false)
        }

        /**
         * [ids] with their names, by name, as the view answers them. Nobody is left out for want of a cached name: the server
         * refuses who is gone, and the chooser then drops them.
         */
        private suspend fun named(
            ids: List<String>,
            seen: List<SoulRef>,
        ): List<SoulRef> {
            fun names() = seen.associate { it.id to it.name } + refs.souls.associate { it.id to it.name }
            // A refresh read before someone was created may have taken them out of the cache.
            if (ids.any { it !in names() }) refs.refreshSouls()
            val names = names()
            return ids.map { SoulRef(it, names[it].orEmpty()) }.sortedBy { it.name.lowercase() }
        }

        private fun gone(momentId: String) {
            _sheet.value = null
            effectsOut.emit(WhoWasThereEffect.MomentGone(momentId))
        }

        private suspend fun saved(
            state: WhoWasThereState,
            now: List<SoulRef>,
            people: List<SoulRef>,
            karmaBefore: Int?,
        ) {
            forgetInDraft(state, now + people)
            _sheet.value = null
            effectsOut.emit(WhoWasThereEffect.Saved(state.momentId, people))
            state.pebbleId?.let { settlePebble(it, karmaBefore) }
        }

        private suspend fun settlePebble(
            pebbleId: String,
            karmaBefore: Int?,
        ) {
            val karmaAfter = writes.karmaTotal(pebbleId)
            if (karmaBefore != null && karmaAfter != null && karmaAfter > karmaBefore) {
                karma.notifyEarned(karmaAfter - karmaBefore, KarmaReason.PEBBLE_ENRICHED)
            }
            achievements.fireCheck()
        }

        /** The moment's half-made pebble adds its people to the moment's: it must not bring back someone just taken off. */
        private fun forgetInDraft(
            state: WhoWasThereState,
            saved: List<SoulRef>,
        ) {
            val owner =
                supabase.session
                    ?.user
                    ?.id ?: return
            val draft = snapshots.load(state.momentId, owner) ?: return
            val settled = (state.before + saved).map { it.id }.toSet()
            val left = draft.soulIds.filterNot { it in settled }
            if (left != draft.soulIds) snapshots.save(state.momentId, owner, draft.copy(soulIds = left))
        }

        private suspend fun onSaveFailed(
            state: WhoWasThereState,
            chosen: List<String>,
            karmaBefore: Int?,
            failure: Throwable,
        ) {
            Log.e(TAG, "set_moment_souls failed", failure)
            val error = failure.toDataError()
            if (error == DataError.NotFound) {
                gone(state.momentId)
                return
            }
            if (error.storedNothing()) {
                // The chooser drops whoever the fresh list no longer has, and keeps the others for the next Done.
                if (error == DataError.Conflict(SOUL_NOT_OWNED)) refs.refreshSouls()
                _sheet.value = state.copy(isSaving = false, errorRes = momentWriteErrorRes(error))
                return
            }
            // No answer: the write may have landed, or may yet. The moment itself can say the first.
            val unsure = state.copy(unsure = state.unsure + touchedPeople(state.before.ids(), chosen))
            val now = readPeople(state.momentId).getOrNull()
            val settled = now?.let { unsure.settledOn(it) }
            if (now != null && settled?.before?.ids()?.toSet() == chosen.toSet()) {
                saved(settled, now, now, karmaBefore)
                return
            }
            if (now != null) effectsOut.emit(WhoWasThereEffect.Reread(state.momentId, now))
            _sheet.value = (settled ?: unsure.copy(isUnread = true)).copy(isSaving = false, errorRes = momentWriteErrorRes(error))
        }

        private companion object {
            const val SOUL_NOT_OWNED = "soul_not_owned"
        }
    }

private fun List<SoulRef>.ids(): List<String> = map { it.id }
