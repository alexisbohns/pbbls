package app.pbbls.android.features.path.voice

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoiceMicrophone
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorder
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.data.voice.VoiceRepositing
import app.pbbls.android.core.data.voice.VoiceUploadCoordinator
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.VoiceSavePayload
import app.pbbls.android.di.ApplicationScope
import app.pbbls.android.features.path.voice.machine.VoiceMachineSource
import app.pbbls.android.features.path.voice.machine.VoiceMachineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "voice-form"

/** The two sheets a form's voice opens; one at a time. */
enum class VoiceSheet { RECORDER, LISTENING }

/** What cannot be undone asks first. */
enum class VoiceQuestion(
    val sheet: VoiceSheet,
) {
    DISCARD_TAKE(VoiceSheet.RECORDER),
    RECORD_AGAIN(VoiceSheet.LISTENING),
    REMOVE(VoiceSheet.LISTENING),
}

/** The recorder as its sheet shows it, without the seconds, which are the machine's. */
enum class VoiceRecorderStage { READY, RECORDING, REVIEW, DENIED, FAILED }

/** Why the voice holds the save back. */
enum class VoiceBlock(
    @StringRes val messageRes: Int,
) {
    UPLOADING(R.string.voice_save_error_uploading),
    FAILED(R.string.voice_save_error_failed),
}

data class VoiceFormState(
    val sheet: VoiceSheet? = null,
    val question: VoiceQuestion? = null,
    /** Kept as it was while the recorder sheet slides away. */
    val stage: VoiceRecorderStage = VoiceRecorderStage.READY,
    /** The length of the take under review; null in the other stages. */
    val takeMs: Int? = null,
)

/** Makes the controller of one form; the recordings' cleanup runs on the application's scope and outlives it. */
class VoiceFormControllerFactory
    @Inject
    constructor(
        private val machines: VoiceMachineFactory,
        private val microphone: VoiceMicrophone,
        private val repo: VoiceRepositing,
        @ApplicationScope private val cleanupScope: CoroutineScope,
    ) {
        /**
         * [scope] is the ViewModel's. [isFrozen] is true while the form saves or has saved: nothing about the voice
         * changes then. [onKept] follows a take that joined the form.
         */
        fun create(
            scope: CoroutineScope,
            userId: () -> String?,
            isFrozen: () -> Boolean,
            onKept: () -> Unit = {},
        ) = VoiceFormController(machines, microphone, repo, scope, cleanupScope, userId, isFrozen, onKept)
    }

/**
 * The voice of one form, and everything that can happen to it before the save: recording it, listening to it, taking
 * it again, removing it. Capture and Edit moment each own one, so the rules are the same in both (ports what iOS
 * keeps in `VoiceRecorderSheetModel`, `VoiceListeningSheetModel` and the two forms, #1729).
 *
 * The recorder and the player live here, not in a sheet, so a rotation changes nothing to a take. There is one
 * player: it is cleared whenever the voice it would play changes, and before any file it may be reading is deleted.
 *
 * The take belongs to the recorder until [keep] gives it to the upload, once. The form's ViewModel reads [voice],
 * [block] and [payload], surrounds its write with [beginCommit] and [completeCommit] or [abortCommit], calls [cancel]
 * when the form is given up, and [release] in `onCleared`.
 *
 * Main thread only.
 */
