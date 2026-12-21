package app.pbbls.android.features.path.complete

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
import app.pbbls.android.core.data.RecordFlowMemorying
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.KnownDraftIds
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PebbleAnswers
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.ui.momentWriteErrorRes
import app.pbbls.android.core.ui.momentWriteKnownErrorRes
import app.pbbls.android.features.path.ComposerMedia
import app.pbbls.android.features.path.PathFocusRequests
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import javax.inject.Inject

private const val TAG = "complete-flow"

/** The read before a write waits this long: a slow network must not hold a pebble up. */
private const val PRE_WRITE_READ_TIMEOUT_MS = 3_000L

/** Long enough that tapping through tiles does not thrash SharedPreferences. */
internal const val AUTOSAVE_DEBOUNCE_MS = 800L

sealed interface CompleteFlowEffect {
    data class Haptic(
        val flavor: TapHaptic,
    ) : CompleteFlowEffect

    data object Dismiss : CompleteFlowEffect
}

data class CompleteFlowUiState(
    val flow: CompleteFlowState = CompleteFlowState(),
    /** For the end screen. Null until loaded, and on a photo-only moment: [isMomentLoaded] tells which. */
    val momentName: String? = null,
    /** The moment has been read: until then the end screen shows no name at all, never "Untitled" for a beat. */
    val isMomentLoaded: Boolean = false,
    /** The moment's day, for the end screen's week. Null until loaded. */
    val happenedAt: OffsetDateTime? = null,
    /**
     * The moment already has words. True until the read says otherwise, so "Add a few words" is never
     * offered on a guess: it shows only once the moment has loaded and has none.
     */
    val hasWords: Boolean = true,
    /** One edit of the finished pebble is in flight: the end screen's rows sit out. */
    val isEditing: Boolean = false,
    /** The last edit failed; the old value stays. Cleared by the next edit. */
    @StringRes val editErrorRes: Int? = null,
    /**
     * No completed pebble on the account, read once after the restore (D8). False until that read
     * settles, and false for good when there is no session, the flag says the sheet was seen, or the
     * read failed: a quiet branch must never rest on an empty read (`200 []` under RLS).
     */
    val isFirstPebble: Boolean = false,
    /** The valence help sheet is up: opened by itself over a first pebble, or by the callout. */
    val valenceHelpOpen: Boolean = false,
    /** The Life screen's RECENT row (D10): the ids this account last picked there, newest first. Read once at start. */
    val recentDomainIds: List<String> = emptyList(),
)

/**
 * The Complete flow's orchestration: restore, autosave, `complete_pebble`, and
 * what follows a completion (A-7). Entry-scoped (#852), so it is cleared with
 * its entry. The write and everything after it run in `NonCancellable`:
 * leaving after the request left the device must not skip clearing the
 * autosave, or the next visit would resurrect answers already completed.
 */
