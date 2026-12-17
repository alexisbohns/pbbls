package app.pbbls.android.testing

import app.pbbls.android.core.data.voice.VoiceCapture
import app.pbbls.android.core.data.voice.VoiceCaptureEnd
import java.io.File

/** A microphone in memory: it writes a stub file, reports the length it is told to, and counts every open and close. */
class FakeVoiceCapture(
    private val log: MutableList<String> = mutableListOf(),
) : VoiceCapture {
    /** What [end] returns. */
    var recordedMs = 5_000

    /** Thrown by [begin] after it made the file, as an encoder that does not start. */
    var beginError: Exception? = null

    /** Thrown by [end], as an encoder that produced nothing readable. */
    var endError: Exception? = null

    /** Run inside [begin] and [end], for what reaches the recorder while a blocking call is running. */
    var duringBegin: (() -> Unit)? = null
    var duringEnd: (() -> Unit)? = null

    val files = mutableListOf<File>()
    var lastMaxMs: Int? = null
        private set
    var endCalls = 0
        private set
    var isOpen = false
        private set
    var isReleased = false
        private set
    private var onEnded: ((VoiceCaptureEnd) -> Unit)? = null

    val beginCalls: Int get() = files.size

    override fun begin(
        file: File,
        maxMs: Int,
        onEnded: (VoiceCaptureEnd) -> Unit,
    ) {
        check(!isOpen) { "the microphone is already open" }
        log += "capture.begin"
        files += file
        lastMaxMs = maxMs
        this.onEnded = onEnded
        duringBegin?.invoke()
        check(!isReleased) { "released" }
        file.parentFile?.mkdirs()
        file.writeText("stub")
        beginError?.let { throw it }
        isOpen = true
    }

    override fun end(): Int {
        check(isOpen) { "nothing is recording" }
        log += "capture.end"
        endCalls += 1
        isOpen = false
        duringEnd?.invoke()
        endError?.let { throw it }
        return recordedMs
    }

    override fun release() {
        log += "capture.release"
        isOpen = false
        isReleased = true
    }

    /** The platform ended the take by itself: its own limit, or an encoder error. */
    fun endByItself(why: VoiceCaptureEnd) {
        onEnded?.invoke(why)
    }

    /** The same report kept for later, as one that reaches the app after this take was stopped. */
    fun endOfThisTake(): (VoiceCaptureEnd) -> Unit = checkNotNull(onEnded)
}
