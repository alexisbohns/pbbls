package app.pbbls.android.testing

import app.pbbls.android.core.data.voice.VoiceEngine
import app.pbbls.android.core.data.voice.VoiceEngineOpening
import kotlinx.coroutines.CompletableDeferred
import java.io.File

/** One opened voice of ten seconds, whose position only the test moves. */
class FakeVoiceEngine(
    private val onFinished: () -> Unit,
    private val onFailed: () -> Unit,
    private val file: File? = null,
) : VoiceEngine {
    override var durationMs = 10_000

    /** How often the position was read: what shows whether a ticker runs. */
    var positionReads = 0
        private set
    var position = 0
    override val positionMs: Int
        get() {
            positionReads += 1
            return position
        }

    override var isPlaying = false

    /** Whether the next [play] starts. */
    var starts = true
    var playCalls = 0
        private set
    var isReleased = false
        private set

    override fun play(): Boolean {
        check(!isReleased) { "released" }
        playCalls += 1
        isPlaying = starts
        return starts
    }

    override fun pause() {
        check(!isReleased) { "released" }
        isPlaying = false
    }

    override fun rewind() {
        check(!isReleased) { "released" }
        position = 0
    }

    /** Whether the voice's file was already gone when the engine let go of it. */
    var outlivedItsFile = false
        private set

    override fun release() {
        if (!isReleased) outlivedItsFile = file?.exists() == false
        isPlaying = false
        isReleased = true
    }

    /** The voice reaches its end. */
    fun finish() {
        isPlaying = false
        position = durationMs
        onFinished()
    }

    /** The platform gives the voice up, while playing or not. */
    fun fail() {
        isPlaying = false
        onFailed()
    }
}

/** Opens [FakeVoiceEngine]s: every file and engine in order, with a failure or a wait to arm. */
class FakeVoiceEngines : VoiceEngineOpening {
    val files = mutableListOf<File>()
    val engines = mutableListOf<FakeVoiceEngine>()

    /** Thrown by [open], as a file that does not decode. */
    var openError: Exception? = null

    /** Holds [open] until completed. */
    var gate: CompletableDeferred<Unit>? = null

    val last: FakeVoiceEngine get() = engines.last()

    override suspend fun open(
        file: File,
        onFinished: () -> Unit,
        onFailed: () -> Unit,
    ): VoiceEngine {
        files += file
        gate?.await()
        openError?.let { throw it }
        return FakeVoiceEngine(onFinished, onFailed, file).also { engines += it }
    }
}
