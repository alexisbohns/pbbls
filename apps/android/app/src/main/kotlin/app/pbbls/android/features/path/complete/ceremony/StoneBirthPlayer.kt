package app.pbbls.android.features.path.complete.ceremony

import androidx.annotation.MainThread
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneBirthFilm
import app.pbbls.android.core.data.stones.BirthSession
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/**
 * Plays the birth of the ceremony's stone (#1692), as iOS's. The ceremony's clock leads: a slow phone drops images, never
 * time. A birth ends as the stone's kept picture, which takes over there.
 *
 * [scope] is on the main thread, with the clock of the screen's frames.
 */
@Stable
@MainThread
class StoneBirthPlayer(
    private val scope: CoroutineScope,
) {
    /** Read when the stone is drawn: a new one composes nothing. */
    var image: ImageBitmap? by mutableStateOf(null)
        private set

    /** The image's strength: under 1 only while a lost birth fades to the picture. */
    var opacity by mutableFloatStateOf(1f)
        private set

    /** The birth stands for the stone. False before it is ready, and from its end on. */
    var isShowing by mutableStateOf(false)
        private set

    /** It stopped before its end, by itself or by its owner: the ceremony goes on without it. */
    var isLost by mutableStateOf(false)
        private set

    /** Known once [ready] has said yes. */
    var film: StoneBirthFilm? = null
        private set

    private var session: BirthSession? = null
    private var opening: Deferred<Boolean>? = null
    private var drawing: Job? = null
    private var wanted: Double? = null

    /** No birth starts any more. */
    private var isOver = false

    /**
     * True when the first image is there. False when there is no birth to have, or when [giveUp] came first. A caller who
     * is cancelled may ask again.
     */
    suspend fun ready(
        job: StonePictureJob,
        pictures: StonePicturing,
    ): Boolean {
        if (isOver) return false
        if (session != null) return true
        val opening = scope.async { open(job, pictures) }
        this.opening = opening
        return try {
            opening.await()
        } catch (e: CancellationException) {
            opening.cancel()
            // Whose end was it: the caller's, or that of the opening alone?
            coroutineContext.ensureActive()
            false
        }
    }

    private suspend fun open(
        job: StonePictureJob,
        pictures: StonePicturing,
    ): Boolean {
        val opened = pictures.openBirth(job) ?: return false
        try {
            // What failed has been logged by whoever gave the session.
            val first = runCatchingCancellable { opened.draw(0.0) }.getOrNull()
            if (first == null || isOver) return false
            session = opened
            film = opened.film
            image = first
            isShowing = true
            return true
        } finally {
            if (session !== opened) opened.close()
        }
    }

    /** Too late for a birth. One that is ready stays. */
    fun giveUp() {
        if (session != null) return
        isOver = true
        opening?.cancel()
    }

    /** Asks for the image at [seconds]. One is drawn at a time: those the phone has no time for are skipped. */
    fun show(seconds: Double) {
        val film = film
        if (session == null || film == null) return
        if (seconds >= film.clock.ends) return finish()
        wanted = seconds
        if (drawing?.isActive != true) drawing = scope.launch { draw() }
    }

    private suspend fun draw() {
        while (true) {
            val session = session ?: return
            val seconds = wanted ?: return
            wanted = null
            val next = runCatchingCancellable { session.draw(seconds) }.getOrNull()
            if (this.session !== session) return
            if (next == null) return lose()
            // Its next instant comes with the next frame of the screen, unless one passed while this was drawn: then the next
            // begins at once. To wait there would leave the GPU idle, which slows it down, and halve the pace for good.
            image = next
        }
    }

    /** The stone is born: its picture takes the birth's place. */
    fun finish() {
        if (session == null) return
        stop()
        image = null
    }

    /** The birth cannot go on, or is skipped: it fades to the picture. */
    fun lose() {
        if (session == null) return
        isLost = true
        scope.launch {
            animate(1f, 0f, animationSpec = tween(FADE_MS, easing = LinearOutSlowInEasing)) { value, _ -> opacity = value }
            image = null
        }
        // Last: it may cancel whoever called.
        stop()
    }

    /** The step is left. */
    fun close() {
        isOver = true
        opening?.cancel()
        finish()
    }

    /** The engine goes back to the stones that wait. */
    private fun stop() {
        isOver = true
        isShowing = false
        wanted = null
        session?.close()
        session = null
        drawing?.cancel()
        drawing = null
    }

    private companion object {
        const val FADE_MS = 150
    }
}
