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
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.RecordFlowMemorying
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.storedNothing
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleAnswers
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.changedPeople
import app.pbbls.android.core.model.mergePeople
import app.pbbls.android.core.model.settledPeople
import app.pbbls.android.core.model.touchedPeople
import app.pbbls.android.core.ui.momentWriteErrorRes
import app.pbbls.android.core.ui.momentWriteKnownErrorRes
import app.pbbls.android.features.path.ComposerMedia
import app.pbbls.android.features.path.PAGE_WARM_WAIT_MS
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.objects.choosing.CardChoiceModel
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.choosing.settleRatio
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.ObjectSoul
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AudienceKnowledge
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
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import javax.inject.Inject

private const val TAG = "complete-flow"

/**
 * The reads before and after the write wait this long: a slow network must not hold a pebble or its end screen up. Not the
 * one a write of the people is built on: without it nothing can be written.
 */
private const val MOMENT_READ_TIMEOUT_MS = 3_000L

/** Long enough that tapping through tiles does not thrash SharedPreferences. */
internal const val AUTOSAVE_DEBOUNCE_MS = 800L

sealed interface CompleteFlowEffect {
    data class Haptic(
        val flavor: TapHaptic,
    ) : CompleteFlowEffect

    data object Dismiss : CompleteFlowEffect

    /** The flow is over and lands: the proposal or the chosen card is saved. The screen maps it per origin. */
    data object Finished : CompleteFlowEffect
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
    /** The moment has a voice note: it is told already, so words earn no more karma (#1944). */
    val hasVoice: Boolean = false,
    /**
     * Who can read the moment, as [AudienceKnowledge] can say it; completing it changes nothing there. Null: not known, and
     * the row says nobody. A tap on it opens the sheet, which reads the moment.
     */
    val sharing: MomentSharing? = null,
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
    /** "Sa carte": built once the pebble exists, null when no read of the moment succeeded. */
    val card: CardChoiceState? = null,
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
        private val snapAspect: SnapAspectCache,
        private val palettes: EmotionPaletteService,
        private val peopleWrites: PeopleWrites,
        private val audiences: AudienceKnowledge,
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

        /** The end screen's re-read. One at a time: an older one must not bring older words back. */
        private var rereading: Job? = null
        private var draftRestore: Job? = null

        /** The load found a pebble on a moment this flow did not complete: nothing here may write. */
        private var isFinishedElsewhere = false

        /**
         * The moment as [start] read it, kept only while it is bare. It is the fallback when the read before
         * the write fails or hangs and this flow has not sent a write yet (iOS proposes then too).
         */
        private var before: MomentDetail? = null

        /**
         * The moment's people as the server last said (#1871); null until a read has answered. The Life step starts from
         * them, and what it changes is told from them.
         */
        private var momentPeople: List<String>? = null

        /** Whoever a write without an answer added or took off: it may still land, so until one is answered the set is written. */
        private var unsurePeople: Set<String> = emptySet()

        /**
         * The same from before this flow opened, on the page. One of them still chosen here was seen here: if that write takes
         * them off late, they are put back.
         */
        private var inheritedPeople: Set<String> = emptySet()

        /** Whoever a draft brought: shown as chosen, so off the choice they are taken off, even if the moment gained them since. */
        private var draftPeople: Set<String> = emptySet()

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

        /** The newest moment read taken before a write (the start read when that failed): the card's fallback source. */
        private var lastPreWriteRead: MomentDetail? = null

        /** "Sa carte"'s state machine; null until the first completion has a moment to draw. */
        private var choice: CardChoiceModel? = null

        /** The flow lands or closes once: set by whichever effect [leave] sends first, and every exit checks it. */
        private var isLeaving = false

        private val userId: String?
            get() = supabase.session?.user?.id

        init {
            viewModelScope.launch { model.state.collect { flow -> _uiState.update { it.copy(flow = flow) } } }
            viewModelScope.launch { media.prewarmValence() }
        }

        /** Every tap goes through the machine (M58 D4). */
        fun machine(): CompleteFlowModel = model

        private var prepareStone: suspend (CompleteResult, PebbleAnswers) -> Unit = { _, _ -> }

        /** How the screen has the end screen's stone drawn ahead, on the main thread: only it knows the theme and the emotions. */
        fun dressStone(prepare: suspend (CompleteResult, PebbleAnswers) -> Unit) {
            prepareStone = prepare
        }

