package app.pbbls.android.features.path.people

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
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
    /** The people the moment holds, as last read. */
    val now: List<SoulRef> = before,
    /** The set a write sent without hearing back, until the moment is read again. */
    val lost: List<SoulRef>? = null,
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
            if (state.lost != null) effectsOut.emit(WhoWasThereEffect.Unknown(state.momentId))
        }

        /** A person created from the chooser can earn a badge. */
        fun onAchievementCheck() = achievements.fireCheck()

        /**
         * Done with [chosen]. The same people write nothing. `set_moment_souls` replaces the whole set, so after an answer
         * that was lost the moment is read again first, and nothing is written when that fails.
         */
        fun save(chosen: List<String>) {
            val opened = _sheet.value ?: return
            if (opened.isSaving) return
            if (opened.lost == null && chosen.toSet() == opened.before.ids().toSet()) {
                _sheet.value = null
                return
            }
            _sheet.value = opened.copy(isSaving = true, errorRes = null)
            viewModelScope.launch {
                withContext(NonCancellable) {
                    // An old pebble is brought up to the karma scale by this write: the difference is this one's, as Edit pebble's.
                    val karmaBefore = opened.pebbleId?.let { writes.karmaTotal(it) }
                    val state = if (opened.lost == null) opened else reread(opened, opened.lost)
                    if (state == null) {
                        _sheet.value = opened.copy(errorRes = R.string.moment_save_error_generic)
                        return@withContext
                    }
                    val people = peopleFor(state, chosen)
                    if (people.ids().toSet() == state.now.ids().toSet()) {
                        saved(state, people, karmaBefore)
                        return@withContext
                    }
                    runCatchingCancellable { writes.setMomentSouls(state.momentId, people.ids()) }
                        .onSuccess { saved(state, people, karmaBefore) }
                        .onFailure { onSaveFailed(state, chosen, people, karmaBefore, it) }
                }
            }
        }

        /** The whole set to send for [chosen], by name, as the view answers it. */
        private fun peopleFor(
            state: WhoWasThereState,
            chosen: List<String>,
        ): List<SoulRef> {
            // Nobody is left out for want of a cached name: the server refuses who is gone, and the chooser then drops them.
            val names = (state.before + state.now).associate { it.id to it.name } + refs.souls.associate { it.id to it.name }
            return changedPeople(state.before.ids(), chosen, state.now.ids())
                .map { SoulRef(it, names[it].orEmpty()) }
                .sortedBy { it.name.lowercase() }
        }

        /** [state] after the moment was read again, a write of [lost] having had no answer; null when the read failed. */
        private suspend fun reread(
            state: WhoWasThereState,
            lost: List<SoulRef>,
        ): WhoWasThereState? {
            val now =
                runCatchingCancellable { reads.loadMoment(state.momentId).people }
                    .onFailure { Log.w(TAG, "the people could not be read again", it) }
                    .getOrNull() ?: return null
            val known = (state.before + lost + now).associateBy { it.id }
            val start = settledPeople(state.before.ids(), lost.ids(), now.ids()).mapNotNull { known[it] }
            return state.copy(before = start, now = now, lost = null)
        }

        private suspend fun saved(
            state: WhoWasThereState,
            people: List<SoulRef>,
            karmaBefore: Int?,
        ) {
            forgetInDraft(state, people)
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
            val settled = (state.before + state.now + saved).map { it.id }.toSet()
            val left = draft.soulIds.filterNot { it in settled }
            if (left != draft.soulIds) snapshots.save(state.momentId, owner, draft.copy(soulIds = left))
        }

        private suspend fun onSaveFailed(
            state: WhoWasThereState,
            chosen: List<String>,
            sent: List<SoulRef>,
            karmaBefore: Int?,
            failure: Throwable,
        ) {
            Log.e(TAG, "set_moment_souls failed", failure)
            val error = failure.toDataError()
            if (error == DataError.NotFound) {
                _sheet.value = null
                effectsOut.emit(WhoWasThereEffect.MomentGone(state.momentId))
                return
            }
            if (error.storedNothing()) {
                // The chooser drops whoever the fresh list no longer has, and keeps the others for the next Done.
                if (error == DataError.Conflict(SOUL_NOT_OWNED)) refs.refreshSouls()
                _sheet.value = state.copy(isSaving = false, errorRes = momentWriteErrorRes(error))
                return
            }
            // No answer: the write may have landed. Only the moment itself can say.
            val settled = reread(state, sent)
            if (settled != null && changedPeople(settled.before.ids(), chosen, settled.now.ids()).toSet() == settled.now.ids().toSet()) {
                saved(settled, settled.now, karmaBefore)
                return
            }
            if (settled != null) effectsOut.emit(WhoWasThereEffect.Reread(state.momentId, settled.now))
            _sheet.value = (settled ?: state.copy(lost = sent)).copy(isSaving = false, errorRes = momentWriteErrorRes(error))
        }

        private companion object {
            const val SOUL_NOT_OWNED = "soul_not_owned"
        }
    }

private fun List<SoulRef>.ids(): List<String> = map { it.id }
