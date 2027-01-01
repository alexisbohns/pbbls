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
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.domainsToTrust
import app.pbbls.android.core.data.forgetAnswers
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.storedNothing
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.mergePeople
import app.pbbls.android.core.ui.momentWriteErrorRes
import app.pbbls.android.core.ui.momentWriteKnownErrorRes
import app.pbbls.android.features.path.PAGE_WARM_WAIT_MS
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.objects.choosing.CardChoiceModel
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.choosing.settleRatio
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.ObjectSoul
import app.pbbls.android.features.path.people.DraftPeopleAnswer
import app.pbbls.android.features.path.people.PeopleWriter
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sentence.SentenceState
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlin.time.TimeSource

private const val TAG = "complete-flow"

/**
 * The reads before and after the write wait this long: a slow network must not hold a pebble or its end screen up. Not the
 * one a write of the people is built on: without it nothing can be written.
 */
private const val MOMENT_READ_TIMEOUT_MS = 3_000L

sealed interface CompleteFlowEffect {
    data class Haptic(
        val flavor: TapHaptic,
    ) : CompleteFlowEffect

    /** Left with questions open, or with a pebble made elsewhere: back to what opened the flow. */
    data object Dismiss : CompleteFlowEffect

    /** Left by ✕ or back once this flow made the pebble: nothing is left to do with the moment just kept. */
    data object Closed : CompleteFlowEffect

    /** The flow is over and lands: the proposal or the chosen card is saved. The screen maps it per origin. */
    data object Finished : CompleteFlowEffect
}

data class CompleteFlowUiState(
    val sentence: SentenceState = SentenceState(),
    /** The pebble, once it exists: its end screen then stands where the questions were. */
    val completed: CompleteResult? = null,
    val successPhase: SuccessPhase = SuccessPhase.RICHER,
    /** Why the last try made no pebble. It stays until one does. */
    @StringRes val errorRes: Int? = null,
    /** Who was there, as the server last said; empty until the moment has been read. Whoever an older draft adds is in [sentence]. */
    val momentPeople: List<String> = emptyList(),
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
    /** How many times either failed: one that fails like the last is said again. */
    val failures: Int = 0,
    /** "Sa carte": built once the pebble exists, null when no read of the moment succeeded. */
    val card: CardChoiceState? = null,
) {
    /** Whom the sentence is about: the moment's people, then those still to be added to them. */
    val people: List<String> by lazy { mergePeople(momentPeople, sentence.draft.pendingSoulIds) }
}