        fun onAchievementCheck() = achievements.fireCheck()

        /** Someone was created in the Life step's chooser. */
        fun onSoulCreated(id: String) {
            val moment = momentId ?: return
            val owner = userId ?: return
            // In the draft before Done: the app may die with the chooser open.
            if (model.isCompleting || model.completed != null) return
            createdPeople = createdPeople + id
            if (isRestored) {
                flushNow()
            } else {
                // The draft still being read back stays whole.
                val draft = snapshots.load(moment, owner) ?: CompleteSnapshot()
                snapshots.save(moment, owner, draft.copy(soulIds = mergePeople(draft.soulIds, listOf(id))))
            }
        }

        /** The Life step's chooser closed, with Done or without: the draft says what was kept, without waiting for the autosave. */
        fun onChooserClosed() {
            val refused = createdPeople - model.answers.soulIds.toSet()
            createdPeople = emptySet()
            if (model.isCompleting) return
            if (isRestored) {
                flushNow()
                return
            }
            val moment = momentId ?: return
            val owner = userId ?: return
            val draft = snapshots.load(moment, owner) ?: return
            if (draft.soulIds.any { it in refused }) snapshots.save(moment, owner, draft.withoutPeople(refused))
        }

        /** Whoever was created in the open chooser: not in the answers before Done, and kept in the draft until it closes. */
        private var createdPeople: Set<String> = emptySet()

        /** The draft has been read back; before that, saving would erase it. */
        private var isRestored = false

        /** The new pebble's achievement check waits for its ceremony: nothing may come over a stone being born (#1692). */
        private var isCheckOwed = false

        /** The ceremony has come to rest. Every other way out of the end screen pays too. */
        fun onCeremonySettled() {
            if (!isCheckOwed) return
            isCheckOwed = false
            achievements.fireCheck()
        }

        override fun onCleared() = onCeremonySettled()

        /** Guarded: a rotation re-runs the screen's `LaunchedEffect` and must not restore over live answers. */
        fun start(id: String) {
            if (momentId == id) return
            momentId = id
            viewModelScope.launch { audiences.named.collect { _uiState.update { it.copy(sharing = audiences.of(id)) } } }
            userId?.let { owner -> _uiState.update { it.copy(recentDomainIds = memory.recentDomainIds(owner)) } }
            momentLoad =
                viewModelScope.launch {
                    peopleWrites.awaitIdle(id)
                    runCatchingCancellable { audiences.read(id, isAsked = false) { reads.loadMoment(id) } }
                        .onSuccess { detail ->
                            // A re-created entry (process death on the end screen, then back from Edit moment) finds a
                            // pebble this VM never made: a blank valence step over it would let a full payload replace its
                            // souls and collections with empties. Leave instead; the stack below is the origin.
                            if (detail.pebble != null && model.completed == null) {
                                isFinishedElsewhere = true
                                leave(CompleteFlowEffect.Dismiss)
                                return@onSuccess
                            }
                            if (detail.pebble == null) {
                                before = detail
                                startFromPeople(detail)
                            }
                            _uiState.update {
                                it.copy(
                                    momentName = detail.name,
                                    isMomentLoaded = true,
                                    happenedAt = detail.happenedAt,
                                    hasWords = detail.hasWords,
                                    hasVoice = detail.voice != null,
                                )
                            }
                        }.onFailure { Log.w(TAG, "moment load failed; the end screen shows no name, week or words row", it) }
                }
            val restoring =
                viewModelScope.launch {
                    restore(id)
                    isRestored = true
                }
            draftRestore = restoring
            viewModelScope.launch {
                restoring.join()
                // After the restore, and on its own: a slow read must never hold a draft up.
                launch { readFirstPebble() }
                autosave(id)
            }
        }

