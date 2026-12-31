package app.pbbls.android.features.path.kept

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.takeSafely
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.CompleteSnapshotStoring
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.forgetAnswers
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.model.AttachedVoice.UploadState
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.VoiceSavePayload
import app.pbbls.android.core.ui.momentWriteErrorRes
import app.pbbls.android.core.ui.momentWriteKnownErrorRes
import app.pbbls.android.features.path.PathChange
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.PendingShare
import app.pbbls.android.features.path.sharing.PendingShares
import app.pbbls.android.features.path.sharing.PeoplePhase
import app.pbbls.android.features.path.sharing.ShareOutcome
import app.pbbls.android.features.path.sharing.SharingChoice
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.ShowOutcome
import app.pbbls.android.features.path.sharing.ShowProposal
import app.pbbls.android.features.path.sharing.ShowToOneMore
import app.pbbls.android.features.path.sharing.ShowToOneMoreFactory
import app.pbbls.android.features.path.voice.VoiceFormController
import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "kept"

/** What was typed and not saved yet, one key per field. The share that failed is never here ([PendingShares]). */
private const val KEY_NAME = "kept-name"
private const val KEY_WORDS = "kept-words"
private const val KEY_WHEN = "kept-when-epoch"
private val TYPED_KEYS = listOf(KEY_NAME, KEY_WORDS, KEY_WHEN)

/** Beside each, what the server may hold of it that is not another device's ([OwnFields]). */
private const val KEY_OWN_NAMES = "kept-own-names"
private const val KEY_OWN_WORDS = "kept-own-words"
private const val KEY_OWN_WHENS = "kept-own-when-epochs"
private val OWN_KEYS = listOf(KEY_OWN_NAMES, KEY_OWN_WORDS, KEY_OWN_WHENS)

/** A voice recorded here, on its way to the moment. */
private enum class Take { NONE, GOING, FAILED }

/** Whether the page can say who is noted. */
private enum class People { KNOWN, READING, UNREADABLE }

/**
 * The page a moment is on once it is kept (F4, F5, F12): what it is, who sees it, and three doors. A moment kept at once
 * (Home's camera, a voice) has its fields here too, and "Show to…".
 *
 * - **Fields** save on leaving them, on OK, when the date's picker closes, before every door, Done and Show, and when the
 *   app stops, always through one [SaveQueue]. Only what changed is sent. A save that failed keeps the page and the text;
 *   a second way out then asks.
 * - **Who sees it** is what [AudienceKnowledge] can say and nothing else. A share that failed is taken up from
 *   [PendingShares]; only [onShow], a tap on a button that names them, ever shows the moment to anyone.
 * - **Reads** come at the start, on each resume and after each write. One that crossed a save of the fields says nothing
 *   of them; a field left alone here follows what another device wrote.
 *
 * Known limit, left open: the page of a moment without a voice does not learn of one added on another device meanwhile,
 * and a voice then recorded here replaces it without a word. A take still uploading when the process dies is lost.
 */
