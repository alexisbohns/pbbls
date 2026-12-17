package app.pbbls.android.core.data.voice

import android.Manifest
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresPermission
import java.io.File

private const val TAG = "voice-capture"

/** Why a capture stopped without being asked to. */
enum class VoiceCaptureEnd {
    /** It reached its maximum length. */
    LIMIT,

    /** The encoder or the microphone gave up. */
    ERROR,
}

/**
 * The microphone seam: [SystemVoiceCapture] is the real one; tests use a fake, so the recorder's rules never need
 * audio hardware.
 *
 * [begin] and [end] block, so they are called off the main thread, one at a time. [release] may be called from any
 * thread at any moment, including during either.
 */
interface VoiceCapture {
    /**
     * Opens the microphone and records into [file]. Throws, with the microphone closed, when it cannot.
     *
     * [maxMs] is a hard stop the capture enforces itself, so a stalled main thread cannot let a take run long.
     * [onEnded] is called on the main thread when the capture stopped by itself, with the reason.
     * [end] is still to be called.
     */
    fun begin(
        file: File,
        maxMs: Int,
        onEnded: (VoiceCaptureEnd) -> Unit,
    )

    /** Closes the microphone and returns how long was recorded, in milliseconds. Throws when the file is unusable. */
    fun end(): Int

    /** Closes the microphone for good, before returning: nothing can open it again. */
    fun release()
}

/**
 * `MediaRecorder` writing AAC-LC in MP4, mono, 22 050 Hz, 48 kbit/s (about 360 KB a minute). Deliberately thin:
 * every rule (cap, floor, what an interruption means) lives in [VoiceRecorder].
 *
 * Every call holds one lock, which is what makes [release] a guarantee: it waits for a [begin] in flight and closes
 * what that opened, and a [begin] that comes after it opens nothing.
 */
class SystemVoiceCapture(
    private val context: Context,
) : VoiceCapture {
    private class Open(
        val recorder: MediaRecorder,
        val file: File,
        val startedAt: Long,
    )

    private val lock = Any()
    private var open: Open? = null
    private var isReleased = false

    /** The form asks for the permission; without it `MediaRecorder` throws, which reads as a failed take. */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    override fun begin(
        file: File,
        maxMs: Int,
        onEnded: (VoiceCaptureEnd) -> Unit,
    ) {
        synchronized(lock) {
            check(!isReleased) { "the capture was released" }
            check(open == null) { "already recording" }
            val recorder = MediaRecorder(context)
            try {
                // The order is MediaRecorder's: source, container, then the encoder's settings, then prepare.
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioChannels(1)
                recorder.setAudioSamplingRate(SAMPLE_RATE_HZ)
                recorder.setAudioEncodingBitRate(BIT_RATE)
                recorder.setMaxDuration(maxMs)
                recorder.setOutputFile(file)
                recorder.setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onEnded(VoiceCaptureEnd.LIMIT)
                }
                recorder.setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "the recorder failed: $what, $extra")
                    onEnded(VoiceCaptureEnd.ERROR)
                }
                recorder.prepare()
                recorder.start()
            } catch (e: Exception) {
                close(recorder)
                throw e
            }
            open = Open(recorder, file, SystemClock.elapsedRealtime())
        }
    }

    override fun end(): Int {
        val ended: Open
        val lastedMs: Long
        synchronized(lock) {
            ended = checkNotNull(open) { "nothing is recording" }
            open = null
            lastedMs = SystemClock.elapsedRealtime() - ended.startedAt
            try {
                // Throws when no sample was written. After the limit it is still what completes the file.
                ended.recorder.stop()
            } finally {
                close(ended.recorder)
            }
        }
        return durationOf(ended.file) ?: lastedMs.toInt()
    }

    override fun release() {
        synchronized(lock) {
            isReleased = true
            open?.let { close(it.recorder) }
            open = null
        }
    }

    /** `reset` is valid in every state, failed or recording, and ends a take without completing its file. */
    private fun close(recorder: MediaRecorder) {
        try {
            recorder.reset()
        } catch (e: RuntimeException) {
            Log.w(TAG, "could not reset the recorder", e)
        } finally {
            recorder.release()
        }
    }

    /** The length the file itself declares, which is what every player will show; null when it cannot be read. */
    private fun durationOf(file: File): Int? =
        try {
            MediaMetadataRetriever().use { metadata ->
                metadata.setDataSource(file.path)
                metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull()?.takeIf { it > 0 }
            }
        } catch (e: Exception) {
            // Closing the reader can throw an IOException, which says nothing about the take.
            Log.w(TAG, "could not read the take's length", e)
            null
        }

    private companion object {
        const val SAMPLE_RATE_HZ = 22_050
        const val BIT_RATE = 48_000
    }
}