        /** The moment's people come first, then whoever a draft restored meanwhile adds: a draft never replaces them. */
        private fun startFromPeople(detail: MomentDetail) {
            val people = detail.people.map { it.id }
            momentPeople = people
            inheritedPeople = peopleWrites.unsure(detail.id)
            model.settleSouls(mergePeople(people, model.answers.soulIds))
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
         * Silent restore (A-5). Only a retired domain is left out, and only once reference data has loaded: see
         * [CompleteSnapshot.toSentence].
         */
        private suspend fun restore(id: String) {
            val owner = userId ?: return
            val snapshot = snapshots.load(id, owner) ?: return
            if (!refs.hasLoaded) {
                runCatchingCancellable { refs.load() }.onFailure { Log.w(TAG, "reference data load failed; restoring unsanitized", it) }
            }
            val knownDomainIds =
                refs.domains
                    .map { it.id }
                    .toSet()
                    .takeIf { refs.hasLoaded }
            // Checked after the wait on reference data: a pick made meanwhile must not be overwritten (as iOS).
            // The moment's own people are not a pick: the load may have put them there first.
            val restored = snapshot.toAnswers(knownDomainIds)
            draftPeople = restored.soulIds.toSet()
            val people = mergePeople(model.answers.soulIds, restored.soulIds)
            if (model.step != CompleteStep.VALENCE || model.answers.copy(soulIds = emptyList()) != PebbleAnswers()) {
                // The picks win, and its people still come: they are only ever added. `complete` waits for them.
                model.settleSouls(people)
                return
            }
            model.resume(restored.copy(soulIds = people))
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
                    snapshots.save(id, owner, draftOf(answers))
                }
        }

        /**
         * What stays on the device: of the people, only those the moment does not have yet. The rest are the moment's, so a
         * flow opened and left untouched is no draft, and a draft never brings back someone taken off meanwhile.
         */
        private fun draftOf(answers: PebbleAnswers): CompleteSnapshot =
            CompleteSnapshot.from(
                answers.copy(soulIds = mergePeople(answers.soulIds, createdPeople.toList()) - momentPeople.orEmpty().toSet()),
            )

        private fun flushNow() {
            val id = momentId ?: return
            val owner = userId ?: return
            if (isRestored && model.completed == null) snapshots.save(id, owner, draftOf(model.answers))
        }

        /** ✕ never asks (A-4): the answers stay on the device and resume next time. */
        fun onClose() {
            if (model.isCompleting || isLeaving || isSavingCard()) return
            flushNow()
            leave(CompleteFlowEffect.Dismiss)
        }

        fun onExit() {
            if (isLeaving || isSavingCard()) return
            leave(CompleteFlowEffect.Dismiss)
        }

        /** A card save is in flight: leaving now would let the page below reload before the chosen skin is stored. */
        private fun isSavingCard(): Boolean = choice?.state?.value?.phase == CardChoicePhase.SAVING

        /** Emits the flow's last effect: every exit goes through here, so it is the only one however many taps follow. */
        private fun leave(effect: CompleteFlowEffect) {
            if (isLeaving) return
            isLeaving = true
            onCeremonySettled()
            effectsOut.emit(effect)
        }

        /** The end screen's main action: "Sa carte" when there is one to draw, else the flow lands. */
        fun onDone() {
            if (isLeaving) return
            onCeremonySettled()
            if (choice != null) model.showCard() else leave(CompleteFlowEffect.Finished)
        }

        fun selectCard(slug: String) {
            choice?.select(slug)
        }

        fun stepCard(offset: Int) {
            choice?.step(offset)
        }

