package app.pbbls.android.core.data.voice

import android.util.Log
import app.pbbls.android.core.model.RecordedVoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "voice-recorder"

/** How long a voice may be. `save_moment` checks the same bounds. */
object VoiceLimits {
    /** Under this a take is an accident and is thrown away. */
    const val MIN_MS = 1_000

    /** At this a take stops by itself. */
    const val MAX_MS = 60_000
}

sealed interface VoiceRecorderState {
    data object Idle : VoiceRecorderState

    data class Recording(
        /** Whole seconds, 0 to 60. */
        val elapsedSeconds: Int,
    ) : VoiceRecorderState

    /** A take waiting to be kept ([VoiceRecorder.handOver]) or thrown away. */
    data class Finished(
        val voice: RecordedVoice,
    ) : VoiceRecorderState

    /** The user refused the microphone. */
    data object Denied : VoiceRecorderState

    /** The microphone did not open, or the take came out broken. Starting again is the way out. */
    data object Failed : VoiceRecorderState
}

/**
 * Records one voice at a time (ports iOS `VoiceRecorder`, #1729): a minute that stops by itself and keeps the take,
 * a second under which it is thrown away, and a stop-and-keep on interruption.
 *
 * One coroutine makes one take, from the microphone opening to the file being complete, and a new take waits for the
 * previous one to close. So the blocking `MediaRecorder` calls run on [io], in order, and only the take the user is
 * making ([current]) ever changes the state. Taps while the microphone opens or closes are dropped; [discard],
 * [interrupt] and [release] are not taps and always count.
 *
 * The permission is the host's: it calls [start] once granted, else [denied].
 *
 * Main thread only, [scope] included. The owner calls [release] when it goes, whatever the state.
 */
class VoiceRecorder(
    private val capture: VoiceCapture,
    private val focus: VoiceAudioFocus,
    private val files: VoiceFileStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private class Take {
        /** Completed by whatever ends the take first; the others find it done. */
        val ending = CompletableDeferred<Unit>()
        var file: File? = null
    }

    private val mutableState = MutableStateFlow<VoiceRecorderState>(VoiceRecorderState.Idle)

    val state: StateFlow<VoiceRecorderState> = mutableState.asStateFlow()

    /** The take being opened, recorded or completed; null at rest, and as soon as it is thrown away. */
    private var current: Take? = null

    /** The last take's coroutine, which may still be closing the microphone after a [discard]. */
    private var job: Job? = null
    private var isReleased = false

    /** Records, after deleting the previous take if nobody kept it. A no-op while a take is being made. */
    fun start() {
        if (isReleased || current != null) return
        deleteFinished()
        mutableState.value = VoiceRecorderState.Idle
        val take = Take()
        current = take
        val previous = job
        job =
            scope.launch {
                previous?.join()
                make(take)
            }
    }

    /** The host asked for the microphone and the user refused. */
    fun denied() {
        if (isReleased || current != null) return
        deleteFinished()
        mutableState.value = VoiceRecorderState.Denied
    }

    /** The microphone was allowed after all, from the system settings. */
    fun allowed() {
        if (mutableState.value == VoiceRecorderState.Denied) mutableState.value = VoiceRecorderState.Idle
    }

    /** Ends the take and keeps it, unless it is under a second. */
    fun stop() {
        if (mutableState.value is VoiceRecorderState.Recording) current?.ending?.complete(Unit)
    }

    /** A call, or the app leaving the screen: the take stops and what was said is kept, as with [stop]. */
    fun interrupt() {
        current?.let(::interrupt)
    }

    /** Throws away whatever there is, a running take or a finished one. */
    fun discard() {
        dropCurrent()
        deleteFinished()
        mutableState.value = VoiceRecorderState.Idle
    }

    /** Gives the finished take away, once: its file is the caller's from here on. */
    fun handOver(): RecordedVoice? {
        val voice = (mutableState.value as? VoiceRecorderState.Finished)?.voice ?: return null
        mutableState.value = VoiceRecorderState.Idle
        return voice
    }

    /**
     * The owner is going: the microphone is closed and focus given back before this returns, and a take not handed
     * over is deleted. It may wait for a microphone that is just opening. Nothing can start afterwards.
     */
    fun release() {
        isReleased = true
        val file = current?.file
        dropCurrent()
        job?.cancel()
        capture.release()
        focus.abandon()
        file?.let(files::delete)
        deleteFinished()
        mutableState.value = VoiceRecorderState.Idle
    }

    // ---- Private ----

    private fun interrupt(take: Take) {
        if (take !== current) return
        if (mutableState.value is VoiceRecorderState.Recording) {
            take.ending.complete(Unit)
        } else {
            // Still opening: nothing was said, so there is nothing to keep.
            dropCurrent()
        }
    }

    private fun dropCurrent() {
        current?.ending?.complete(Unit)
        current = null
    }

    private fun deleteFinished() {
        (mutableState.value as? VoiceRecorderState.Finished)?.let { files.delete(it.voice.file) }
    }

    private suspend fun make(take: Take) {
        val file = files.newTake()
        take.file = file
        var result: VoiceRecorderState = VoiceRecorderState.Idle
        try {
            result = record(take, file)
        } finally {
            if (result !is VoiceRecorderState.Finished || take !== current) files.delete(file)
        }
        if (take === current) {
            current = null
            mutableState.value = result
        }
    }

    /** Opens the microphone, waits for the end and closes it. Focus covers exactly that. */
    private suspend fun record(
        take: Take,
        file: File,
    ): VoiceRecorderState {
        if (take !== current) return VoiceRecorderState.Idle
        if (!focus.request(VoiceAudioFocus.Use.RECORDING) { interrupt(take) }) {
            Log.w(TAG, "audio focus refused")
            return VoiceRecorderState.Failed
        }
        try {
            withContext(io) { capture.begin(file, VoiceLimits.MAX_MS) { take.ending.complete(Unit) } }
            val started = timeSource.markNow()
            if (take === current) mutableState.value = VoiceRecorderState.Recording(0)
            countUntilEnded(take, started)
            return complete(file, started)
        } catch (e: CancellationException) {
            // The scope is gone, and the owner may not have called release.
            capture.release()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "could not start recording", e)
            return VoiceRecorderState.Failed
        } finally {
            focus.abandon()
        }
    }

    /** Publishes each whole second, measured from the start so a late tick does not add up, until the cap. */
    private suspend fun countUntilEnded(
        take: Take,
        started: TimeMark,
    ) {
        for (second in 1..VoiceLimits.MAX_MS / 1_000) {
            val ended = withTimeoutOrNull(second.seconds - started.elapsedNow()) { take.ending.await() }
            if (ended != null) return
            if (take === current) mutableState.value = VoiceRecorderState.Recording(second)
        }
    }

    private suspend fun complete(
        file: File,
        started: TimeMark,
    ): VoiceRecorderState {
        val lasted = started.elapsedNow()
        val recordedMs =
            try {
                withContext(io) { capture.end() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The encoder cannot close a take with no sound in it yet, which is only a tap too short.
                if (lasted < VoiceLimits.MIN_MS.milliseconds) return VoiceRecorderState.Idle
                Log.e(TAG, "the take is broken", e)
                return VoiceRecorderState.Failed
            }
        if (recordedMs < VoiceLimits.MIN_MS) return VoiceRecorderState.Idle
        return VoiceRecorderState.Finished(RecordedVoice(file, recordedMs.coerceAtMost(VoiceLimits.MAX_MS)))
    }
}
