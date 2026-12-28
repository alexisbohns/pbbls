package app.pbbls.android.core.ui.stones

import androidx.annotation.MainThread
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.ImageBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.stones.LightSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.pow

/** Close enough to where it leans that nobody sees the rest. As on the web, like the three below. */
private const val SETTLED = 0.006f

/** Share of the way left after one frame of a 60 Hz screen. */
private const val EASE = 0.8f
private const val FRAME_NANOS = 1_000_000_000f / 60

/** After a stall the light does not jump: no frame counts for more than so many. */
private const val MOST_FRAMES = 6f

/** Stillness before the session is closed. */
private const val IDLE_MS = 20_000L

/** Between two tries when no light is given, or one fails: the sensor's readings go on, fifty a second. */
private const val RETRY_MS = 5_000L

/**
 * The light over one stone. It opens its session at the first lean, draws only while the light is moving, one image at a
 * time, and closes the session after a while of stillness: at rest nothing runs. A port of the web's `stone-light.ts`.
 *
 * [scope] is on the main thread, with the clock of the screen's frames. [show] puts an image on screen: each is there before
 * the next is drawn, as [LightSession] wants.
 */
@MainThread
class StoneLight(
    private val scope: CoroutineScope,
    private val open: suspend () -> LightSession?,
    private val show: (ImageBitmap) -> Unit,
) {
    /** Where the image on screen leans. Outlives a session, as the image does. */
    private var at = 0f to 0f
    private val to = MutableStateFlow(0f to 0f)

    /** Opens, draws, waits, closes. Null when the light is out. */
    private var running: Job? = null
    private var session: LightSession? = null

    /** Runs while there is no light to ask for. [close] leaves it: a stone that comes and goes must not ask each time. */
    private var waiting: Job? = null

    fun lean(to: Pair<Float, Float>) {
        this.to.value = to
        if (running != null || waiting?.isActive == true || isSettled(to)) return
        running = scope.launch { run() }
    }

    /** Gives everything back. The last image stays on screen, and the next lean starts again. */
    fun close() {
        running?.cancel()
        running = null
        session?.close()
        session = null
    }

    private fun isSettled(to: Pair<Float, Float>) = abs(to.first - at.first) < SETTLED && abs(to.second - at.second) < SETTLED

    private suspend fun run() {
        val me = coroutineContext[Job]
        val opened = open()
        // Closed meanwhile: this session is nobody's.
        if (running !== me) {
            opened?.close()
            return
        }
        session = opened
        try {
            // Whoever gave the session has logged why it ends. The picture on screen stays, and a later lean tries again.
            val isGivenUp = opened == null || runCatchingCancellable { follow(opened) }.isFailure
            if (isGivenUp) waiting = scope.launch { delay(RETRY_MS) }
        } finally {
            if (running === me) close()
        }
    }

    /** Returns after [IDLE_MS] of stillness. Throws when the session is over. */
    private suspend fun follow(session: LightSession) {
        while (true) {
            var last = 0L
            while (!isSettled(to.value)) {
                val now = withFrameNanos { it }
                // By the clock, so that a slow phone leans as fast as a quick one.
                val frames = if (last == 0L) 1f else ((now - last) / FRAME_NANOS).coerceAtMost(MOST_FRAMES)
                last = now
                val share = 1 - EASE.pow(frames)
                val (x, y) = to.value
                at = at.first + (x - at.first) * share to at.second + (y - at.second) * share
                val image = session.draw(at)
                coroutineContext.ensureActive()
                show(image)
            }
            withTimeoutOrNull(IDLE_MS) { to.first { !isSettled(it) } } ?: return
        }
    }
}