@HiltViewModel
class KeptViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val moments: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val supabase: SupabaseServicing,
        private val audiences: AudienceKnowledge,
        private val pendingShares: PendingShares,
        private val peopleWrites: PeopleWrites,
        private val pathChanges: PathChanges,
        private val snapshots: CompleteSnapshotStoring,
        private val achievements: AchievementsServicing,
        private val haptics: HapticsPreference,
        val snapAspect: SnapAspectCache,
        sharing: SharingChoiceFactory,
        showing: ShowToOneMoreFactory,
        voices: VoiceFormControllerFactory,
        machines: VoiceMachineFactory,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow<KeptUiState>(KeptUiState.Loading)
        val uiState: StateFlow<KeptUiState> = mutableState.asStateFlow()

        private val effectsOut = UiEffects<KeptEffect>(viewModelScope)
        val effects: Flow<KeptEffect> = effectsOut.flow

        /** Pebbles' haptics switch, asked at each buzz. */
        val hapticsOn: Boolean get() = haptics.isOn

        /** Plays the moment's saved voice. */
        val player: VoicePlayer = machines.player(viewModelScope)

        private val choice: SharingChoice = sharing.create(viewModelScope)

        /** "Show this moment to Tom too?", and the share to that one person when it did not go through. */
        private val oneMore: ShowToOneMore = showing.create()

        private var momentId = ""
        private var keptAtOnce = false
        private var detail: MomentDetail? = null
        private var hasFailed = false
        private var loadJob: Job? = null
        private var resumeCount = 0
        private var people = People.KNOWN
        private var hasStartedPebble = false

        /** Moves when the people stop being known: a read begun before says nothing of them. */
        private var peopleTurn = 0

        /** The page is closing for good: nothing more is said or done. */
        private var isOver = false

        // ---- Fields ----
        private var saver: KeptFieldsSaver? = null
        private var fields: KeptFields? = null
        private var fieldsVersion = 0

        @StringRes private var fieldsErrorRes: Int? = null

        private val mutableWayOut = MutableStateFlow(KeptWayOut.FREE)
        val wayOut: StateFlow<KeptWayOut> = mutableWayOut.asStateFlow()
        private val queue = SaveQueue<KeptFields>(viewModelScope, ::saveFields)

        // ---- A voice ----
        private val take = MutableStateFlow(Take.NONE)
        private var isSavingTake = false

        @StringRes private var takeErrorRes: Int? = null
        val voiceForm: VoiceFormController =
            voices.create(
                scope = viewModelScope,
                userId = {
                    supabase.session
                        ?.user
                        ?.id
                },
                isFrozen = { isSavingTake || isOver },
                onRetryRefused = ::refuseTakeRetry,
                // Now, and not when its state is heard of: a Done pressed at once must find it.
                onKept = { _ ->
                    take.value = Take.GOING
                    publish()
                },
            )

        // ---- Shares ----

        /** The share the bar's button asked for that was refused, or lost: null once it is settled. */
        private var pending: PendingShare? = null
        private var era = pendingShares.era

        /** What is left to say of a share that is over without having shown the moment to everyone picked. */
        private var lastWord: ShareNotice? = null

        private var shareJob: Job? = null
        private var checkJob: Job? = null
        private var leaving: Job? = null
        private var holds = 0
        private var failures = KeptFailures()

        /** The read that follows a share that failed is on its way. */
        private var isReadingShare = false

        /** The last share of [oneMore] left something for the page to say or to open. */
        private var isOneMoreHeld = false

        init {
            viewModelScope.launch { merge(audiences.named, audiences.unsure).collect { publish() } }
            viewModelScope.launch {
                choice.state.collect { now ->
                    // The last person the refused share was for is no longer a connection.
                    if (pending != null && now.pick.isMe) forgetShare(ShareNotice.StaysWithYou)
                    publish()
                }
            }
            viewModelScope.launch { oneMore.state.collect { publish() } }
            viewModelScope.launch { voiceForm.voice.collect(::onVoice) }
        }

        // MARK: - The moment

        /** Idempotent. */
        fun start(
            id: String,
            keptAtOnce: Boolean,
        ) {
            if (momentId == id) return
            momentId = id
            this.keptAtOnce = keptAtOnce
            oneMore.start(id)
            era = pendingShares.era
            pendingShares.get(id)?.takeIf { it.adds == null }?.let {
                pending = it
                choice.resume(it.choice)
            }
            choice.load(id)
            load()
        }

        fun retry() = load(isAsked = true)

        /** @param isAsked by the person, not by the page itself: see [AudienceKnowledge.read]. */
        private fun load(isAsked: Boolean = false) {
            hasFailed = false
            publish()
            reload(isAsked)
        }

        /** The people on the page are not to be trusted: they go, the rest of it stays, and the moment is read again. */
        private fun reloadPeople() {
            people = People.READING
            peopleTurn += 1
            publish()
            reload()
        }

        private fun reload(isAsked: Boolean = false): Job {
            loadJob?.cancel()
            return viewModelScope.launch { fetch(isAsked) }.also { loadJob = it }
        }

        /** Back in front: from a door, from the invite screen, or from another app. The first one is the start's own. */
        fun onResumed() {
            resumeCount += 1
            if (resumeCount == 1 || momentId.isEmpty() || isOver) return
            // On this phone, so at once: the door just come back from is the one that says it.
            readStartedPebble()
            publish()
            if (peopleWrites.takeStalePage(momentId)) reloadPeople() else reload()
            val now = choice.state.value
            if (now.hasNoConnection || now.people == PeoplePhase.FAILED) choice.load(momentId)
        }

        /** False when the moment could not be read. */
        private suspend fun fetch(isAsked: Boolean = false): Boolean {
            peopleWrites.awaitIdle(momentId)
            val turn = saver?.turn
            val peopleBefore = peopleTurn
            val read = runCatchingCancellable { audiences.read(momentId, isAsked) { moments.loadMoment(momentId) } }
            read
                .onSuccess {
                    if (peopleBefore == peopleTurn) people = People.KNOWN
                    onRead(it, crossedASave = turn != saver?.turn)
                }.onFailure {
                    logFailure(TAG, "moment load failed", it)
                    if (people == People.READING) people = People.UNREADABLE
                    if (it is NoSuchElementException) onGone() else hasFailed = detail == null
                }
            publish()
            return read.isSuccess
        }

        private fun onRead(
            fresh: MomentDetail,
            crossedASave: Boolean,
        ) {
            if (detail?.voice?.id != fresh.voice?.id) player.clear()
            val before = detail
            detail = if (crossedASave && before != null) fresh.withFieldsOf(before) else fresh
            hasFailed = false
            if (fresh.pebble != null) {
                supabase.session
                    ?.user
                    ?.id
                    ?.let { snapshots.forgetAnswers(momentId, it) }
            }
            readStartedPebble()
            if (keptAtOnce && !crossedASave) readFields(KeptFields.of(fresh))
            tellChoice()
            settleShare()
        }

        /** A draft with no answer in it loads as null. */
        private fun readStartedPebble() {
            val owner = supabase.session?.user?.id
            hasStartedPebble = owner != null && snapshots.load(momentId, owner) != null
        }

        private fun MomentDetail.withFieldsOf(other: MomentDetail) =
            copy(name = other.name, description = other.description, happenedAt = other.happenedAt)

        /** What the choice has to know of the moment, the text on screen included: it is saved before any share. */
        private fun tellChoice() {
            val moment = detail ?: return
            val shown = fields ?: KeptFields.of(moment)
            choice.contentChanged(shown.name, shown.description, hasPhoto = moment.snaps.isNotEmpty(), hasVoice = moment.voice != null)
        }

        /** Deleted on another device. */
        private fun onGone() {
            if (isOver) return
            isOver = true
            pendingShares.clear(momentId)
            forgetTyped()
            pathChanges.send(PathChange.MomentDeleted(momentId))
            effectsOut.emit(KeptEffect.Gone)
        }

        private fun publish() {
            val moment = detail
            mutableState.value =
                when {
                    moment != null -> contentOf(moment).withQuestion()
                    hasFailed -> KeptUiState.Error
                    else -> KeptUiState.Loading
                }
        }

        private fun contentOf(moment: MomentDetail) =
            KeptUiState.Content(
                detail = moment.withSharing(audiences.of(moment.id)).let { if (people == People.KNOWN) it else it.withPeople(emptyList()) },
                peopleErrorRes = R.string.souls_load_error.takeIf { people == People.UNREADABLE },
                arePeopleKnown = people == People.KNOWN,
                keptAtOnce = keptAtOnce,
                canRecord = voiceForm.canRecord,
                fields = fields ?: KeptFields.of(moment),
                fieldsVersion = fieldsVersion,
                fieldsErrorRes = fieldsErrorRes,
                take = (voiceForm.voice.value as? FormVoice.Pending)?.takeIf { take.value != Take.NONE },
                takeErrorRes = takeErrorRes,
                choice = choice.state.value,
                notice = noticeNow(),
                isSharing = shareJob?.isActive == true,
                isChecking = checkJob?.isActive == true,
                isLeaving = leaving?.isActive == true,
                holds = holds,
                failures = failures,
                isNoticeSettled = !isOver && !isReadingShare,
                hasStartedPebble = hasStartedPebble,
            )

        /** Never beside the bar, which asks the same of everyone, nor while who sees the moment is to be settled. */
        private fun KeptUiState.Content.withQuestion(): KeptUiState.Content {
            val isSettled =
                when (notice) {
                    ShareNotice.Refused, ShareNotice.Unchecked, is ShareNotice.NotAdded -> false
                    ShareNotice.StaysWithYou, ShareNotice.SomeoneGone, null -> true
                }
            val showing = oneMore.state.value
            val canAsk = isSettled && !showsBar && arePeopleKnown
            val asked = showing.sending ?: if (canAsk) showing.question(detail) else null
            return copy(
                question = asked,
                hasQuestionProblem = asked != null && showing.hasProblem(asked),
                failures = failures.copy(share = failures.share + showing.failures),
            )
        }

        // MARK: - The fields

        /** A name longer than the limit, from another device, stays whole until it is edited here. */
        fun onNameChange(raw: String) = edit { it.copy(name = raw.takeSafely(CaptureFlowModel.NAME_LIMIT)) }

        fun onWordsChange(raw: String) = edit { it.copy(description = raw.takeSafely(CaptureFlowModel.DESCRIPTION_LIMIT)) }

        /** The picker closed on another date. */
        fun onWhenChange(value: OffsetDateTime) {
            edit { it.copy(happenedAt = value) }
            startFlush()
        }

        /** The keyboard left a field, or its OK was pressed. */
        fun onFieldLeft() = startFlush()

        /** The app leaves the screen, and may not come back. */
        fun onAppStopped() {
            startFlush()
            player.stop()
        }

        fun onRetryFields() = startFlush()

        /** True once everything typed is saved; false keeps the page, which says why. */
        suspend fun flush(): Boolean = queue.flush()

        /** [flush] for a press, which a failure ends. */
        private suspend fun flushOrHold(): Boolean = flush().also { if (!it) holds += 1 }

        private fun startFlush() {
            // A text given up is not sent as the page goes.
            if (!isOver) queue.start()
        }

        private fun edit(change: (KeptFields) -> KeptFields) {
            val before = fields ?: return
            // Nothing is typed under a share: what was sent is what they see.
            if (isOver || shareJob?.isActive == true) return
            val now = change(before)
            fields = now
            // Another text: its own way out is to be tried first.
            mutableWayOut.value = KeptWayOut.FREE
            keepTyped(now)
            queue.edit(now)
            tellChoice()
            publish()
        }

        private suspend fun saveFields(typed: KeptFields) {
            val saver = saver ?: return
            fieldsErrorRes = null
            publish()
            try {
                saver.save(typed)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                logFailure(TAG, "save_moment of the fields failed", failure)
                if (failure.toDataError() == DataError.NotFound) {
                    onGone()
                } else {
                    failures = failures.copy(fields = failures.fields + 1)
                    fieldsErrorRes =
                        if (failure is EmptyMomentException) {
                            R.string.moment_error_empty
                        } else {
                            momentWriteErrorRes(failure.toDataError())
                        }
                }
                publish()
                throw failure
            }
            fields?.let(::keepTyped)
            mutableWayOut.value = KeptWayOut.FREE
            publish()
        }

        private suspend fun sendFields(payload: MomentSavePayload) {
            // Before it leaves: the app may be stopping, and killed before the answer.
            fields?.let(::keepTyped)
            writes.saveMoment(payload)
            detail =
                detail?.let { moment ->
                    moment.copy(
                        name = if (payload.name == null) moment.name else payload.name.ifEmpty { null },
                        description = if (payload.description == null) moment.description else payload.description.ifEmpty { null },
                        happenedAt = payload.happenedAt ?: moment.happenedAt,
                    )
                }
        }

        /** The moment as read: it fills the fields the first time, then only those left alone here. */
        private fun readFields(fresh: KeptFields) {
            val known = saver
            val shown = fields
            if (known == null || shown == null) {
                saver =
                    KeptFieldsSaver(
                        momentId = momentId,
                        held = fresh,
                        hasMedia = { detail?.let { it.snaps.isNotEmpty() || it.voice != null } == true },
                        send = ::sendFields,
                    )
                val typed = typedBefore(fresh)
                fields = typed
                if (saver?.changes(typed) != null) {
                    queue.edit(typed)
                } else {
                    // Its save had landed.
                    forgetTyped()
                    mutableWayOut.value = KeptWayOut.FREE
                }
                return
            }
            val merged = known.merge(shown, fresh)
            // The save whose answer was lost had landed.
            if (known.changes(merged) == null) {
                fieldsErrorRes = null
                mutableWayOut.value = KeptWayOut.FREE
            }
            if (merged != shown) {
                fields = merged
                fieldsVersion += 1
            }
            queue.edit(merged)
            keepTyped(merged)
        }

        private fun keepTyped(now: KeptFields) {
            val changes = saver?.changes(now)
            savedState[KEY_NAME] = now.name.takeIf { changes?.name != null }
            savedState[KEY_WORDS] = now.description.takeIf { changes?.description != null }
            savedState[KEY_WHEN] = now.happenedAt.toEpochSecond().takeIf { changes?.happenedAt != null }
            val own = saver?.own
            savedState[KEY_OWN_NAMES] = own?.names?.takeIf { changes?.name != null }?.let(::ArrayList)
            savedState[KEY_OWN_WORDS] = own?.descriptions?.takeIf { changes?.description != null }?.let(::ArrayList)
            savedState[KEY_OWN_WHENS] = own?.dates?.takeIf { changes?.happenedAt != null }?.toLongArray()
        }

        private fun forgetTyped() = (TYPED_KEYS + OWN_KEYS).forEach { savedState.remove<Any>(it) }

        /** A key holds a value only while its field is not saved. */
        private fun hasTypedBefore(): Boolean = TYPED_KEYS.any { savedState.get<Any>(it) != null }

        /** Over the moment as read, what an earlier process had typed and not seen saved, unless another device wrote since. */
        private fun typedBefore(fresh: KeptFields): KeptFields =
            restoredFields(
                fresh = fresh,
                name = savedState[KEY_NAME],
                description = savedState[KEY_WORDS],
                happenedAt =
                    savedState.get<Long>(KEY_WHEN)?.let { OffsetDateTime.ofInstant(Instant.ofEpochSecond(it), ZoneId.systemDefault()) },
                own =
                    OwnFields(
                        names = savedState.get<ArrayList<String>>(KEY_OWN_NAMES).orEmpty(),
                        descriptions = savedState.get<ArrayList<String>>(KEY_OWN_WORDS).orEmpty(),
                        dates = savedState.get<LongArray>(KEY_OWN_WHENS)?.toList().orEmpty(),
                    ),
            )

        // MARK: - The ways out

        /**
         * Done, ✕ and system back: they show the moment to nobody. A voice on its way is waited for; one that failed keeps
         * the page, which offers to send it again or to remove it. So does a text that will not save, the first time; the
         * second time the page asks whether to leave without it, or nobody could go offline. A share on its way is waited
         * for too; one that fails then keeps the page once, to be read.
         */
        fun onDone() {
            // Not read yet: what an earlier process had typed is not in the queue, and nothing here can save it.
            if (saver == null && hasTypedBefore()) {
                if (!isOver) stayWithText()
                return
            }
            whenFree {
                val isShareRead = awaitShare()
                val isSaved = flushWithTake()
                when {
                    isOver -> Unit
                    take.value != Take.NONE -> holds += 1
                    isSaved && !isShareRead -> holds += 1
                    isSaved -> leave()
                    else -> stayWithText()
                }
            }
        }

        /** [flush], once a voice on its way has landed or failed: what was typed meanwhile too. */
        private suspend fun flushWithTake(): Boolean {
            val isSaved = flush()
            if (take.value != Take.GOING) return isSaved
            take.first { it != Take.GOING }
            return flush()
        }

        /**
         * Every way on or out waits for a share on its way: its answer comes within the client's time limit, offline too.
         * False when it has just failed: the page stays once, for that to be read.
         */
        private suspend fun awaitShare(): Boolean {
            val share = shareJob?.takeIf { it.isActive } ?: return true
            share.join()
            return noticeNow() == null && !isOneMoreHeld
        }

        /** A text is not saved: the first way out stays and the page says why, the next one asks. */
        private fun stayWithText() {
            mutableWayOut.value = if (wayOut.value == KeptWayOut.FREE) KeptWayOut.HELD else KeptWayOut.ASKS
            holds += 1
        }

        /** The question's Leave: what was typed is given up, and the moment stays as it was last saved. */
        fun onLeaveWithoutSaving() {
            if (wayOut.value != KeptWayOut.ASKS || isOver) return
            mutableWayOut.value = KeptWayOut.FREE
            forgetTyped()
            leave()
            publish()
        }

        fun onKeepEditing() {
            if (wayOut.value == KeptWayOut.ASKS) mutableWayOut.value = KeptWayOut.HELD
            publish()
        }

        private fun leave() {
            if (isOver) return
            isOver = true
            player.stop()
            // A first moment ticks the checklist, here rather than over the page.
            achievements.fireCheck()
            effectsOut.emit(KeptEffect.Done)
        }

        fun onDoor(door: KeptDoor) {
            player.stop()
            when (door) {
                KeptDoor.PEOPLE ->
                    afterSaving {
                        // Never on people nobody can say.
                        detail?.takeIf { people == People.KNOWN }?.let { effectsOut.emit(KeptEffect.AskPeople(it)) }
                    }
                // The pebble's end closes this page too, whichever way it goes on: a voice not on the moment would go with it.
                KeptDoor.PEBBLE -> afterSaving(withTake = true) { effectsOut.emit(KeptEffect.MakePebble) }
                // The recorder opens over the page, which stays: the text has not to be waited for.
                KeptDoor.VOICE -> {
                    startFlush()
                    whenFree {
                        when {
                            isOver -> Unit
                            awaitShare() -> voiceForm.openRecorder()
                            else -> holds += 1
                        }
                    }
                }
            }
        }

        /** The row that says who was there, once someone was. */
        fun onPeopleRow() = onDoor(KeptDoor.PEOPLE)

        fun onSharingRow() {
            player.stop()
            afterSaving {
                val moment = detail ?: return@afterSaving
                effectsOut.emit(KeptEffect.ChangeSharing(moment.withSharing(audiences.of(momentId))))
            }
        }

        /** Goes on once a share on its way was answered and everything typed is saved; [withTake], the voice too. */
        private fun afterSaving(
            withTake: Boolean = false,
            then: suspend () -> Unit,
        ) = whenFree {
            val isShareRead = awaitShare()
            val isSaved = if (withTake) flushWithTake() else flush()
            when {
                isOver -> Unit
                isSaved && isShareRead && (!withTake || take.value == Take.NONE) -> then()
                else -> holds += 1
            }
        }

        /** A second press meanwhile is the same press. */
        private fun whenFree(press: suspend () -> Unit) {
            if (isOver || leaving?.isActive == true) return
            leaving = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { press() }
            leaving?.invokeOnCompletion { publish() }
            publish()
        }

        // MARK: - The voice

        fun playVoice() {
            player.loadAndPlay(detail?.voice ?: return)
        }

        fun stopVoice() = player.stop()

        private fun onVoice(voice: FormVoice?) {
            when ((voice as? FormVoice.Pending)?.voice?.state) {
                null -> endTake()
                UploadState.UPLOADING -> {
                    takeErrorRes = null
                    take.value = Take.GOING
                }
                UploadState.FAILED -> failTake(R.string.voice_save_error_failed)
                UploadState.UPLOADED -> saveTake()
            }
            publish()
        }

        fun onRetryTake() {
            if (take.value != Take.FAILED) return
            when {
                voiceForm.payload != null -> saveTake()
                !voiceForm.retryUpload() -> refuseTakeRetry()
            }
        }

        /** Only the account that recorded it sends it. */
        private fun refuseTakeRetry() {
            failTake(R.string.record_signed_out_error)
            publish()
        }

        private fun endTake() {
            takeErrorRes = null
            take.value = Take.NONE
        }

        private fun failTake(
            @StringRes messageRes: Int,
        ) {
            takeErrorRes = messageRes
            failures = failures.copy(take = failures.take + 1)
            take.value = Take.FAILED
        }

        /** The take is in Storage: it joins the moment, alone in its save. */
        private fun saveTake() {
            val payload = voiceForm.payload ?: return
            if (isSavingTake) return
            isSavingTake = true
            takeErrorRes = null
            take.value = Take.GOING
            voiceForm.beginCommit()
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                withContext(NonCancellable) {
                    val failure =
                        try {
                            sendTake(payload)
                            null
                        } catch (failure: Exception) {
                            // A cancellation too: nothing cancels this block, so it is the request that was dropped.
                            failure
                        } finally {
                            isSavingTake = false
                        }
                    if (failure == null) {
                        detail = detail?.copy(voice = VoiceNote(payload.id, payload.storagePath, payload.durationMs))
                        voiceForm.completeCommit()
                        endTake()
                        tellChoice()
                        reload()
                    } else {
                        logFailure(TAG, "save_moment of the voice failed", failure)
                        val error = if (failure is CancellationException) DataError.Unknown(failure) else failure.toDataError()
                        voiceForm.abortCommit(error)
                        if (error ==
                            DataError.NotFound
                        ) {
                            onGone()
                        } else {
                            failTake(momentWriteKnownErrorRes(error) ?: R.string.voice_save_error_failed)
                        }
                    }
                    publish()
                }
            }
        }

        /** Its id is taken when an earlier save of it landed without an answer: then it is on the moment already. */
        private suspend fun sendTake(payload: VoiceSavePayload) {
            try {
                writes.saveMoment(MomentSavePayload(id = momentId.lowercase(), voice = payload))
            } catch (failure: Exception) {
                val isOnIt = failure.toDataError() == DataError.Duplicate && moments.momentIdOfVoice(payload.id) == momentId
                if (!isOnIt) throw failure
            }
        }

        // MARK: - Who sees it

        fun onPerson(id: String) = choose { choice.tapPerson(id) }

        fun onLevel(level: MomentAudience) = choose { choice.choose(level) }

        fun onPhotoAnswer(share: Boolean) {
            if (shareJob?.isActive != true) choice.answerPhoto(share)
        }

        fun onReloadPeople() = choice.load(momentId)

        /** Another choice than the one that failed is not that share any more. */
        private fun choose(change: () -> Unit) {
            if (shareJob?.isActive == true || choice.state.value.isUnchecked) return
            forgetShare()
            change()
            publish()
        }

        private fun forgetShare(lastWord: ShareNotice? = null) {
            oneMore.forget()
            pending = null
            pendingShares.clear(momentId)
            this.lastWord = lastWord
            if (lastWord != null) countShareFailure()
        }

        private fun holdShare(share: PendingShare) {
            pending = share
            pendingShares.set(momentId, share, era)
        }

        private fun countShareFailure() {
            failures = failures.copy(share = failures.share + 1)
        }

        private fun noticeNow(): ShareNotice? {
            val showing = oneMore.state.value
            return when {
                choice.state.value.isUnchecked -> ShareNotice.Unchecked
                pending != null -> ShareNotice.Refused
                showing.owed != null && !showing.isOwedUnsure -> ShareNotice.NotAdded(showing.owed)
                audiences.isUnsure(momentId) -> ShareNotice.Unchecked
                showing.isSomeoneGone -> ShareNotice.SomeoneGone
                else -> lastWord
            }
        }

        /** Who sees the moment is known again: a share that failed is over, or was refused. */
        private fun settleShare() {
            val known = audiences.of(momentId) ?: return
            if (choice.state.value.isHeld) return
            choice.momentRead(known)
            oneMore.settle(known)
            val owed = pending ?: return
            if (owed.isOwed(known)) holdShare(owed.copy(choice = choice.state.value)) else forgetShare()
        }

        /**
         * The bar's button, and Try again when it was refused: the moment is shown to who the button names, and to nobody
         * else. [said] is the choice it was drawn from: one that has changed since sends nothing, the new words are there.
         * When the line cannot name them all, this tap only reads the people, and the next one shares. They are shown
         * what is on screen: nothing leaves before the last text is saved.
         */
        fun onShow(said: SharingChoiceState) {
            val now = choice.state.value
            if (now.pick != said.pick || now.sharing != said.sharing) return
            if (isOver || shareJob?.isActive == true || leaving?.isActive == true || now.isUnchecked) return
            runShare {
                when {
                    // The moment first: the share may have landed since, or been made elsewhere.
                    now.mustReadPeople -> if (fetch(isAsked = true)) choice.readPeople() else countShareFailure()
                    now.pick.isMe || !now.isReady || !choice.hold() -> Unit
                    flushOrHold() -> {
                        // Whoever else was to be added is given up: who sees the moment is chosen anew.
                        oneMore.forget()
                        share()
                    }
                    else -> choice.release()
                }
            }
        }

        /** Try again, on the line that names [person]: they alone are asked for again. */
        fun onShowAgain(person: AddedPerson) {
            if (isOver || shareJob?.isActive == true || leaving?.isActive == true) return
            if (oneMore.beginRetry(person)) showToOneMore()
        }

        private fun runShare(block: suspend () -> Unit) {
            shareJob = viewModelScope.launch(start = CoroutineStart.ATOMIC) { withContext(NonCancellable) { block() } }
            shareJob?.invokeOnCompletion { publish() }
            publish()
        }

        private suspend fun share() {
            val outcome =
                try {
                    choice.share(momentId)
                } catch (e: CancellationException) {
                    logFailure(TAG, "the page went before its share was answered", e, Log.INFO)
                    return
                }
            // A lost answer is settled by Check again. The rest is read again: a refusal may be of a moment that is gone.
            isReadingShare = outcome != ShareOutcome.Unchecked
            if (outcome == ShareOutcome.Refused || outcome == ShareOutcome.Unchecked) countShareFailure()
            when (outcome) {
                ShareOutcome.Shared -> {
                    forgetShare()
                    pathChanges.send(PathChange.Audience(momentId))
                }
                ShareOutcome.Refused -> holdShare(PendingShare(choice.state.value))
                ShareOutcome.Unchecked -> {
                    holdShare(PendingShare(choice.state.value))
                    pathChanges.send(PathChange.Audience(momentId))
                }
                // Whoever is left is named by the line, and asked for again.
                ShareOutcome.PersonGone ->
                    when {
                        choice.state.value.pick.isMe -> forgetShare(ShareNotice.StaysWithYou)
                        else -> {
                            holdShare(PendingShare(choice.state.value))
                            countShareFailure()
                        }
                    }
            }
            if (outcome != ShareOutcome.Unchecked) {
                readAfterShare()
            }
        }

        private fun readAfterShare() {
            isReadingShare = true
            reload().invokeOnCompletion {
                isReadingShare = false
                publish()
            }
        }

        /** Show, on the question about one person: they are added to whoever sees the moment by then, and nobody else is. */
        fun onShowToo(proposal: ShowProposal) {
            val shown = (uiState.value as? KeptUiState.Content)?.takeIf { it.question == proposal } ?: return
            if (isOver || shareJob?.isActive == true || leaving?.isActive == true) return
            if (oneMore.begin(proposal, shown.detail)) showToOneMore()
        }

        fun onNotToo(proposal: ShowProposal) {
            if (shareJob?.isActive != true) oneMore.decline(proposal)
        }

        /** They are shown what is on screen, as [onShow]. Whatever is then left on the page keeps a Done that waited. */
        private fun showToOneMore() {
            isOneMoreHeld = false
            // What was said of an earlier share is not true of this one.
            lastWord = null
            runShare {
                if (!flushOrHold()) {
                    oneMore.release()
                    return@runShare
                }
                val failuresBefore = oneMore.state.value.failures
                val outcome = oneMore.send()
                isOneMoreHeld = oneMore.state.value.failures != failuresBefore || outcome is ShowOutcome.Sheet
                when (outcome) {
                    ShowOutcome.Gone -> onGone()
                    is ShowOutcome.Sheet -> effectsOut.emit(KeptEffect.ChangeSharing(outcome.detail, outcome.picked))
                    ShowOutcome.Shown, ShowOutcome.Unchecked, ShowOutcome.Nothing -> Unit
                }
                // A lost answer is settled by Check again, and so is a read that has just failed: another one, unasked for,
                // would take back the line that says it. A refusal may be of a moment that is gone.
                val isReadLater = outcome == ShowOutcome.Unchecked || outcome == ShowOutcome.Gone || audiences.isUnsure(momentId)
                if (!isReadLater) readAfterShare()
            }
        }

        /** Reads the moment and sends nothing. */
        fun onCheckAgain() {
            if (isOver || checkJob?.isActive == true) return
            loadJob?.cancel()
            val job =
                viewModelScope.launch {
                    if (!fetch(isAsked = true) && !isOver) failures = failures.copy(reads = failures.reads + 1)
                }
            loadJob = job
            checkJob = job
            job.invokeOnCompletion { publish() }
            publish()
        }

        /** The sharing sheet saved: it says who sees the moment now, whatever was owed before. */
        fun onAudienceSaved() {
            forgetShare()
            settleShare()
            // The button names nobody the sheet has just left out.
            if (audiences.of(momentId)?.isShared == false) choice.choose(MomentAudience.SECRET)
            pathChanges.send(PathChange.Audience(momentId))
            publish()
            reload()
        }

        /** The sharing sheet's save had no answer. The sheet stays, and can still save any choice, Only you included. */
        fun onAudienceUnknown() {
            forgetShare()
            pathChanges.send(PathChange.Audience(momentId))
            publish()
        }

        // MARK: - Who was there

        fun onPeople(
            id: String,
            people: List<SoulRef>,
        ) {
            if (id != momentId) return
            detail = detail?.withPeople(people)
            this.people = People.KNOWN
            oneMore.peopleSaved(people.map { it.id })
            publish()
            pathChanges.send(PathChange.People(id))
            choice.load(id)
            reload()
        }

        /** The Done of "Who was there?" added these people. */
        fun onAdded(
            id: String,
            people: List<String>,
        ) {
            if (id == momentId) viewModelScope.launch { oneMore.offer(people) }
        }

        /** Nobody knows who is noted now: the moment is read again, and no old list shows meanwhile. */
        fun onPeopleUnknown(id: String) {
            if (id != momentId) return
            pathChanges.send(PathChange.People(id))
            reloadPeople()
        }

        fun onMomentGone(id: String) {
            if (id == momentId) onGone()
        }

        override fun onCleared() {
            player.release()
            voiceForm.release()
        }
    }