@Stable
class VoiceFormController internal constructor(
    machines: VoiceMachineFactory,
    private val microphone: VoiceMicrophone,
    repo: VoiceRepositing,
    scope: CoroutineScope,
    cleanupScope: CoroutineScope,
    private val userId: () -> String?,
    private val isFrozen: () -> Boolean,
    private val onKept: () -> Unit,
) {
    val recorder: VoiceRecorder = machines.recorder(scope)
    val player: VoicePlayer = machines.player(scope)
    private val uploads = VoiceUploadCoordinator(repo, scope, cleanupScope)

    /** The voice the form holds. */
    val voice: StateFlow<FormVoice?> = uploads.formVoice

    private val mutableState = MutableStateFlow(VoiceFormState())
    val state: StateFlow<VoiceFormState> = mutableState.asStateFlow()

    private val requests = UiEffects<Unit>(scope)

    /** Each one is a system permission dialog to launch; its answer goes to [onMicrophoneAnswer]. */
    val microphoneRequests: Flow<Unit> = requests.flow

    /** The take being made or reviewed. */
    val recorderMachine =
        VoiceMachineState(
            recorder = recorder,
            player = player,
            source = VoiceMachineSource(isLocked = true),
            onRecord = ::record,
            onFirstPlay = ::playTake,
            onRedo = ::redoTake,
        )

    /** The form's voice: no recorder, so it can only be heard, or asked to be taken again. */
    val listeningMachine =
        VoiceMachineState(
            recorder = null,
            player = player,
            source = VoiceMachineSource(isLocked = true),
            onFirstPlay = ::playVoice,
            onRedo = { ask(VoiceQuestion.RECORD_AGAIN) },
        )

    /** The record key was pressed before the microphone was allowed: the answer starts the take. */
    private var startsOnceAllowed = false
    private var isCommitting = false
    private var isReleased = false

    private val isLocked: Boolean get() = isCommitting || isFrozen()
    private val take get() = (recorder.state.value as? VoiceRecorderState.Finished)?.voice

    /** False on a device without a microphone: nothing there offers to record. */
    val canRecord: Boolean get() = microphone.exists

    /** A save waits for the sheet to close: what it holds is not settled. */
    val isSheetOpen: Boolean get() = state.value.sheet != null

    /** Why a save must wait, or null. */
    val block: VoiceBlock?
        get() =
            when {
                uploads.isUploading -> VoiceBlock.UPLOADING
                uploads.hasFailed -> VoiceBlock.FAILED
                else -> null
            }

    /** The voice a save sends; null for none and for an untouched saved one. */
    val payload: VoiceSavePayload? get() = uploads.payloadVoice

    /** The saved voice was removed and nothing replaced it: the save says so. */
    val removesExisting: Boolean get() = uploads.removesExisting

    init {
        scope.launch { recorder.state.collect(::onRecorderState) }
        scope.launch { voice.collect { describeVoice() } }
    }

    // ---- Seeding ----

    /** Edit moment's saved voice, once its moment has loaded. */
    fun seedExisting(note: VoiceNote?) = uploads.seedExisting(note)

    /** A draft's voice, uploaded before the process died. Its recording is gone, so it plays from Storage. */
    fun restoreUploaded(note: VoiceNote) = uploads.restoreUploaded(note.id, note.storagePath, note.durationMs)

    /**
     * The one way a sheet comes and goes. Only the open sheet's machine has live keys: a sheet takes a moment to slide
     * away, and a key pressed meanwhile must not open the microphone with nothing on screen.
     */
    private fun show(sheet: VoiceSheet?) {
        recorderMachine.source = recorderMachine.source.copy(isLocked = sheet != VoiceSheet.RECORDER)
        listeningMachine.source = listeningMachine.source.copy(isLocked = sheet != VoiceSheet.LISTENING)
        mutableState.update { if (sheet == null) it.copy(sheet = null, question = null) else VoiceFormState(sheet) }
    }

    // ---- The recorder sheet ----

    /**
     * Opens the recorder, which waits for its record key. The microphone is asked for now when it is not allowed yet.
     * The form keeps the voice it has until another take is kept.
     */
    fun openRecorder() {
        if (isLocked || !canRecord || state.value.sheet == VoiceSheet.RECORDER) return
        player.clear()
        recorderMachine.source = VoiceMachineSource()
        startsOnceAllowed = false
        show(VoiceSheet.RECORDER)
        if (!microphone.isAllowed) requests.emit(Unit)
    }

    /** The system's answer. A yes to the record key records; a yes to the opening of the sheet waits for the key. */
    fun onMicrophoneAnswer(granted: Boolean) {
        val starts = startsOnceAllowed
        startsOnceAllowed = false
        if (state.value.sheet != VoiceSheet.RECORDER) return
        if (!granted) {
            recorder.denied()
            return
        }
        recorder.allowed()
        if (starts) recorder.start()
    }

    /** Keep: the take joins the form and uploads. A second tap finds nothing to keep. */
    fun keep() {
        if (isLocked || state.value.sheet != VoiceSheet.RECORDER) return
        val take = take ?: return
        // The machine keeps showing the take, dead, while the sheet slides away.
        recorderMachine.source = VoiceMachineSource(keptDurationMs = take.durationMs)
        show(null)
        player.clear()
        recorder.handOver()
        val owner = userId()
        if (owner == null) {
            Log.e(TAG, "a take was kept without a user: dropped")
            take.file.delete()
            return
        }
        uploads.attach(take, owner)
        onKept()
    }

    /** The sheet's Cancel: a finished take asks first, anything else is thrown away at once. */
    fun cancelRecorder() {
        if (take != null) ask(VoiceQuestion.DISCARD_TAKE) else closeRecorder()
    }

    /**
     * Whether a swipe, the scrim or back may close the recorder sheet. Never while it records, where one of them is
     * an accident; a take waiting to be kept asks instead.
     */
    fun mayLeaveRecorder(): Boolean =
        when (recorder.state.value) {
            is VoiceRecorderState.Recording -> false
            is VoiceRecorderState.Finished -> {
                ask(VoiceQuestion.DISCARD_TAKE)
                false
            }
            else -> true
        }

    /** The recorder sheet goes without a take. */
    fun closeRecorder() {
        if (state.value.sheet == VoiceSheet.RECORDER) dropTake()
    }

    private fun dropTake() {
        startsOnceAllowed = false
        show(null)
        player.clear()
        recorder.discard()
    }

    private fun record() {
        if (state.value.sheet != VoiceSheet.RECORDER) return
        if (microphone.isAllowed) {
            recorder.start()
        } else {
            startsOnceAllowed = true
            requests.emit(Unit)
        }
    }

    private fun redoTake() {
        player.clear()
        recorder.discard()
    }

    private fun playTake() {
        val take = take ?: return
        player.loadAndPlay(take.file)
    }

    private fun onRecorderState(now: VoiceRecorderState) {
        // However the take ended, it is ready to be heard.
        if (now is VoiceRecorderState.Finished) player.load(now.voice.file)
        val takeMs = (now as? VoiceRecorderState.Finished)?.voice?.durationMs
        mutableState.update { if (it.sheet == VoiceSheet.RECORDER) it.copy(stage = now.stage, takeMs = takeMs) else it }
    }

    // ---- The listening sheet ----

    fun openListening() {
        if (isLocked || voice.value == null) return
        describeVoice()
        show(VoiceSheet.LISTENING)
    }

    /** However the sheet goes, nothing keeps playing. A voice that would not load is tried again next time. */
    fun closeListening() {
        if (state.value.sheet != VoiceSheet.LISTENING) return
        show(null)
        if (player.state.value == VoicePlayerState.Unavailable) player.clear() else player.stop()
    }

    fun askToRemove() = ask(VoiceQuestion.REMOVE)

    fun retryUpload() {
        if (isLocked) return
        userId()?.let(uploads::retry)
    }

    /** From the recording when this form made it, else signed and downloaded now, never before. */
    private fun playVoice() {
        val local = uploads.localPlaybackFile
        if (local != null) player.loadAndPlay(local) else player.loadAndPlay(voice.value?.note ?: return)
    }

    private fun remove() {
        show(null)
        if (isLocked) return
        player.clear()
        uploads.remove()
    }

    /** Tells the listening machine of the voice. Without one it keeps the last, for the sheet on its way down. */
    private fun describeVoice() {
        val held = voice.value ?: return
        listeningMachine.source =
            listeningMachine.source.copy(
                upload = (held as? FormVoice.Pending)?.voice?.state,
                keptDurationMs = held.durationMs,
                allowsRedo = canRecord,
            )
    }

    // ---- The questions ----

    /** Only over the sheet it is about, not over one that is leaving. */
    private fun ask(question: VoiceQuestion) = mutableState.update { if (it.sheet == question.sheet) it.copy(question = question) else it }

    fun dismissQuestion() = mutableState.update { it.copy(question = null) }

    fun confirmQuestion() {
        val question = state.value.question ?: return
        dismissQuestion()
        when (question) {
            VoiceQuestion.DISCARD_TAKE -> closeRecorder()
            VoiceQuestion.RECORD_AGAIN -> openRecorder()
            VoiceQuestion.REMOVE -> remove()
        }
    }

    // ---- The app coming and going ----

    /** Back in front, maybe from the system's settings: a microphone allowed meanwhile gives the record key back. */
    fun onResumed() {
        if (microphone.isAllowed) recorder.allowed()
    }

    /** The app left the screen, which a rotation does not do: a take ends and is kept, a voice pauses. */
    fun onStopped() {
        recorder.interrupt()
        player.pause()
    }

    // ---- The save ----

    /** Right before the form's write: until it settles the voice cannot change, so the save sends what it read. */
    fun beginCommit() {
        isCommitting = true
        uploads.beginCommit()
    }

    /** The write succeeded. The same coroutine as the write, in a block that outlives the screen. */
    suspend fun completeCommit() {
        player.clear()
        uploads.completeCommit()
        isCommitting = false
    }

    /**
     * The write failed: the form is open again with its voice, for another try. When its screen is gone there is none,
     * so a voice the server refused is deleted. Without an answer the moment may exist and hold the file, so that one
     * is left to the server's nightly sweep.
     */
    fun abortCommit(error: DataError) {
        uploads.abortCommit()
        isCommitting = false
        if (isReleased && error.isRefusal) uploads.cancelAndCleanup()
    }

    /**
     * The form is given up: a take made in it is deleted everywhere, a saved voice stays. After a save that got no
     * answer the take may be a saved voice unknown to this form; the bucket then refuses the delete (migration
     * 20261208022744), which is what makes cancelling safe.
     */
    fun cancel() {
        dropTake()
        uploads.cancelAndCleanup()
    }

    /**
     * The screen is gone for good. The microphone closes before this returns and no recording stays on the phone. An
     * uploaded voice stays in Storage, since a draft may hold it; one that never landed is in no draft and goes.
     */
    fun release() {
        isReleased = true
        // First, because the recorder deletes the take it may be playing.
        player.release()
        recorder.release()
        if (block != null) uploads.cancelAndCleanup() else uploads.discardLocalFiles()
    }
}

private val VoiceRecorderState.stage: VoiceRecorderStage
    get() =
        when (this) {
            VoiceRecorderState.Idle -> VoiceRecorderStage.READY
            is VoiceRecorderState.Recording -> VoiceRecorderStage.RECORDING
            is VoiceRecorderState.Finished -> VoiceRecorderStage.REVIEW
            VoiceRecorderState.Denied -> VoiceRecorderStage.DENIED
            VoiceRecorderState.Failed -> VoiceRecorderStage.FAILED
        }

/** The server read the save and said no, so nothing of it exists there. */
private val DataError.isRefusal: Boolean
    get() =
        when (this) {
            is DataError.Conflict, DataError.NotFound, DataError.Quota, DataError.Unauthorized -> true
            DataError.Network, is DataError.Unknown -> false
        }

/** The voice as Storage knows it. */
private val FormVoice.note: VoiceNote
    get() =
        when (this) {
            is FormVoice.Existing -> voice
            is FormVoice.Pending -> VoiceNote(voice.id, voice.storagePath, voice.durationMs)
        }
