package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A text that fits keeps its full size (SwiftUI's `minimumScaleFactor`), one that does not shrinks to what fits, and none
 * goes under the floor: the size drawn is read from the text's own layout.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectAutoSizeTest {
    @get:Rule
    val compose = createComposeRule()

    private class Ask(
        val size: Float,
        val minScale: Float,
        val width: Dp,
        val text: String,
        val steps: Int?,
    )

    private var ask by mutableStateOf(Ask(10f, 0.5f, 100.dp, "x", null))
    private var layout: TextLayoutResult? = null

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                val now = ask
                Box(Modifier.width(now.width)) {
                    Text(
                        now.text,
                        style = TextStyle(fontSize = now.size.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize =
                            now.steps?.let { objectAutoSize(now.size.sp, now.minScale, it) } ?: objectAutoSize(now.size.sp, now.minScale),
                        onTextLayout = { layout = it },
                    )
                }
            }
        }
    }

    /** The font size the text was laid out with when asked for [size], floored at [minScale], in [width]. */
    private fun drawn(
        size: Float,
        minScale: Float,
        width: Dp,
        text: String,
        steps: Int? = null,
    ): Float {
        ask = Ask(size, minScale, width, text, steps)
        compose.waitForIdle()
        val l = requireNotNull(layout)
        return l.layoutInput.style.fontSize.value
    }

    @Test
    fun `a text that fits keeps its full size, at every size, floor and width the models use`() {
        show()
        for (size in listOf(1.8f * 3.9f, 2.4f * 3.9f, 3f * 3.9f, 5f * 3.9f, 3.6f * 3.9f, 8.5f * 3.9f)) {
            for (min in listOf(0.6f, 0.7f, 0.75f, 0.8f)) {
                for (steps in listOf(null, 7, 40)) {
                    for (width in listOf(380.dp, 300.dp)) {
                        val got = drawn(size, min, width, "TELEGRAM", steps)
                        assertEquals("size $size floor $min steps $steps at $width", size, got, 0.0005f * size)
                        assertTrue("never drawn larger than asked: $got of $size", got <= size * 1.000001f)
                    }
                }
            }
        }
    }

    @Test
    fun `a text too wide shrinks to what fits, and at its floor truncates and goes no lower`() {
        show()
        val full = drawn(20f, 0.6f, 380.dp, "TELEGRAM")
        assertEquals(20f, full, 0.01f)
        val laid = requireNotNull(layout)
        val natural = with(laid.layoutInput.density) { laid.size.width.toDp() }

        // Four fifths of the room it wants: smaller than asked, above the floor, whole.
        val shrunk = drawn(20f, 0.6f, natural * 0.8f, "TELEGRAM")
        assertTrue("shrinks into the room ($shrunk)", shrunk < 16.1f && shrunk > 15f)
        assertTrue("and is whole", !requireNotNull(layout).isLineEllipsized(0))

        // Under the floor's own width: the floor, and an ellipsis.
        val floored = drawn(20f, 0.6f, natural * 0.4f, "TELEGRAM")
        assertEquals("never under the floor", 12f, floored, 0.001f)
        assertTrue("then it truncates", requireNotNull(layout).isLineEllipsized(0))
    }

    /** What a text that does not fit gets is the grid's floor and its steps: the floor is [minScale] of the size, the top step the size itself. */
    @Test
    fun `the grid starts at the floor, lands on the full size and offers nothing above it`() {
        for (size in listOf(7.02f, 9.36f, 11.7f, 19.5f, 33.15f)) {
            for (min in listOf(0.6f, 0.7f, 0.75f, 0.8f)) {
                for (steps in listOf(7, 16, 40)) {
                    val grid = AutoSizeGrid.of(size, min, steps)
                    assertEquals(size * min, grid.min, 0f)
                    val top = grid.min + steps * grid.step
                    assertEquals("size $size floor $min steps $steps", size, top, 0.000001f * size)
                    assertTrue("the full size is offered", top <= grid.max)
                    assertTrue("nothing above it is offered", top + grid.step > grid.max)
                    assertTrue("the largest size drawn is not visibly more than asked", grid.max - grid.step * 0.5f <= size * 1.000001f)
                }
            }
        }
    }
}