/**
 * The Complete flow's orchestration: the draft, `complete_pebble`, and what
 * follows a completion (A-7). The questions are [SentenceModel]'s. Entry-scoped
 * (#852), so it is cleared with its entry. The write and everything after it
 * run in `NonCancellable`: leaving after the request left the device must not
 * skip clearing the draft, or the next visit would resurrect answers already
 * completed.
 *
 * Who was there is the moment's, not asked here (#1871). Only an older draft
 * still holds people: they join the moment's as the flow opens, and again before
 * the pebble is made if that failed.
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
        private val focusRequests: PathFocusRequests,
        private val haptics: HapticsPreference,
        private val snapAspect: SnapAspectCache,
        private val palettes: EmotionPaletteService,
        private val peopleWrites: PeopleWrites,
        private val audiences: AudienceKnowledge,
        time: TimeSource,
    ) : ViewModel() {
        private val effectsOut = UiEffects<CompleteFlowEffect>(viewModelScope)
        val effects: Flow<CompleteFlowEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23): the screen asks it at each buzz, so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        private val model = SentenceModel(haptic = ::buzz, time = time)

        private val draft: SentenceDraft get() = model.state.value.draft
        private val completed: CompleteResult? get() = _uiState.value.completed
        private val isSending: Boolean get() = model.state.value.phase == SentencePhase.SENDING

        private val peopleWriter = PeopleWriter(writes, refs, peopleWrites)

        private val _uiState = MutableStateFlow(CompleteFlowUiState())
        val uiState: StateFlow<CompleteFlowUiState> = _uiState.asStateFlow()

        private var momentId: String? = null

        /** The moment's load: [complete] waits for its answer, whichever it is. */
        private var momentLoad: Job? = null

        /** The end screen's re-read. One at a time: an older one must not bring older words back. */
        private var rereading: Job? = null

        /** The older draft's domains are being held to the lists: see [takeOffRetired]. */
        private var draftCheck: Job? = null

        /** A read found a pebble on a moment this flow did not complete: nothing here may write, nor keep the answers. */
        private var isFinishedElsewhere = false

        /**
         * The moment as [start] read it, kept only while it is bare. It is the fallback when the read before
         * the write fails or hangs and this flow has not sent a write yet (iOS proposes then too).
         */
        private var before: MomentDetail? = null

        /**
         * What this flow sent and got no answer for. Any of it may have reached the server, so a pebble found afterwards
         * that holds one of these is its own earlier attempt; another one was made elsewhere. A server verdict that stored
         * nothing takes its own send out.
         */
        private var unanswered: List<PebbleCompletePayload> = emptyList()

        /** The server has the pebble: the draft is gone, and nothing may write it again. */
        private var isMade = false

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
            viewModelScope.launch { model.state.collect { sentence -> _uiState.update { it.copy(sentence = sentence) } } }
        }

        /** Every tap goes through the machine (M58 D4). */
        fun machine(): SentenceModel = model

        private fun buzz(flavor: TapHaptic) = effectsOut.emit(CompleteFlowEffect.Haptic(flavor))

        private var prepareStone: suspend (CompleteResult, SentenceDraft) -> Unit = { _, _ -> }

        /** How the screen has the end screen's stone drawn ahead, on the main thread: only it knows the theme and the emotions. */
        fun dressStone(prepare: suspend (CompleteResult, SentenceDraft) -> Unit) {
            prepareStone = prepare
        }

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
            momentLoad =
                viewModelScope.launch {
                    peopleWrites.awaitIdle(id)
                    runCatchingCancellable { audiences.read(id, isAsked = false) { reads.loadMoment(id) } }
                        .onSuccess { detail ->
                            // A re-created entry (process death on the end screen, then back from Edit moment) finds a
                            // pebble this VM never made: blank questions over it would let a full payload replace its
                            // answers. Leave instead; the stack below is the origin.
                            if (detail.pebble != null && completed == null) {
                                finishElsewhere(id)
                                return@onSuccess
                            }
                            if (detail.pebble == null) {
                                before = detail
                            }
                            _uiState.update {
                                it.copy(
                                    momentName = detail.name,
                                    isMomentLoaded = true,
                                    happenedAt = detail.happenedAt,
                                    hasWords = detail.hasWords,
                                    hasVoice = detail.voice != null,
                                    momentPeople = detail.people.map { person -> person.id },
                                )
                            }
                        }.onFailure { logFailure(TAG, "moment load failed; the end screen shows no name, week or words row", it, Log.WARN) }
                }
            // Silent (A-5), and at once: an answer given now joins the older ones.
            val older = userId?.let { snapshots.load(id, it) }
            if (older != null) model.restore(older.toSentence(knownDomainIds = null))
            val checking = viewModelScope.launch { if (older != null) takeOffRetired(older) }
            draftCheck = checking
            viewModelScope.launch {
                checking.join()
                addDraftPeople(id)
            }
            // Each answer is on the device as soon as it is given.
            viewModelScope.launch {
                model.state
                    .map { it.draft }
                    .distinctUntilChanged()
                    .collect { saveDraft() }
            }
        }

        /** The one thing a draft may hold that nothing could undo: see [domainsToTrust]. It may wait for the lists. */
        private suspend fun takeOffRetired(older: CompleteSnapshot) {
            if (!refs.hasLoaded) {
                runCatchingCancellable { refs.loadIfMissing() }
                    .onFailure { logFailure(TAG, "reference data load failed; the draft stays unchecked", it, Log.WARN) }
            }
            val kept = older.toSentence(refs.domainsToTrust(older.domainIds)).domainIds
            model.takeOffRetired(restored = older.toSentence(knownDomainIds = null).domainIds, kept = kept)
        }

        /** A pebble this flow did not make. */
        private fun isFromElsewhere(pebble: MomentPebble): Boolean = !isMade && unanswered.none { it.made(pebble) }

        private fun finishElsewhere(id: String) {
            isFinishedElsewhere = true
            userId?.let { snapshots.forgetAnswers(id, it) }
            leave(CompleteFlowEffect.Dismiss)
        }

        /**
         * An older draft's people join the moment's as the flow opens (#1871). Not cut short by leaving: once sent, they must
         * leave the draft, or a later visit would add back someone taken off meanwhile.
         */
        private suspend fun addDraftPeople(id: String) {
            momentLoad?.join()
            if (isFinishedElsewhere) return
            withContext(NonCancellable) {
                peopleWriter.add(
                    momentId = id,
                    pending = { draft.pendingSoulIds },
                    readPeople = {
                        val read = readWithin(id, "people", isLimited = false)
                        if (read?.pebble?.let(::isFromElsewhere) == true) {
                            finishElsewhere(id)
                            null
                        } else {
                            read?.people?.map { it.id }
                        }
                    },
                    settle = { settleDraftPeople(id, it) },
                )
            }
        }

        /**
         * Whoever is written, or is gone, leaves the sentence and the draft on the device. That one is edited where it lies:
         * this flow may be closed by now, and another one may have written its own answers there.
         */
        private fun settleDraftPeople(
            id: String,
            answer: DraftPeopleAnswer,
        ) {
            val left =
                when (answer) {
                    is DraftPeopleAnswer.Added -> {
                        answer.people?.let { people -> _uiState.update { it.copy(momentPeople = people) } }
                        emptyList()
                    }
                    is DraftPeopleAnswer.Kept -> answer.pending
                }
            val settled = draft.pendingSoulIds - left.toSet()
            if (settled.isEmpty()) return
            model.settlePendingPeople(left)
            val owner = userId ?: return
            snapshots.load(id, owner)?.let { snapshots.save(id, owner, it.withoutPeople(settled)) }
        }

        /** The sentence as it stands, on the device. Nothing once the moment has its pebble. */
        private fun saveDraft() {
            val id = momentId ?: return
            val owner = userId ?: return
            if (!isMade && !isFinishedElsewhere) snapshots.save(id, owner, CompleteSnapshot.from(draft))
        }

        /** The app leaves the screen, and may not come back. */
        fun onStopped() = saveDraft()

        /** ✕ never asks (A-4): the answers stay on the device and resume next time. */
        fun onClose() {
            if (isSending || isLeaving || isSavingCard()) return
            saveDraft()
            leave(if (completed != null) CompleteFlowEffect.Closed else CompleteFlowEffect.Dismiss)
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
            if (choice != null) showCard() else leave(CompleteFlowEffect.Finished)
        }

        /** Once, forward only, from the end screen of a finished pebble. */
        private fun showCard() {
            val now = _uiState.value
            if (now.completed == null || now.successPhase != SuccessPhase.RICHER) return
            buzz(TapHaptic.ADVANCE)
            _uiState.update { it.copy(successPhase = SuccessPhase.CARD) }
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
                        }.onFailure {
                            logFailure(
                                TAG,
                                "moment re-read after Edit moment failed; the words row keeps its state",
                                it,
                                Log.WARN,
                            )
                        }
                }
        }

        /** The end screen's collection row (null removes): one `complete_pebble` carrying only that key. */
        fun editCollection(collectionId: String?) {
            val id = momentId ?: return
            edit(PebbleCompletePayload(id, collectionIds = listOfNotNull(collectionId))) { model.settleCollection(collectionId) }
        }

        /** The sharing sheet saved: [audiences] says it. A re-read it crossed leaves again, for the words it was to bring. */
        fun onAudienceSaved() {
            _uiState.update { it.copy(editErrorRes = null) }
            if (rereading?.isActive == true) readAgain()
        }

        /** The sheet's save had no answer: the row says nobody until the moment is read again. */
        fun onAudienceUnknown() = readAgain()

        /** The sheet had no moment to open on: the offline copy, under the rows. */
        fun onSharingUnavailable() = _uiState.update { it.copy(editErrorRes = R.string.sharing_unavailable, failures = it.failures + 1) }

        /**
         * One edit at a time: a second tap while one runs is ignored (the rows are greyed meanwhile). A
         * failure keeps the old value and shows the line. It runs in [viewModelScope], as every write of this
         * flow's end screen: the rows are edits of a pebble that already exists, so nothing is lost by leaving.
         */
        private fun edit(
            payload: PebbleCompletePayload,
            apply: () -> Unit,
        ) {
            if (_uiState.value.isEditing) return
            _uiState.update { it.copy(isEditing = true, editErrorRes = null) }
            viewModelScope.launch {
                runCatchingCancellable { writes.completePebble(payload) }.fold(
                    onSuccess = {
                        apply()
                        buzz(TapHaptic.SELECTION)
                        _uiState.update { it.copy(isEditing = false) }
                    },
                    onFailure = { error ->
                        logFailure(TAG, "end-screen edit failed", error)
                        buzz(TapHaptic.WARNING)
                        _uiState.update {
                            it.copy(
                                isEditing = false,
                                editErrorRes = momentWriteErrorRes(error.toDataError()),
                                failures = it.failures + 1,
                            )
                        }
                    },
                )
            }
        }

        fun onSystemBack() {
            when {
                isSending || isLeaving || isSavingCard() -> Unit
                completed != null || !model.back() -> onClose()
            }
        }

        /**
         * What stands in for a pre-write read that failed or was slow (3 s): the start read, but only before this
         * flow's first write. After one, a pebble of ours may exist, so the start read is stale and nothing is proposed.
         */
        private fun startRead(): MomentDetail? = before.takeIf { unanswered.isEmpty() }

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
            attempt?.onFailure { logFailure(TAG, "$what moment read failed", it, Log.WARN) }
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
            val valence = draft.valence
            val soulsById = refs.souls.associateBy { it.id }
            val names = detail.people.associate { it.id to it.name }
            val emotions = draft.emotionIds.mapNotNull { palettes.byEmotionId[it] }.map { EmotionRef(it.id, it.slug, it.name) }
            return base.copy(
                pebbleId = result.pebbleId,
                intensity = valence?.intensity ?: base.intensity,
                positiveness = valence?.positiveness ?: base.positiveness,
                emotion = emotions.firstOrNull(),
                secondaryEmotion = emotions.getOrNull(1),
                glyph = result.glyph,
                souls =
                    _uiState.value.people.mapNotNull { id ->
                        (soulsById[id]?.name ?: names[id])?.let { ObjectSoul(id, it) }
                    },
            )
        }

        /** New content for an open card; the ratio is the cached one, else probed (see [settleRatio]). */
        private fun settleCard(detail: MomentDetail) {
            val card = choice ?: return
            val prefix = detail.sortedSnaps.firstOrNull()?.storagePath
            val ratio = prefix?.let(snapAspect::cached)
            val snapshot = cardSnapshot(detail, ratio, completed)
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

        /** The server refused the draft's collection. Off a fresh list it is gone, and without it the next try passes. */
        private suspend fun dropCollectionIfGone() {
            if (!refs.refreshCollections()) return
            val known = refs.collections.map { it.id }
            if (draft.collectionId !in known) model.settleCollection(null)
        }

        /** No pebble: the sentence stays, whole, with the reason and the same button to try again. */
        private fun fail(
            @StringRes messageRes: Int,
        ) {
            _uiState.update { it.copy(errorRes = messageRes, failures = it.failures + 1) }
            model.sendingFailed()
            saveDraft()
        }

        /** "See my pebble". */
        fun complete() {
            val id = momentId ?: return
            if (!draft.isComplete || isSending) return
            if (userId == null) {
                Log.e(TAG, "complete: no current user")
                buzz(TapHaptic.WARNING)
                _uiState.update { it.copy(errorRes = R.string.record_signed_out_error, failures = it.failures + 1) }
                return
            }
            if (!model.beginSending()) return
            saveDraft()
            viewModelScope.launch {
                withContext(NonCancellable) { makePebble(id) }
            }
        }

        private suspend fun makePebble(id: String) {
            // Never before the load has answered; a failed load answers too, and must not block making a pebble.
            momentLoad?.join()
            // Nor before the draft is checked, or a retired domain would have the pebble refused.
            draftCheck?.join()
            if (isFinishedElsewhere) {
                model.cancelSending()
                return
            }
            // The flow was cleared during that wait: the draft stays for next time, whole. Or its only domain was retired.
            if (draftCheck?.isCancelled == true || !draft.isComplete) {
                Log.w(TAG, "the draft is unchecked or no longer complete; no pebble is made")
                model.cancelSending()
                return
            }
            // Read before every write, as iOS: a pebble made elsewhere since `start` (with a card of its
            // own) must never be overwritten by this flow's answers and proposal.
            // One write of the moment's people at a time on this phone: the read it is built on comes after the last one.
            val read =
                peopleWrites.lockOf(id).withLock {
                    val held = draft.pendingSoulIds
                    val fresh = readWithin(id, "pre-write", isLimited = held.isEmpty())
                    val read = fresh ?: startRead()
                    // A pebble this flow did not make is never overwritten, as `start` decides for its own read.
                    val found = read?.pebble
                    if (found != null && isFromElsewhere(found)) {
                        model.cancelSending()
                        finishElsewhere(id)
                        return
                    }
                    lastPreWriteRead = read ?: lastPreWriteRead
                    // Before the pebble: were it made first, a failure here would leave it without its people.
                    val people = peopleWriter.addHeld(id, held, fresh?.people?.map { it.id })
                    settleDraftPeople(id, people)
                    if (people is DraftPeopleAnswer.Kept) {
                        fail(people.error?.let(::momentWriteKnownErrorRes) ?: R.string.complete_partial_failure)
                        return
                    }
                    read
                }
            val sentence = draft
            val existing = CompleteSkin.existing(read)
            // Nothing read, nothing proposed: the key is left out and the server keeps what it holds.
            val proposal = read?.let { CompleteSkin.proposalFor(it, sentence.domainIds, refs.domains) }
            sentProposal = proposal
            sentExisting = existing
            val before = unanswered
            val payload =
                PebbleCompletePayload.from(id, sentence).copy(skin = proposal?.let { CompleteSkin.firstCall(it, existing) })
            unanswered = before + payload
            runCatchingCancellable { writes.completePebble(payload) }
                .onSuccess { onMade(id, it, sentence, attemptedBefore = before.isNotEmpty()) }
                .onFailure {
                    logFailure(TAG, "complete_pebble failed", it)
                    val error = it.toDataError()
                    // A verdict that stored nothing says nothing about an earlier write that lost its answer:
                    // back to what was true before this attempt. A lost answer is unknown.
                    if (error.storedNothing()) unanswered = before
                    if (error == DataError.Conflict("collection_not_owned")) dropCollectionIfGone()
                    // The moment is already saved: a failure without copy of its own says only that (D6).
                    fail(momentWriteKnownErrorRes(error) ?: R.string.complete_partial_failure)
                }
        }

        private suspend fun onMade(
            id: String,
            pebbleId: String,
            sentence: SentenceDraft,
            attemptedBefore: Boolean,
        ) {
            isMade = true
            snapshots.clear(id)
            // Path shows the moment's week when it is next on screen (R14).
            focusRequests.request(id)
            val (delta, glyph, after) =
                coroutineScope {
                    val delta = async { writes.karmaDelta(pebbleId, KarmaReason.PEBBLE_CREATED) }
                    val glyph =
                        async {
                            runCatchingCancellable { reads.resolveGlyph(pebbleId) }
                                .onFailure { logFailure(TAG, "glyph resolve failed", it, Log.WARN) }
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
            val quiet = sentence.valence?.quietSuccess == true
            if (!quiet) {
                karma.notifyEarned(delta ?: 0, KarmaReason.PEBBLE_CREATED, presentsCapsule = false)
                isCheckOwed = true
            }
            // The pebble is made: whatever becomes of its picture, its end screen shows.
            runCatchingCancellable { withTimeoutOrNull(PAGE_WARM_WAIT_MS) { prepareStone(result, sentence) } }
                .onFailure { Log.w(TAG, "the stone was not made ahead", it) }
            // Silent: the stone's ceremony has its own haptics, whatever the moment (#1692).
            model.done()
            _uiState.update { it.copy(completed = result, errorRes = null) }
        }
    }

/**
 * Whether [pebble] is what this payload made. Edited elsewhere since, it is no longer: it is then left as it was found. Filed
 * elsewhere since, it still is.
 */
private fun PebbleCompletePayload.made(pebble: MomentPebble): Boolean = copy(collectionIds = null).isHeldBy(pebble)
