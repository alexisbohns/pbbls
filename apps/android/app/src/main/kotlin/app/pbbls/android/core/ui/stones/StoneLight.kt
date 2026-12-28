package app.pbbls.android.core.ui.stones

import androidx.annotation.MainThread
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.ImageBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.stones.LightSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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

/** Stillness before the last image is drawn at the picture's own quality: a slow lean must not stop for it at each step. */
private const val SETTLE_MS = 100L

/** Stillness before the session is closed. */
private const val IDLE_MS = 20_000L

/** Between two tries when no light is given, or one fails: the sensor's readings go on, fifty a second. */
private const val RETRY_MS = 5_000L

/**
 * The light over one stone. It opens its session at the first lean, draws only while the light is moving, one image at a
 * time, and closes the session after a while of stillness: at rest nothing runs. A port of the web's `stone-light.ts`.
 *
 * While it moves its images have fewer samples than the stone's picture. Once still, one last image has them all.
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

    /** The image on screen has all its samples. */
    private var isBest = true

    /** Told to [rest]: the session closes once the last image is drawn. */
    private var isLeaving = false

    /** Suspended until the screen's next frame, which may never come: an app that is left has none. */
    private var isAwaitingFrame = false

    /** Runs while there is no light to ask for. [close] leaves it: a stone that comes and goes must not ask each time. */
    private var waiting: Job? = null

    fun lean(to: Pair<Float, Float>) {
        isLeaving = false
        this.to.value = to
        // Still where it must be, but left as it was moving: it is owed its last image.
        if (running != null || waiting?.isActive == true || (isSettled(to) && isBest)) return
        running = scope.launch { run() }
    }

    /** Gives everything back. The last image stays on screen, and the next lean starts again. */
    fun close() {
        running?.cancel()
        running = null
        session?.close()
        session = null
    }

    /** As [close], but a light that was moving stops where it is and has its last image first. */
    fun rest() {
        val lit = session
        if (lit == null || isBest) return close()
        to.value = at
        isLeaving = true
        if (!isAwaitingFrame) return
        // The last image needs no frame of the screen. It starts here even in a scope that ends, and so closes what it holds.
        running?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { hold(lit) }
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
        if (opened == null) {
            running = null
            waitToAsk()
            return
        }
        session = opened
        hold(opened)
    }

    /** Draws on [lit] until it is over, and closes it, whatever ends this. */
    private suspend fun hold(lit: LightSession) {
        val me = coroutineContext[Job]
        running = me
        try {
            // Whoever gave the session has logged why it ends. The picture on screen stays, and a later lean tries again:
            // at once if the light was leaving, as its end is then no failure but that of the app's turn on screen.
            val isCutShort = runCatchingCancellable { follow(lit) }.isFailure || !isBest // The last image never came.
            if (isCutShort && !isLeaving) waitToAsk()
        } finally {
            if (running === me) close()
        }
    }

    private fun waitToAsk() {
        waiting = scope.launch { delay(RETRY_MS) }
    }

    /** Returns after [IDLE_MS] of stillness, or once at rest. Throws when the session is over. */
    private suspend fun follow(session: LightSession) {
        while (true) {
            move(session)
            withTimeoutOrNull(IDLE_MS) {
                if (!isBest) {
                    // A lean drops the last image until it is asked for. From then on it is shown, as every other.
                    withTimeoutOrNull(SETTLE_MS) { nextLean() }?.let { return@withTimeoutOrNull it }
                    draw(session, isMoving = false)
                }
                if (isLeaving) null else nextLean()
            } ?: return
        }
    }

    /** Eases to where the light must lean. */
    private suspend fun move(session: LightSession) {
        var last = 0L
        while (!isSettled(to.value)) {
            val now = nextFrame()
            if (isSettled(to.value)) return
            // By the clock, so that a slow phone leans as fast as a quick one.
            val frames = if (last == 0L) 1f else ((now - last) / FRAME_NANOS).coerceAtMost(MOST_FRAMES)
            last = now
            val share = 1 - EASE.pow(frames)
            val (x, y) = to.value
            at = at.first + (x - at.first) * share to at.second + (y - at.second) * share
            draw(session, isMoving = true)
        }
    }

    private suspend fun nextFrame(): Long {
        isAwaitingFrame = true
        try {
            return withFrameNanos { it }
        } finally {
            isAwaitingFrame = false
        }
    }

    private suspend fun draw(
        session: LightSession,
        isMoving: Boolean,
    ) {
        val image = session.draw(at, isMoving)
        coroutineContext.ensureActive()
        isBest = !isMoving
        show(image)
    }

    private suspend fun nextLean() = to.first { !isSettled(it) }
}
