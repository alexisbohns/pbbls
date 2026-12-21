package app.pbbls.android.core.ui.render.stone

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where a painted bitmap lands on its layout box: the bitmap's own box (itself less its margin) on the layout box,
 * whatever size it was painted at, so a stand-in keeps its proportions and its shadow.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PaintedDestinationTest {
    /** A bitmap painted for a 100 x 100 box with a margin of 10 left, 8 top, 30 right, 40 bottom: 140 x 148. */
    private val painted =
        PaintedStone(
            Bitmap.createBitmap(140, 148, Bitmap.Config.ARGB_8888).asImageBitmap(),
            StoneMargin(left = 10, top = 8, right = 30, bottom = 40),
        )

    @Test
    fun `the stone's own size draws at scale one, the margin going past the box`() {
        val at = paintedDestination(painted, 100f, 100f)

        assertEquals(IntOffset(-10, -8), at.offset)
        assertEquals(IntSize(140, 148), at.size)
    }

    @Test
    fun `a stand-in's own box lands exactly on the layout box, its margin scaled by the same factors`() {
        val at = paintedDestination(painted, 200f, 250f)

        // Scale 2 across and 2.5 down.
        assertEquals(IntOffset(-20, -20), at.offset)
        assertEquals(IntSize(280, 370), at.size)
        // The box's own top-left is at the layout box's, and its size is the layout box's.
        assertEquals(0, at.offset.x + 10 * 2)
        assertEquals(0, at.offset.y + 8 * 5 / 2)
        assertEquals(200, at.size.width - (10 + 30) * 2)
        assertEquals(250, at.size.height - (8 + 40) * 5 / 2)
    }

    @Test
    fun `a stand-in shrunk to a smaller box keeps its proportions`() {
        val at = paintedDestination(painted, 50f, 50f)

        assertEquals(IntOffset(-5, -4), at.offset)
        assertEquals(IntSize(70, 74), at.size)
    }
}
