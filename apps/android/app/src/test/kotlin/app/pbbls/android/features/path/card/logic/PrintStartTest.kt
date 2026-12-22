package app.pbbls.android.features.path.card.logic

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a print starts (iOS `PrintStartTests`): pure over the object's and the view's rects (a 390 × 800 view). */
class PrintStartTest {
    private val view = Rect(0f, 0f, 390f, 800f)

    private fun place(
        top: Float,
        height: Float,
    ) = Rect(16f, top, 374f, top + height)

    private fun decide(
        place: Rect?,
        viewport: Rect? = view,
        reduceMotion: Boolean = false,
    ) = PrintStart.decide(place, viewport, reduceMotion)

    @Test
    fun `a place below the fold is scrolled into view, whole, and printed into`() {
        assertEquals(PrintStart.SCROLL_THEN_PRINT, decide(place(1_500f, 400f)))
    }

    @Test
    fun `a place cut by the screen's foot is scrolled up until it shows whole`() {
        assertEquals(PrintStart.SCROLL_THEN_PRINT, decide(place(600f, 400f)))
    }

    @Test
    fun `a place already on screen is printed into where it stands`() {
        assertEquals(PrintStart.PRINT, decide(place(100f, 400f)))
    }

    @Test
    fun `a place taller than the view crossfades`() {
        assertEquals(PrintStart.CROSSFADE, decide(place(1_500f, 1_000f)))
    }

    @Test
    fun `Reduce Motion, or a place not yet measured, crossfades`() {
        assertEquals(PrintStart.CROSSFADE, decide(place(100f, 400f), reduceMotion = true))
        assertEquals(PrintStart.CROSSFADE, decide(place = null))
        assertEquals(PrintStart.CROSSFADE, decide(place(100f, 400f), viewport = null))
    }

    @Test
    fun `one point of rounding is allowed at each edge, and no more`() {
        assertEquals(PrintStart.PRINT, decide(place(-1f, 400f)))
        assertEquals(PrintStart.SCROLL_THEN_PRINT, decide(place(-1.5f, 400f)))
        assertEquals(PrintStart.PRINT, decide(place(401f, 400f)))
        assertEquals(PrintStart.SCROLL_THEN_PRINT, decide(place(401.5f, 400f)))
        // As tall as the view and a point more still prints; past that it cannot be shown whole.
        assertEquals(PrintStart.PRINT, decide(place(-.5f, 801f)))
        assertEquals(PrintStart.CROSSFADE, decide(place(0f, 801.5f)))
    }

    @Test
    fun `a restore finds a print under way and cuts it short`() {
        assertTrue(PrintStart.cutsShort("moment", "moment", hasPebble = true))
        assertFalse(PrintStart.cutsShort(null, "moment", hasPebble = true))
        assertFalse(PrintStart.cutsShort("another", "moment", hasPebble = true))
        assertFalse(PrintStart.cutsShort("moment", "moment", hasPebble = false))
    }
}
