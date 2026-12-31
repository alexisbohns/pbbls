package app.pbbls.android.features.path

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.storedNothing
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.PebbleEdit
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.ui.momentWriteErrorRes
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sentence.SentenceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "edit-pebble"

sealed interface EditPebbleUiState {
    data object Loading : EditPebbleUiState

    /** The load failed, or the moment carries no pebble of yours to edit. */
    data object Error : EditPebbleUiState

    data class Content(
        /** The answers as they stand, and the question the sentence is at. */
        val sentence: SentenceState,
        /** All of the pebble's, however many; a pick leaves one. */
        val collectionIds: List<String>,
        /**
         * What the server may hold: the pebble as it was read, then every edit whose answer was lost. An edit that differs
         * from none of them changes nothing.
         */
        val possible: List<PebbleEdit>,
        /** The pebble's collections as read: their names show before the account's list has loaded. */
        val storedCollections: List<PebbleCollection> = emptyList(),
        /** The derived glyph the header stone draws; it follows the saved pebble, not the answers. */
        val glyph: PebbleGlyph? = null,
        /** The preview's stone is this pebble's. */
        val pebbleId: String,
        val momentName: String? = null,
        /** Who was there, shown over the sentence. Nothing here changes them. */
        val peopleIds: List<String> = emptyList(),
        /** The sentence is over the page. */
        val isSentenceOpen: Boolean = false,
        /** The question it was opened at: back from there is the page. */
        val openedAt: SentenceQuestion = SentenceQuestion.DURATION,
        @StringRes val saveErrorRes: Int? = null,
        /** How many saves failed: one that fails like the last is said again. */
        val saveFailures: Int = 0,
        /** Leaving would lose a change: the question is up. */
        val asksToLeave: Boolean = false,
        /** Deleted on another device, or replaced: nothing here can be saved any more. */
        val isGone: Boolean = false,
    ) : EditPebbleUiState {
        val edited: PebbleEdit get() = PebbleEdit(sentence.draft, collectionIds)

        val isSaving: Boolean get() = sentence.phase != SentencePhase.OPEN

        /** A save got no answer, so the server may hold what it sent. */
        val isUnsure: Boolean get() = possible.size > 1

        val isChanged: Boolean get() = possible.any(edited::differsFrom)

        /** The four answers (D2), and something to save. */
        val canSave: Boolean get() = !isSaving && !isGone && sentence.draft.isComplete && isChanged
    }
}

sealed interface EditPebbleEffect {
    data class Haptic(
        val flavor: TapHaptic,
    ) : EditPebbleEffect

    data object Saved : EditPebbleEffect

    data object Dismissed : EditPebbleEffect
}

/**
 * Edit pebble (R5, F24): the sentence and the collection, written with `complete_pebble` and nothing else. The photo, the
 * words, who was there and who sees it are the moment's. No draft is kept on the phone, and no ceremony plays.
 *
 * Only the answers that changed are sent, so what another device changed meanwhile stays. The pebble is looked for just
 * before: `complete_pebble` would make a new one in place of one deleted since.
 *
 * The write and its follow-ups run under `NonCancellable`: popping the entry
 * must not abort a request the server may already have accepted (#852), and
 * the karma notify and the achievement check hang off it and are not repeated.
 */
