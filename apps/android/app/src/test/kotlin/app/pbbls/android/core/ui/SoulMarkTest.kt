package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A soul with no glyph keeps its slot as a dashed square: the spine's ink3 unless the caller names its own. A guard, not a proof of HWUI. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-mdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SoulMarkTest {
    @get:Rule
    val compose = createComposeRule()

    private fun placeholder(colour: Color?): PixelMap {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.size(40.dp).background(Color.White).testTag("mark")) {
                        SoulMark(glyph = null, ink = Color.Black, modifier = Modifier.size(40.dp), placeholder = colour)
                    }
                }
            }
        }
        return compose.onNodeWithTag("mark").captureToImage().toPixelMap()
    }

    private fun PixelMap.reddish(): Int {
        var count = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (this[x, y].let {
                        it.red > 0.8f && it.green < 0.4f && it.blue < 0.4f
                    }
                ) {
                    count++
                }
            }
        }
        return count
    }

    @Test
    fun `a named placeholder colour draws the dashed square in it`() {
        assertTrue("the dashes are red", placeholder(Color.Red).reddish() > 20)
    }

    @Test
    fun `without one the placeholder keeps the spine's ink`() {
        assertEquals("no red anywhere", 0, placeholder(null).reddish())
    }
}