        /**
         * "Looks good": keeping the drawn card saves nothing; another one is a single `complete_pebble` call with
         * `moment_id` and `skin`. Sent once, whatever happens to the screen: the flow lands only when it succeeded.
         */
        fun confirmCard() {
            val card = choice ?: return
            if (isLeaving) return
            viewModelScope.launch {
                withContext(NonCancellable) {
                    if (card.confirm()) leave(CompleteFlowEffect.Finished)
                }
            }
        }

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
            // The entry's key is the same each time, so a flow reopened while it slides away is this very ViewModel:
            // it left once, and the person who came back must be able to leave again.
            isLeaving = false
            readAgain()
        }

        private fun readAgain() {
            val id = momentId ?: return
            rereading?.cancel()
            rereading =
                viewModelScope.launch {
                    runCatchingCancellable { audiences.read(id, isAsked = false) { reads.loadMoment(id) } }
                        .onSuccess { detail ->
                            _uiState.update { it.copy(hasWords = detail.hasWords, hasVoice = detail.voice != null) }
                            // Words added in Edit moment (or a photo changed) reach the card; its selection stays when still met.
                            settleCard(detail)
                        }.onFailure { Log.w(TAG, "moment re-read after Edit moment failed; the words row keeps its state", it) }
                }
        }

        /** The end screen's collection row (null removes): one `complete_pebble` carrying only that key. */
        fun editCollection(collectionId: String?) {
            val id = momentId ?: return
            edit(PebbleCompletePayload(id, collectionIds = listOfNotNull(collectionId))) { a -> a.copy(collectionId = collectionId) }
        }

        /** The sharing sheet saved: [audiences] says it. A re-read it crossed leaves again, for the words it was to bring. */
        fun onAudienceSaved() {
            _uiState.update { it.copy(editErrorRes = null) }
            if (rereading?.isActive == true) readAgain()
        }

        /** The sheet's save had no answer: the row says nobody until the moment is read again. */
        fun onAudienceUnknown() = readAgain()

        /** The sheet had no moment to open on: the offline copy, under the rows. */
        fun onSharingUnavailable() = _uiState.update { it.copy(editErrorRes = R.string.sharing_unavailable) }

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
                model.isCompleting || isLeaving || isSavingCard() -> Unit
                model.step == CompleteStep.SUCCESS -> onExit()
                model.step.previous != null -> model.back()
                else -> onClose()
            }
        }

        /**
         * What stands in for a pre-write read that failed or was slow (3 s): the start read, but only before this
         * flow's first write. After one, a pebble of ours may exist, so the start read is stale and nothing is proposed.
         */
        private fun startRead(): MomentDetail? = before.takeUnless { attemptedWrite }

        /**
         * One read of the moment, null when it failed or, when [isLimited], took more than 3 s: a slow network must hold nothing up.
         * The timeout wraps the catch: it must not be swallowed as a cancellation.
         */
        private suspend fun readWithin(
            id: String,
            what: String,
            isLimited: Boolean = true,
        ): MomentDetail? {
            val attempt =
                if (isLimited) {
                    withTimeoutOrNull(
                        MOMENT_READ_TIMEOUT_MS,
                    ) { runCatchingCancellable { audiences.read(id, isAsked = false) { reads.loadMoment(id) } } }
                } else {
                    runCatchingCancellable { audiences.read(id, isAsked = false) { reads.loadMoment(id) } }
                }
            if (attempt == null) Log.w(TAG, "$what moment read timed out")
            attempt?.onFailure { Log.w(TAG, "$what moment read failed", it) }
            return attempt?.getOrNull()
        }

        /**
         * What "Sa carte" draws for [detail]. A moment read from before the write has no pebble: the flow's own
         * answers stand in for it, so the card is always sealed (as iOS builds it from the draft and the result).
         */
        private fun cardSnapshot(
            detail: MomentDetail,
            ratio: Float?,
            result: CompleteResult?,
        ): MomentObjectSnapshot {
            val base = MomentObjectSnapshot.from(detail, ratio)
            if (detail.pebble != null || result == null) return base
            val answers = model.answers
            val valence = answers.valence
            val soulsById = refs.souls.associateBy { it.id }
            val names = detail.people.associate { it.id to it.name }
            val emotion = answers.emotionId?.let { palettes.byEmotionId[it] }
            return base.copy(
                pebbleId = result.pebbleId,
                intensity = valence?.intensity ?: base.intensity,
                positiveness = valence?.positiveness ?: base.positiveness,
                emotion = emotion?.let { EmotionRef(it.id, it.slug, it.name) },
                glyph = result.glyph,
                souls =
                    answers.soulIds.mapNotNull { id ->
                        (soulsById[id]?.name ?: names[id])?.let { ObjectSoul(id, it) }
                    },
            )
        }

        /** New content for an open card; the ratio is the cached one, else probed (see [settleRatio]). */
        private fun settleCard(detail: MomentDetail) {
            val card = choice ?: return
            val prefix = detail.sortedSnaps.firstOrNull()?.storagePath
            val ratio = prefix?.let(snapAspect::cached)
            val snapshot = cardSnapshot(detail, ratio, model.completed)
            // What the server holds moves a selection the person has not touched; a bare moment says nothing about it.
            if (detail.pebble != null) card.replaceSnapshot(snapshot, detail.pebble.skin) else card.replaceSnapshot(snapshot)
            if (prefix != null && ratio == null) viewModelScope.launch { card.settleRatio(snapAspect) }
        }

        /**
         * Builds "Sa carte" once, from the read after the write, else the one before it. With neither there is
         * no card and the end screen's main action lands the flow. `stored` is what the pebble holds: what the read
         * after the write says when it found the pebble (another device may have changed the card since the call),
         * else the skin the call sent or kept, else what the read before it says (nothing was stored when no card
         * could be proposed). That last case is also where what the pebble holds is unknown: a write attempted before
         * this one may have stored a card this attempt did not read, and the read after it brought no pebble to say.
         */
        private fun openCard(
            id: String,
            after: MomentDetail?,
            result: CompleteResult,
            attemptedBefore: Boolean,
        ) {
            if (choice != null) return
            val source = after ?: lastPreWriteRead
            if (source == null) {
                Log.w(TAG, "no moment read succeeded; there is no card to choose")
                return
            }
            val prefix = source.sortedSnaps.firstOrNull()?.storagePath
            val ratio = prefix?.let(snapAspect::cached)
            val snapshot = cardSnapshot(source, ratio, result)
            val stored =
                if (after?.pebble !=
                    null
                ) {
                    after.pebble.skin
                } else {
                    sentProposal?.let { CompleteSkin.kept(it, sentExisting) } ?: source.pebble?.skin
                }
            val card =
                CardChoiceModel(
                    momentId = id,
                    snapshot = snapshot,
                    stored = stored,
                    storedUnknown = attemptedBefore && sentProposal == null && after?.pebble == null,
                    save = { writes.completePebble(it) },
                )
            choice = card
            _uiState.update { it.copy(card = card.state.value) }
            viewModelScope.launch { card.state.collect { state -> _uiState.update { it.copy(card = state) } } }
            if (prefix != null && ratio == null) viewModelScope.launch { card.settleRatio(snapAspect) }
        }

        /** Whether the people have to be written, or may have to: that write is built on a fresh read. */
        private fun needsFreshPeople(id: String): Boolean =
            peopleWrites.unsure(id).isNotEmpty() || model.answers.soulIds.toSet() != momentPeople.orEmpty().toSet()

        /**
         * Writes the people the Life step holds, when they are not the moment's already; false when that failed, and then
         * nothing may be completed. The pebble itself never carries them. [fresh] is the moment's people read just now, null
         * when that failed: a changed set is then not written, since `set_moment_souls` would erase whoever was noted since.
         */
        private suspend fun writePeople(
            id: String,
            fresh: List<String>?,
        ): Boolean {
            val chosen = model.answers.soulIds
            if (fresh == null) {
                if (!needsFreshPeople(id)) return true
                Log.w(TAG, "the moment's people could not be read; nothing is written")
                model.fail(R.string.complete_partial_failure)
                flushNow()
                return false
            }
            val start = settledPeople(momentPeople.orEmpty(), unsurePeople, fresh).filter { it !in inheritedPeople || it in fresh }
            momentPeople = start
            val refused = draftPeople - chosen.toSet()
            val people = changedPeople(start, chosen, fresh - refused)
            if (peopleWrites.unsure(id).isNotEmpty() || people.toSet() != fresh.toSet()) {
                runCatchingCancellable { writes.setMomentSouls(id, people) }.onFailure {
                    onPeopleFailed(id, touchedPeople(start, chosen) + refused, it)
                    return false
                }
            }
            unsurePeople = emptySet()
            inheritedPeople = emptySet()
            draftPeople = emptySet()
            peopleWrites.answered(id)
            momentPeople = people
            model.settleSouls(people)
            // They are the moment's now: a draft that still held them would add them again after they are taken off.
            flushNow()
            return true
        }

        private suspend fun onPeopleFailed(
            id: String,
            touched: Set<String>,
            failure: Throwable,
        ) {
            Log.e(TAG, "set_moment_souls failed", failure)
            val error = failure.toDataError()
            if (!error.storedNothing()) {
                unsurePeople = unsurePeople + touched
                peopleWrites.lost(id, touched)
                peopleWrites.pageIsStale(id)
            }
            // The server refused the whole set over someone who no longer exists: without them, the next try passes.
            if (error == DataError.Conflict("soul_not_owned") && refs.refreshSouls()) {
                // The moment's own people stay: a list without them proves nothing.
                val known = refs.souls.map { it.id }.toSet() + momentPeople.orEmpty()
                model.settleSouls(model.answers.soulIds.filter { it in known })
            }
            model.fail(momentWriteKnownErrorRes(error) ?: R.string.complete_partial_failure)
            flushNow()
        }

        /** The server refused the draft's collection. Off a fresh list it is gone, and without it the next try passes. */
        private suspend fun dropCollectionIfGone() {
            if (!refs.refreshCollections()) return
            val known = refs.collections.map { it.id }
            model.applyEdit { a -> a.copy(collectionId = a.collectionId?.takeIf { it in known }) }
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
                    // Nor before the draft is back: its people are to be written, and the pebble clears it.
                    draftRestore?.join()
                    if (isFinishedElsewhere) {
                        model.cancelComplete()
                        return@withContext
                    }
                    // The flow was cleared during that wait: the draft stays for next time, whole. A restore that ran to its
                    // end has set this, whatever it found.
                    if (!isRestored) {
                        Log.w(TAG, "cleared before the draft was back; no pebble is made")
                        model.cancelComplete()
                        return@withContext
                    }
                    // Read before every write, as iOS: a pebble made elsewhere since `start` (with a card of its
                    // own) must never be overwritten by this flow's answers and proposal.
                    // One write of the moment's people at a time on this phone: the read it is built on comes after the last one.
                    val read =
                        peopleWrites.lockOf(id).withLock {
                            val fresh = readWithin(id, "pre-write", isLimited = !needsFreshPeople(id))
                            val read = fresh ?: startRead()
                            // A pebble this flow did not make is never overwritten, as `start` decides for its own read.
                            if (read?.pebble != null && !attemptedWrite) {
                                isFinishedElsewhere = true
                                model.cancelComplete()
                                leave(CompleteFlowEffect.Dismiss)
                                return@withContext
                            }
                            lastPreWriteRead = read ?: lastPreWriteRead
                            // Before the pebble: were it made first, a failure here would leave it without its people.
                            if (!writePeople(id, fresh?.people?.map { it.id })) return@withContext
                            read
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
                                val (delta, glyph, after) =
                                    coroutineScope {
                                        val delta = async { writes.karmaDelta(pebbleId, KarmaReason.PEBBLE_CREATED) }
                                        val glyph =
                                            async {
                                                runCatchingCancellable { reads.resolveGlyph(pebbleId) }
                                                    .onFailure { Log.w(TAG, "glyph resolve failed", it) }
                                                    .getOrNull()
                                            }
                                        // The card draws what the server now holds; a slow or failed read falls back below.
                                        val after = async { readWithin(id, "post-write") }
                                        Triple(delta.await(), glyph.await(), after.await())
                                    }
                                val result = CompleteResult(pebbleId, delta, glyph)
                                openCard(id, after, result, attemptedBefore)
                                // The success screen shows the amount, so no capsule (M58 D10).
                                // A high-distress pebble gets no client celebration; the server still grants the karma.
                                val quiet = answers.valence?.quietSuccess == true
                                if (!quiet) {
                                    karma.notifyEarned(delta ?: 0, KarmaReason.PEBBLE_CREATED, presentsCapsule = false)
                                    isCheckOwed = true
                                }
                                // A recents write must never stand between a made pebble and its end screen.
                                userId?.let { owner ->
                                    runCatchingCancellable { memory.recordDomains(answers.domainIds, owner) }
                                        .onFailure { Log.w(TAG, "recording recent domains failed", it) }
                                }
                                // The pebble is made: whatever becomes of its picture, its end screen shows.
                                runCatchingCancellable { withTimeoutOrNull(PAGE_WARM_WAIT_MS) { prepareStone(result, answers) } }
                                    .onFailure { Log.w(TAG, "the stone was not made ahead", it) }
                                model.succeed(result)
                            },
                            onFailure = {
                                Log.e(TAG, "complete_pebble failed", it)
                                // A verdict that stored nothing says nothing about an earlier write that lost its answer:
                                // back to what was true before this attempt. A lost answer is unknown.
                                if (it.toDataError().storedNothing()) attemptedWrite = attemptedBefore
                                if (it.toDataError() == DataError.Conflict("collection_not_owned")) dropCollectionIfGone()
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
