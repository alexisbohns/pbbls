package app.pbbls.android.features.path.spine.daytag

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tape's ends and the photo corners (iOS `DayTagShapes`), point for point. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayTagShapesTest {
    private val size = Size(100f, 20f)
    private val marks = DayTagMarks(42uL)

    private fun path(
        shape: Shape,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ): Path = (shape.createOutline(size, direction, Density(1f)) as Outline.Generic).path

    /** Every corner of a straight-edged path, walked along its length. */
    private fun passesThrough(
        path: Path,
        x: Float,
        y: Float,
    ): Boolean {
        val measure = PathMeasure().apply { setPath(path, forceClosed = false) }
        var distance = 0f
        while (distance <= measure.length) {
            if ((measure.getPosition(distance) - Offset(x, y)).getDistance() < 0.3f) return true
            distance += 0.1f
        }
        return false
    }

    private fun assertPoints(
        path: Path,
        vararg points: Pair<Float, Float>,
    ) = points.forEach { (x, y) -> assertTrue("($x, $y)", passesThrough(path, x, y)) }

    @Test
    fun `every shape stays within its box`() {
        val shapes =
            listOf(
                CutTapeShape(marks.cuts(3f)),
                TornTapeShape(marks.tear(6, 4f, 1uL), marks.tear(6, 4f, 2uL)),
            ) + Corner.entries.flatMap { listOf(PhotoCornerShape(it), PhotoCornerShape(it, mouthOnly = true)) }
        for (shape in shapes) {
            val bounds = path(shape).getBounds()
            assertTrue("$shape $bounds", bounds.left >= -0.01f && bounds.top >= -0.01f)
            assertTrue("$shape $bounds", bounds.right <= 100.01f && bounds.bottom <= 20.01f)
        }
    }

    @Test
    fun `straight tape fills its box`() {
        assertEquals(Rect(0f, 0f, 100f, 20f), path(CutTapeShape(TapeCuts(0f, 0f, 0f, 0f))).getBounds())
    }

    @Test
    fun `cut tape leans by its cuts`() {
        val path = path(CutTapeShape(TapeCuts(leadingTop = 2f, leadingBottom = 0f, trailingTop = 0f, trailingBottom = 3f)))
        assertPoints(path, 2f to 0f, 100f to 0f, 97f to 20f, 0f to 20f)
    }

    @Test
    fun `torn tape zigzags through each end's insets, top to bottom`() {
        val path = path(TornTapeShape(leading = listOf(1f, 3f, 2f), trailing = listOf(4f, 0f, 5f)))
        assertPoints(path, 1f to 0f, 96f to 0f, 100f to 10f, 95f to 20f, 2f to 20f, 3f to 10f)
    }

    @Test
    fun `a torn end with no profile is straight`() {
        assertEquals(Rect(0f, 0f, 100f, 20f), path(TornTapeShape(emptyList(), emptyList())).getBounds())
    }

    @Test
    fun `a corner's right angle sits on its corner`() {
        // Each triangle: the right angle, the two ends of its fold, and the box's corner across the fold, left bare.
        val corners =
            mapOf(
                Corner.TOP_START to listOf(0f to 0f, 100f to 0f, 0f to 20f, 100f to 20f),
                Corner.TOP_END to listOf(100f to 0f, 100f to 20f, 0f to 0f, 0f to 20f),
                Corner.BOTTOM_END to listOf(100f to 20f, 0f to 20f, 100f to 0f, 0f to 0f),
                Corner.BOTTOM_START to listOf(0f to 20f, 0f to 0f, 100f to 20f, 100f to 0f),
            )
        for ((corner, points) in corners) {
            val path = path(PhotoCornerShape(corner))
            assertPoints(path, *points.take(3).toTypedArray())
            val (x, y) = points.last()
            assertTrue("$corner leaves ($x, $y) bare", !passesThrough(path, x, y))
        }
    }

    @Test
    fun `the mouth alone is the long side`() {
        val mouth = path(PhotoCornerShape(Corner.TOP_START, mouthOnly = true))
        assertPoints(mouth, 100f to 0f, 50f to 10f, 0f to 20f)
        assertTrue(!passesThrough(mouth, 0f, 0f))
        assertEquals(101.98f, PathMeasure().apply { setPath(mouth, forceClosed = false) }.length, 0.01f)
    }

    @Test
    fun `the shapes are drawn left to right whatever the layout, as the tag is pinned`() {
        assertEquals(
            path(PhotoCornerShape(Corner.TOP_START)).getBounds(),
            path(PhotoCornerShape(Corner.TOP_START), LayoutDirection.Rtl).getBounds(),
        )
        assertTrue(passesThrough(path(PhotoCornerShape(Corner.TOP_START), LayoutDirection.Rtl), 0f, 0f))
    }
}
