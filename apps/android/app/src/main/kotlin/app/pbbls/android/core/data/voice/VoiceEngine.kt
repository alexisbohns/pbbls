package app.pbbls.android.core.data.voice

import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.IOException
import kotlin.coroutines.resumeWithException

private const val TAG = "voice-engine"

/** One opened voice, ready to play. Main thread only; nothing but [release] may follow a [release]. */
interface VoiceEngine {
    val durationMs: Int
    val positionMs: Int
    val isPlaying: Boolean

    /** Plays from where it is, from the start once it has ended. False when it will not start. */
    fun play(): Boolean

    fun pause()

    fun rewind()

    fun release()
}

/** Opens a local file as a [VoiceEngine]; the seam that lets the player's rules run without audio. */
interface VoiceEngineOpening {
    /**
     * Throws when the file does not play; cancelling it leaves nothing open. [onFinished] is called each time the
     * voice reaches its end, [onFailed] when the engine breaks after it was opened; it is then only good to release.
     */
    suspend fun open(
        file: File,
        onFinished: () -> Unit,
        onFailed: () -> Unit,
    ): VoiceEngine
}

/**
 * `MediaPlayer` over a local file. Deliberately thin: every rule lives in [VoicePlayer].
 *
 * It only exists once prepared, so no call here can meet an unprepared player. A call that meets a failed one, whose
 * error is still on its way, never throws: `MediaPlayer` reports that error again, or its exception is logged.
 */
class SystemVoiceEngine private constructor(
    private val player: MediaPlayer,
) : VoiceEngine {
    /** Read once: it is valid from `prepared` on, and not after an error. */
    override val durationMs: Int = player.duration

    override val positionMs: Int get() = attempt("position") { player.currentPosition } ?: 0

    override val isPlaying: Boolean get() = attempt("isPlaying") { player.isPlaying } ?: false

    override fun play(): Boolean = attempt("start") { player.start() } != null

    /** `pause` is an error on a player that has not started yet. */
    override fun pause() {
        if (isPlaying) attempt("pause") { player.pause() }
    }

    override fun rewind() {
        attempt("seek") { player.seekTo(0) }
    }

    override fun release() = player.release()

    private fun <T : Any> attempt(
        name: String,
        call: () -> T,
    ): T? =
        try {
            call()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "$name refused", e)
            null
        }

    companion object Opening : VoiceEngineOpening {
        override suspend fun open(
            file: File,
            onFinished: () -> Unit,
            onFailed: () -> Unit,
        ): VoiceEngine =
            suspendCancellableCoroutine { opening ->
                val player = MediaPlayer()
                opening.invokeOnCancellation { player.release() }
                try {
                    player.setAudioAttributes(VoiceAudioAttributes)
                    player.setOnPreparedListener { opening.opened(player) }
                    player.setOnCompletionListener { onFinished() }
                    player.setOnErrorListener { _, what, extra ->
                        Log.e(TAG, "the player failed: $what, $extra")
                        if (opening.isActive) opening.failed(player, IOException("the voice does not play: $what")) else onFailed()
                        // Handled: otherwise the failure is also reported as the end of the voice.
                        true
                    }
                    player.setDataSource(file.path)
                    player.prepareAsync()
                } catch (e: Exception) {
                    opening.failed(player, e)
                }
            }

        /** A load cancelled between this and its coroutine resuming still releases the player. */
        private fun CancellableContinuation<VoiceEngine>.opened(player: MediaPlayer) {
            resume(SystemVoiceEngine(player)) { _, engine, _ -> engine.release() }
        }

        private fun CancellableContinuation<VoiceEngine>.failed(
            player: MediaPlayer,
            cause: Exception,
        ) {
            player.release()
            resumeWithException(cause)
        }
    }
}
