package app.pbbls.android.features.path.card

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.toSize
import app.pbbls.android.features.path.card.logic.MarkPrintMotion
import app.pbbls.android.features.path.card.logic.PrintStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * One print under way (iOS `MarkPrint`'s clock and start): the timeline, whether it
 * crossfades instead, and the live coordinates of the bare object and the page's viewport.
 * The coordinates are the nodes' own, read when asked, so a scroll or a relayout can never
 * leave a stale rectangle.
 *
 * @param frozenAt a print pinned part way, for previews: [play] leaves it there.
 */
@Stable
internal class MarkPrintState(
    frozenAt: Float? = null,
) {
    private val frozen = frozenAt != null
    private val timeline = Animatable(frozenAt ?: 0f)

    /** Where the timeline stands, 0 to 1. A snapshot state read: read it in layout or draw where possible. */
    val progress: Float
        get() = timeline.value

    /** A crossfade instead of the print: nothing lands and nothing presses. */
    var crossfade by mutableStateOf(false)
        private set

    /** Changes once, at the end, so a reader is not recomposed by every frame. */
    val done: Boolean by derivedStateOf { timeline.value >= 1f }

    /** Scrolls the page until the object shows; the object's own node, as the page is not the print's to scroll. */
    internal val objectRequester = BringIntoViewRequester()
    internal var place: LayoutCoordinates? = null
    internal var viewport: LayoutCoordinates? = null

    /**
     * Plays the print once; after the end it does nothing. Under [reduceMotion] it cuts to the end. Otherwise it starts
     * from the first frame laid out, so the object has bounds; an object not whole on screen
     * is brought into view first, and one that cannot be shown whole crossfades.
     */
    suspend fun play(reduceMotion: Boolean) {
        if (frozen || done) return
        if (reduceMotion) {
            crossfade = true
            timeline.snapTo(1f)
            return
        }
        withFrameNanos { }
        val start = PrintStart.decide(placeRect(), viewportRect(), reduceMotion = false)
        if (start == PrintStart.SCROLL_THEN_PRINT) bringObjectIntoView()
        crossfade = start == PrintStart.CROSSFADE
        val ms = if (crossfade) MarkPrintMotion.CROSSFADE_MS else MarkPrintMotion.DURATION_MS
        timeline.animateTo(1f, tween(ms, easing = LinearEasing))
    }

    /** The object in the viewport's space, unclipped. */
    private fun placeRect(): Rect? {
        val view = viewport?.takeIf { it.isAttached } ?: return null
        val node = place?.takeIf { it.isAttached } ?: return null
        return view.localBoundingBoxOf(node, clipBounds = false)
    }

    private fun viewportRect(): Rect? = viewport?.takeIf { it.isAttached }?.let { Rect(Offset.Zero, it.size.toSize()) }

    /**
     * Scrolls until the object shows. The page's scroll knows only its own viewport, which
     * may run under a system bar past ours: what still shows past our foot after the first
     * scroll is asked for again, as room below the object.
     */
    private suspend fun bringObjectIntoView() {
        bringIntoView(below = 0f)
        withFrameNanos { }
        val place = placeRect() ?: return
        val view = viewportRect() ?: return
        val covered = place.bottom - view.bottom
        if (covered > 0f) bringIntoView(below = covered)
    }

    private suspend fun bringIntoView(below: Float) {
        val size = place?.takeIf { it.isAttached }?.size?.toSize() ?: return
        try {
            objectRequester.bringIntoView(Rect(0f, 0f, size.width, size.height + below))
        } catch (e: CancellationException) {
            // Only our own cancellation may end the print here: a scroll that interrupts the
            // bring-into-view must not leave the page stuck mid-print.
            currentCoroutineContext().ensureActive()
        }
    }
}

/** Records the bare object's bounds for [state] and carries its [BringIntoViewRequester]. */
internal fun Modifier.markPrintObject(state: MarkPrintState): Modifier =
    bringIntoViewRequester(state.objectRequester).onPlaced { state.place = it }

/**
 * Records the page's viewport for [state]: what the reader sees of the page, so outside its
 * scroll and clear of the system bars.
 */
internal fun Modifier.markPrintViewport(state: MarkPrintState): Modifier = onPlaced { state.viewport = it }