@HiltViewModel
class CompleteFlowViewModel
    @Inject
    constructor(
        private val reads: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val refs: ReferenceDataServicing,
        private val snapshots: CompleteSnapshotStoring,
        private val karma: KarmaNotificationService,
        private val achievements: AchievementsServicing,
        private val supabase: SupabaseServicing,
        private val media: ComposerMedia,
        private val focusRequests: PathFocusRequests,
        private val haptics: HapticsPreference,
        private val memory: RecordFlowMemorying,
    ) : ViewModel() {
        private val effectsOut = UiEffects<CompleteFlowEffect>(viewModelScope)
        val effects: Flow<CompleteFlowEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23): the screen asks it at each buzz, so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        private val model = CompleteFlowModel(haptic = { effectsOut.emit(CompleteFlowEffect.Haptic(it)) })

        private val _uiState = MutableStateFlow(CompleteFlowUiState())
        val uiState: StateFlow<CompleteFlowUiState> = _uiState.asStateFlow()

        private var momentId: String? = null

        /** The moment's load: [complete] waits for its answer, whichever it is. */
        private var momentLoad: Job? = null

        /** The load found a pebble on a moment this flow did not complete: nothing here may write. */
        private var isFinishedElsewhere = false

        /**
         * The moment as [start] read it, kept only while it is bare. It is the fallback when the read before
         * the write fails or hangs and this flow has not sent a write yet (iOS proposes then too).
         */
        private var before: MomentDetail? = null

        /**
         * A write of this flow may have reached the server: a pebble found afterwards may be its own earlier
         * attempt, so it is not "someone else's". Reset by a server verdict that stored nothing.
         */
        private var attemptedWrite = false

        /**
         * The proposal computed for the last attempt; null when nothing was read, and also when no card could
         * be proposed (a photo and a picked domain missing from the loaded list). Use [CompleteSkin.kept]
         * with [sentExisting] for what the pebble holds.
         */
        private var sentProposal: String? = null
        private var sentExisting: CompleteSkin.Existing = CompleteSkin.Existing.Unknown

        private val userId: String?
            get() = supabase.session?.user?.id

        init {
            viewModelScope.launch { model.state.collect { flow -> _uiState.update { it.copy(flow = flow) } } }
            viewModelScope.launch { media.prewarmValence() }
        }

        /** Every tap goes through the machine (M58 D4). */
        fun machine(): CompleteFlowModel = model

        fun onAchievementCheck() = achievements.fireCheck()

        /** Guarded: a rotation re-runs the screen's `LaunchedEffect` and must not restore over live answers. */
        fun start(id: String) {
            if (momentId == id) return
            momentId = id
            userId?.let { owner -> _uiState.update { it.copy(recentDomainIds = memory.recentDomainIds(owner)) } }
            momentLoad =
                viewModelScope.launch {
                    runCatchingCancellable { reads.loadMoment(id) }
                        .onSuccess { detail ->
                            // A re-created entry (process death on the end screen, then back from Edit moment) finds a
                            // pebble this VM never made: a blank valence step over it would let a full payload replace its
                            // souls, collections and visibility with empties. Leave instead; the stack below is the origin.
                            if (detail.pebble != null && model.completed == null) {
                                isFinishedElsewhere = true
                                effectsOut.emit(CompleteFlowEffect.Dismiss)
                                return@onSuccess
                            }
                            if (detail.pebble == null) before = detail
                            _uiState.update {
                                it.copy(
                                    momentName = detail.name,
                                    isMomentLoaded = true,
                                    happenedAt = detail.happenedAt,
                                    hasWords = detail.hasWords,
                                )
                            }
                        }.onFailure { Log.w(TAG, "moment load failed; the end screen shows no name, week or words row", it) }
                }
            viewModelScope.launch {
                restore(id)
                // After the restore, and on its own: a slow read must never hold a draft up.
                launch { readFirstPebble() }
                autosave(id)
            }
        }

        /**
         * Only for an account that has not seen the help yet, so most users never pay the read. No
         * session means no read at all: it would answer `[]`, which reads as "nothing completed".
         */
        private suspend fun readFirstPebble() {
            val owner = userId ?: return
            if (memory.isValenceHelpSeen(owner)) return
            runCatchingCancellable { reads.loadPath() }
                .onSuccess { moments ->
                    val first = moments.none { m -> m.isCompleted }
                    // A settled read with a completed pebble settles it for good: no more whole-Path reads on every open.
                    if (!first) memory.markValenceHelpSeen(owner)
                    _uiState.update { it.copy(isFirstPebble = first) }
                }.onFailure { Log.w(TAG, "first-pebble read failed; the help stays closed", it) }
        }

        /**
         * The valence step calls this when it is on screen and [CompleteFlowUiState.isFirstPebble] is
         * true, so the sheet opens only on that step, also when the read lands after the step. Marking
         * seen happens on open: a back-out, or a trip forward and back, never reopens it.
         */
        fun showFirstPebbleHelp() {
            val owner = userId ?: return
            // An exiting valence composable can still run its effect after a restore jumped ahead: never open over another step, and mark nothing.
            if (model.step != CompleteStep.VALENCE) return
            if (!_uiState.value.isFirstPebble || memory.isValenceHelpSeen(owner)) return
            memory.markValenceHelpSeen(owner)
            _uiState.update { it.copy(valenceHelpOpen = true) }
        }

        /** The "How to read this" callout: always opens, marks nothing. */
        fun openValenceHelp() = _uiState.update { it.copy(valenceHelpOpen = true) }

        fun closeValenceHelp() = _uiState.update { it.copy(valenceHelpOpen = false) }

        /**
         * Silent restore (A-5). Souls and collections are sanitized only once
         * reference data has loaded: sanitizing against empty caches would drop
         * every one of them (#647).
         */
        private suspend fun restore(id: String) {
            val owner = userId ?: return
            val snapshot = snapshots.load(id, owner) ?: return
            if (!refs.hasLoaded) {
                runCatchingCancellable { refs.load() }.onFailure { Log.w(TAG, "reference data load failed; restoring unsanitized", it) }
            }
            val known =
                if (refs.hasLoaded) {
                    KnownDraftIds(
                        domainIds = refs.domains.map { it.id }.toSet(),
                        soulIds = refs.souls.map { it.id }.toSet(),
                        collectionIds = refs.collections.map { it.id }.toSet(),
                    )
                } else {
                    null
                }
            // Checked after the wait on reference data: a pick made meanwhile must not be overwritten (as iOS).
            if (model.step != CompleteStep.VALENCE || model.answers != PebbleAnswers()) return
            model.resume(snapshot.toAnswers(known))
        }

        private suspend fun autosave(id: String) {
            model.state
                .map { it.answers }
                .distinctUntilChanged()
                .collectLatest { answers ->
                    // collectLatest cancels this on the next change: the delay is a debounce, not a queue.
                    delay(AUTOSAVE_DEBOUNCE_MS)
                    // Checked after the wait: a completion that landed during it already cleared the entry.
                    if (model.completed != null || model.isCompleting) return@collectLatest
                    val owner = userId ?: return@collectLatest
                    snapshots.save(id, owner, CompleteSnapshot.from(answers))
                }
        }

        private fun flushNow() {
            val id = momentId ?: return
            val owner = userId ?: return
            if (model.completed == null) snapshots.save(id, owner, CompleteSnapshot.from(model.answers))
        }

        /** ✕ never asks (A-4): the answers stay on the device and resume next time. */
        fun onClose() {
            if (model.isCompleting) return
            flushNow()
            effectsOut.emit(CompleteFlowEffect.Dismiss)
        }

        fun onExit() = effectsOut.emit(CompleteFlowEffect.Dismiss)

        private var hasResumed = false

        /**
         * The screen's resume. The first one is the screen opening; every later one is a return from Edit
         * moment, where words may have been added: re-read, so "Add a few words" goes once there are some.
         */
        fun onResumed() {
            if (!hasResumed) {
                hasResumed = true
                return
            }
            val id = momentId ?: return
            viewModelScope.launch {
                runCatchingCancellable { reads.loadMoment(id) }
                    .onSuccess { detail -> _uiState.update { it.copy(hasWords = detail.hasWords) } }
                    .onFailure { Log.w(TAG, "moment re-read after Edit moment failed; the words row keeps its state", it) }
            }
        }

        /** The end screen's collection row (null removes): one `complete_pebble` carrying only that key. */
        fun editCollection(collectionId: String?) {
            val id = momentId ?: return
            edit(PebbleCompletePayload(id, collectionIds = listOfNotNull(collectionId))) { a -> a.copy(collectionId = collectionId) }
        }

        /** The end screen's visibility row: one `complete_pebble` carrying only that key. */
        fun editVisibility(visibility: Visibility) {
            val id = momentId ?: return
            edit(PebbleCompletePayload(id, visibility = visibility)) { a -> a.copy(visibility = visibility) }
        }

        /**
         * One edit at a time: a second tap while one runs is ignored (the rows are greyed meanwhile). A
         * failure keeps the old value and shows the line. It runs in [viewModelScope], as every write of this
         * flow's end screen: the rows are edits of a pebble that already exists, so nothing is lost by leaving.
         */
        private fun edit(
            payload: PebbleCompletePayload,
            apply: (PebbleAnswers) -> PebbleAnswers,
        ) {
            if (_uiState.value.isEditing) return
            _uiState.update { it.copy(isEditing = true, editErrorRes = null) }
            viewModelScope.launch {
                runCatchingCancellable { writes.completePebble(payload) }.fold(
                    onSuccess = {
                        model.applyEdit(apply)
                        effectsOut.emit(CompleteFlowEffect.Haptic(TapHaptic.SELECTION))
                        _uiState.update { it.copy(isEditing = false) }
                    },
                    onFailure = { error ->
                        Log.e(TAG, "end-screen edit failed", error)
                        effectsOut.emit(CompleteFlowEffect.Haptic(TapHaptic.WARNING))
                        _uiState.update { it.copy(isEditing = false, editErrorRes = momentWriteErrorRes(error.toDataError())) }
                    },
                )
            }
        }

        fun onSystemBack() {
            when {
                model.isCompleting -> Unit
                model.step == CompleteStep.SUCCESS -> onExit()
                model.step.previous != null -> model.back()
                else -> onClose()
            }
        }

        /**
         * The moment as the server holds it now. A failed or slow (3 s) read falls back to the start read,
         * but only before this flow's first write: after one, a pebble of ours may exist, so the start read is
         * stale and nothing is proposed. The timeout wraps the catch: it must not be swallowed as a cancellation.
         */
        private suspend fun readBeforeWrite(id: String): MomentDetail? {
            val attempt = withTimeoutOrNull(PRE_WRITE_READ_TIMEOUT_MS) { runCatchingCancellable { reads.loadMoment(id) } }
            if (attempt == null) Log.w(TAG, "pre-write moment read timed out")
            attempt?.onFailure { Log.w(TAG, "pre-write moment read failed", it) }
            return attempt?.getOrNull() ?: before.takeUnless { attemptedWrite }
        }

        fun complete() {
            val id = momentId ?: return
            if (userId == null) {
                Log.e(TAG, "complete: no current user")
                model.fail(R.string.record_signed_out_error)
                return
            }
            val answers = model.answers
            if (!answers.isComplete || model.isCompleting) return
            model.beginComplete()
            viewModelScope.launch {
                withContext(NonCancellable) {
                    // Never before the load has answered; a failed load answers too, and must not block making a pebble.
                    momentLoad?.join()
                    if (isFinishedElsewhere) {
                        model.cancelComplete()
                        return@withContext
                    }
                    // Read before every write, as iOS: a pebble made elsewhere since `start` (with a card of its
                    // own) must never be overwritten by this flow's answers and proposal.
                    val read = readBeforeWrite(id)
                    // A pebble this flow did not make is never overwritten, as `start` decides for its own read.
                    if (read?.pebble != null && !attemptedWrite) {
                        isFinishedElsewhere = true
                        model.cancelComplete()
                        effectsOut.emit(CompleteFlowEffect.Dismiss)
                        return@withContext
                    }
                    val existing = CompleteSkin.existing(read)
                    // Nothing read, nothing proposed: the key is left out and the server keeps what it holds.
                    val proposal = read?.let { CompleteSkin.proposalFor(it, answers.domainIds, refs.domains) }
                    val skin = proposal?.let { CompleteSkin.firstCall(it, existing) }
                    sentProposal = proposal
                    sentExisting = existing
                    val attemptedBefore = attemptedWrite
                    attemptedWrite = true
                    runCatchingCancellable { writes.completePebble(PebbleCompletePayload.from(id, answers).copy(skin = skin)) }
                        .fold(
                            onSuccess = { pebbleId ->
                                snapshots.clear(id)
                                // Path shows the moment's week when it is next on screen (R14).
                                focusRequests.request(id)
                                val (delta, glyph) =
                                    coroutineScope {
                                        val delta = async { writes.karmaDelta(pebbleId, KarmaReason.PEBBLE_CREATED) }
                                        val glyph =
                                            async {
                                                runCatchingCancellable { reads.resolveGlyph(pebbleId) }
                                                    .onFailure { Log.w(TAG, "glyph resolve failed", it) }
                                                    .getOrNull()
                                            }
                                        delta.await() to glyph.await()
                                    }
                                // The success screen shows the amount, so no capsule (M58 D10).
                                // A high-distress pebble gets no client celebration; the server still grants the karma.
                                val quiet = answers.valence?.quietSuccess == true
                                if (!quiet) {
                                    karma.notifyEarned(delta ?: 0, KarmaReason.PEBBLE_CREATED, presentsCapsule = false)
                                    achievements.fireCheck()
                                }
                                // A recents write must never stand between a made pebble and its end screen.
                                userId?.let { owner ->
                                    runCatchingCancellable { memory.recordDomains(answers.domainIds, owner) }
                                        .onFailure { Log.w(TAG, "recording recent domains failed", it) }
                                }
                                model.succeed(CompleteResult(pebbleId, delta, glyph), quiet)
                            },
                            onFailure = {
                                Log.e(TAG, "complete_pebble failed", it)
                                // A verdict that stored nothing says nothing about an earlier write that lost its answer:
                                // back to what was true before this attempt. A lost answer is unknown.
                                if (it.toDataError().storedNothing()) attemptedWrite = attemptedBefore
                                // The moment is already saved: a failure without copy of its own says only that (D6).
                                model.fail(momentWriteKnownErrorRes(it.toDataError()) ?: R.string.complete_partial_failure)
                                // The debounce skipped saves while completing; keep the last
                                // answers on the device in case the app dies on this error.
                                flushNow()
                            },
                        )
                }
            }
        }
    }

/** Server answers that say the write was refused, so no pebble of this flow exists. Network and Unknown may be a lost answer. */
private fun DataError.storedNothing(): Boolean =
    this is DataError.Conflict || this is DataError.NotFound || this is DataError.Unauthorized || this is DataError.Quota
