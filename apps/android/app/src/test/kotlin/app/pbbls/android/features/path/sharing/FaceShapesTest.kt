package app.pbbls.android.features.path.sharing

import android.app.Application
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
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

/** The four outlines of `apps/web/components/sharing/face-shapes.ts`, as the row clips with them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FaceShapesTest {
    private val shapes = listOf(FaceShapes.Me, FaceShapes.Person, FaceShapes.Connections, FaceShapes.Public)

    private fun path(
        shape: Shape,
        side: Float,
    ) = (shape.createOutline(Size(side, side), LayoutDirection.Ltr, Density(1f)) as Outline.Generic).path

    private fun assertBounds(
        expected: Rect,
        actual: Rect,
        within: Float,
    ) {
        assertEquals(expected.left, actual.left, within)
        assertEquals(expected.top, actual.top, within)
        assertEquals(expected.right, actual.right, within)
        assertEquals(expected.bottom, actual.bottom, within)
    }

    @Test
    fun `each outline fills its 52 by 52 box as drawn on the web`() {
        assertBounds(Rect(4.6f, 2.4f, 47.4f, 50.25f), path(FaceShapes.Me, 52f).getBounds(), within = 1f)
        assertBounds(Rect(4.2f, 2.05f, 47.8f, 49.95f), path(FaceShapes.Person, 52f).getBounds(), within = 1.3f)
        assertBounds(Rect(1.6f, 1.6f, 50.4f, 50.4f), path(FaceShapes.Connections, 52f).getBounds(), within = 1.5f)
        assertBounds(Rect(1.3f, 0.95f, 50.7f, 49.85f), path(FaceShapes.Public, 52f).getBounds(), within = 0.5f)
    }

    @Test
    fun `an outline grows with its face`() {
        shapes.forEach { shape ->
            val small = path(shape, 52f).getBounds()
            val large = path(shape, 104f).getBounds()
            assertBounds(Rect(small.topLeft * 2f, small.bottomRight * 2f), large, within = 0.1f)
        }
    }

    @Test
    fun `the middle is inside, where the drawing goes, and the corner is not`() {
        shapes.forEach { shape ->
            val region = android.graphics.Region()
            region.setPath(path(shape, 104f).asAndroidPath(), android.graphics.Region(0, 0, 104, 104))
            assertTrue(region.contains(52, 52))
            assertTrue(!region.contains(1, 1))
        }
    }
}
