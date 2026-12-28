package app.pbbls.android.core.data.stones

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.os.WorkDuration
import android.util.Log
import android.view.Display
import app.pbbls.android.core.common.runCatchingCancellable

private const val TAG = "stones"

/** One draw of a light, nanoseconds of the system's monotonic clock. */
internal class LightWork(
    val start: Long,
    val total: Long,
    /** Until everything was handed to the GPU. */
    val thread: Long,
    /** From there to its end. The GPU may have begun a little before: nothing asks it. */
    val gpu: Long,
)

/** The phone's side of a [StoneHint], which it may refuse at any time. */
internal interface HintSession : AutoCloseable {
    fun report(work: LightWork)
}

/**
 * Tells the phone how long each image of a moving light took, and so how fast it wants its processors to be: left to
 * itself it slows them until an image just fits in a few frames of the screen. Only a wish: whatever the phone does with
 * it, or fails to, the light is drawn all the same. For the stones' thread alone.
 */
internal class StoneHint(
    private var phone: HintSession?,
) : AutoCloseable {
    fun drawn(
        start: Long,
        submitted: Long,
        end: Long,
    ) {
        val phone = phone ?: return
        if (start <= 0 || end <= start) return
        runCatchingCancellable { phone.report(LightWork(start, end - start, submitted - start, end - submitted)) }
            .onFailure {
                Log.w(TAG, "the phone takes no more performance hints", it)
                close()
            }
    }

    override fun close() {
        val phone = phone ?: return
        this.phone = null
        runCatchingCancellable { phone.close() }.onFailure { Log.w(TAG, "a performance hint did not close", it) }
    }

    companion object {
        /** For the calling thread, an image a frame of the screen. Null where the phone has no hints, or gives none. */
        fun open(context: Context): StoneHint? =
            runCatchingCancellable {
                val screen = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                val frame = (1_000_000_000 / screen.refreshRate).toLong()
                context
                    .getSystemService(PerformanceHintManager::class.java)
                    ?.createHintSession(intArrayOf(Process.myTid()), frame)
                    ?.let { StoneHint(PhoneHints(it)) }
                    .also { Log.i(TAG, if (it == null) "this phone gives no performance hint" else "a performance hint for $frame ns") }
            }.onFailure { Log.w(TAG, "no performance hint", it) }
                .getOrNull()
    }
}

private class PhoneHints(
    private val session: PerformanceHintManager.Session,
) : HintSession {
    override fun report(work: LightWork) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return session.reportActualWorkDuration(work.total)
        session.reportActualWorkDuration(
            WorkDuration().apply {
                setWorkPeriodStartTimestampNanos(work.start)
                setActualTotalDurationNanos(work.total)
                setActualCpuDurationNanos(work.thread)
                setActualGpuDurationNanos(work.gpu)
            },
        )
    }

    override fun close() = session.close()
}