@HiltViewModel
class EditPebbleViewModel
    @Inject
    constructor(
        private val moments: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val karma: KarmaNotificationService,
        private val achievements: AchievementsServicing,
        private val haptics: HapticsPreference,
        private val refs: ReferenceDataServicing,
        time: TimeSource,
    ) : ViewModel() {
        private val effectsOut = UiEffects<EditPebbleEffect>(viewModelScope)
        val effects: Flow<EditPebbleEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23): the screen asks it at each buzz, so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        private val model = SentenceModel(haptic = { effectsOut.emit(EditPebbleEffect.Haptic(it)) }, time = time)

        private val _uiState = MutableStateFlow<EditPebbleUiState>(EditPebbleUiState.Loading)
        val uiState: StateFlow<EditPebbleUiState> = _uiState.asStateFlow()

        private var loadedMomentId: String? = null

        private val now: () -> TimeMark = time::markNow
        private var closedAt: TimeMark? = null

        /** The total before the first try: trying again still says what the edit earned. */
        private var karmaBefore: Int? = null

        /** The end of a double press on the way out of the sentence: Cancel and Save stand where back and ✕ were. */
        private val justClosed: Boolean get() = closedAt?.let { it.elapsedNow() < SentenceModel.SETTLE } == true

        /** With the sentence's last word, which [uiState] may not have yet. */
        private val content: EditPebbleUiState.Content?
            get() = (_uiState.value as? EditPebbleUiState.Content)?.copy(sentence = model.state.value)

        /** Null while the page is not there to be pressed. */
        private val page: EditPebbleUiState.Content?
            get() = content?.takeUnless { it.isSaving || it.isSentenceOpen || justClosed }

        init {
            viewModelScope.launch {
                model.state.collect { sentence ->
                    updateContent { shown ->
                        // A failure is about the answers that were sent.
                        shown.copy(
                            sentence = sentence,
                            saveErrorRes = shown.saveErrorRes.takeIf { shown.isGone || sentence.draft == shown.sentence.draft },
                        )
                    }
                }
            }
        }

        /** Every answer goes through the machine (M58 D4). */
        fun machine(): SentenceModel = model

        /** Guarded: a rotation re-runs the screen's `LaunchedEffect` and must not discard edits. */
        fun start(momentId: String) {
            if (loadedMomentId == momentId) return
            loadedMomentId = momentId
            load(momentId)
        }

        fun retry() = loadedMomentId?.let { load(it) }

        private fun load(momentId: String) {
            _uiState.value = EditPebbleUiState.Loading
            viewModelScope.launch {
                runCatchingCancellable { moments.loadMoment(momentId) }
                    .fold(
                        onSuccess = { detail ->
                            _uiState.value =
                                detail.pebble?.let { contentOf(detail, it) } ?: run {
                                    // A stale menu or key: the read page offers Edit pebble only with a pebble.
                                    Log.e(TAG, "moment $momentId has no pebble to edit")
                                    EditPebbleUiState.Error
                                }
                        },
                        onFailure = {
                            logFailure(TAG, "edit pebble load failed", it)
                            _uiState.value = EditPebbleUiState.Error
                        },
                    )
            }
        }

        private fun contentOf(
            detail: MomentDetail,
            pebble: MomentPebble,
        ): EditPebbleUiState.Content {
            val stored = PebbleEdit.from(pebble)
            model.restore(stored.sentence)
            return EditPebbleUiState.Content(
                sentence = model.state.value,
                collectionIds = stored.collectionIds,
                possible = listOf(stored),
                storedCollections = pebble.collections,
                glyph = pebble.glyph,
                pebbleId = pebble.id,
                momentName = detail.name?.takeIf { it.isNotBlank() },
                peopleIds = detail.people.map { it.id },
            )
        }

        // --- the page ---

        fun openAt(question: SentenceQuestion) {
            page ?: return
            if (!model.openAt(question)) return
            updateContent { it.copy(isSentenceOpen = true, openedAt = question) }
        }

        /** One in place of all, or none. */
        fun pickCollection(id: String?) {
            page ?: return
            updateContent { it.copy(collectionIds = listOfNotNull(id), saveErrorRes = it.saveErrorRes.takeIf { _ -> it.isGone }) }
        }

        fun cancel() {
            if (_uiState.value !is EditPebbleUiState.Content) return leave()
            val state = page ?: return
            // Of a pebble that is gone, nothing is left to keep.
            if (state.isChanged && !state.isGone) updateContent { it.copy(asksToLeave = true) } else leave()
        }

        fun keepEditing() = updateContent { it.copy(asksToLeave = false) }

        fun discard() {
            if (content?.isSaving != true) leave()
        }

        // --- over the page ---

        /** Closes the list, walks back to the question the sentence was opened at, closes it, then leaves the page. */
        fun back() {
            val state = content
            when {
                state?.isSentenceOpen != true -> cancel()
                !model.back(first = state.openedAt) -> close()
            }
        }

        /** Back to the page from any question; the answers stay. */
        fun close() {
            val state = content ?: return
            if (state.isSaving || !state.isSentenceOpen) return
            closedAt = now()
            updateContent { it.copy(isSentenceOpen = false) }
        }

        // --- the save ---

        /** From the page or from the last question. With nothing changed it only leaves. */
        fun save() {
            val state = content ?: return
            val momentId = loadedMomentId ?: return
            if (state.isGone || (!state.isSentenceOpen && justClosed) || !model.beginSending()) return
            if (!state.isChanged) {
                model.cancelSending()
                return leave()
            }
            viewModelScope.launch {
                withContext(NonCancellable) {
                    // R13, iOS's method: `complete_pebble` records a row only when the total
                    // moves, so the newest row may be an older save's. The difference is this one's.
                    val before = karmaBefore ?: writes.karmaTotal(state.pebbleId).also { karmaBefore = it }
                    runCatchingCancellable {
                        // Last before the write.
                        if (moments.loadMoment(momentId).pebble?.id != state.pebbleId) throw PebbleGone()
                        write(momentId, state)
                    }.fold(
                        onSuccess = {
                            val after = writes.karmaTotal(state.pebbleId)
                            if (before != null && after != null && after > before) {
                                karma.notifyEarned(after - before, KarmaReason.PEBBLE_ENRICHED)
                            }
                            // An edit can newly qualify an emotion_first badge; once per complete_pebble (A-7).
                            achievements.fireCheck()
                            model.done()
                            effectsOut.emit(EditPebbleEffect.Saved)
                        },
                        onFailure = { failure ->
                            logFailure(TAG, "saving the pebble failed", failure)
                            fail(failure)
                        },
                    )
                }
            }
        }

        /** Throws unless the pebble holds [state]'s answers: without a verdict only the answer may be lost, so it is read once. */
        private suspend fun write(
            momentId: String,
            state: EditPebbleUiState.Content,
        ) {
            val payload = PebbleCompletePayload.edit(momentId, state.edited, state.possible)
            runCatchingCancellable { writes.completePebble(payload) }.onFailure { failure ->
                if (failure.toDataError().storedNothing()) throw failure
                updateContent { it.copy(possible = it.possible + state.edited) }
                val found =
                    runCatchingCancellable { moments.loadMoment(momentId).pebble }
                        .onFailure { logFailure(TAG, "the check after a lost answer failed", it, Log.WARN) }
                        .getOrNull()
                if (found == null || found.id != state.pebbleId || !payload.isHeldBy(found)) throw failure
            }
        }

        /** Every answer stays, for another try, unless there is nothing left to save them to. */
        private suspend fun fail(failure: Throwable) {
            val error = failure.toDataError()
            val gone =
                when {
                    failure is PebbleGone || error in NEEDS_OF_A_NEW_PEBBLE -> R.string.pebble_error_gone
                    failure is NoSuchElementException || error in NO_MOMENT -> R.string.moment_error_not_found
                    else -> null
                }
            if (error == DataError.Conflict("collection_not_owned")) dropCollectionsIfGone()
            updateContent {
                it.copy(
                    saveErrorRes = gone ?: momentWriteErrorRes(error),
                    saveFailures = it.saveFailures + 1,
                    isGone = gone != null,
                )
            }
            model.sendingFailed()
        }

        /** The server refused what was picked. Off a fresh list it is gone, and the pebble keeps the ones it has. */
        private suspend fun dropCollectionsIfGone() {
            if (!refs.refreshCollections()) return
            val known = refs.collections.map { it.id }
            updateContent { state ->
                if (known.containsAll(state.collectionIds)) state else state.copy(collectionIds = state.possible.first().collectionIds)
            }
        }

        private fun leave() = effectsOut.emit(EditPebbleEffect.Dismissed)

        private inline fun updateContent(crossinline block: (EditPebbleUiState.Content) -> EditPebbleUiState.Content) =
            _uiState.update { if (it is EditPebbleUiState.Content) block(it) else it }

        /** No pebble on the moment any more, or another one. */
        private class PebbleGone : Exception()

        private companion object {
            /** Asked for only where there is no pebble to change: it went during the write. */
            val NEEDS_OF_A_NEW_PEBBLE =
                setOf("pebble_needs_emotion", "pebble_needs_valence", "pebble_needs_domain").map(DataError::Conflict)
            val NO_MOMENT = listOf(DataError.NotFound, DataError.Conflict("moment_not_found"))
        }
    }
