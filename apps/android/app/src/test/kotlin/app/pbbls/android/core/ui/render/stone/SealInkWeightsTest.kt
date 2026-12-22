package app.pbbls.android.core.ui.render.stone

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import app.pbbls.android.core.model.ValenceSizeGroup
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
 * A seal given [SealInkWeights] carves in proportion to its width (iOS's 4.5 % carve, 5 % hatch step); one without
 * keeps the dp weights every other caller has. A guard, not a proof of HWUI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SealInkWeightsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `two widths give weights in proportion`() {
        val small = SealInkWeights.forWidth(100f, minCarve = 1f)
        val large = SealInkWeights.forWidth(200f, minCarve = 1f)
        assertEquals(4.5f, small.carve, 1e-4f)
        assertEquals(5f, small.hatchStep, 1e-4f)
        assertEquals(2f * small.carve, large.carve, 1e-4f)
        assertEquals(2f * small.hatchStep, large.hatchStep, 1e-4f)
    }

    @Test
    fun `the carve never goes under its floor`() {
        assertEquals(1f, SealInkWeights.forWidth(10f, minCarve = 1f).carve, 0f)
        assertEquals(3f, SealInkWeights.forWidth(10f, minCarve = 3f).carve, 0f)
    }

    @Composable
    private fun Open(
        tag: String,
        sizeDp: Int,
        weighted: Boolean,
    ) {
        val seal = rememberInkSealPrint(ValenceSizeGroup.MEDIUM, InkPrint.OPEN, Color.Black, Color.White)
        Canvas(Modifier.size(sizeDp.dp).background(Color.White).testTag(tag)) {
            drawSeal(seal, size.width, if (weighted) SealInkWeights.forWidth(size.width, minCarve = 1.dp.toPx()) else null)
        }
    }

    private fun pixels(tag: String): PixelMap = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    /** The pixels the rim inked: the tint under it is a pale grey, never under half. */
    private fun PixelMap.dark(): Int {
        var n = 0
        for (y in 0 until height) for (x in 0 until width) if (this[x, y].red < 0.5f) n++
        return n
    }

    @Test
    fun `a weighted rim grows with the width and the default rim does not`() {
        compose.setContent {
            PebblesTheme {
                Row {
                    Open("default60", 60, weighted = false)
                    Open("default120", 120, weighted = false)
                    Open("weighted60", 60, weighted = true)
                    Open("weighted120", 120, weighted = true)
                }
            }
        }
        // Twice the width is twice the length of rim: at a constant weight twice the ink, at a proportional one four times.
        val byDefault = pixels("default120").dark().toFloat() / pixels("default60").dark()
        val weighted = pixels("weighted120").dark().toFloat() / pixels("weighted60").dark()
        assertTrue("a default rim keeps its dp weight ($byDefault)", byDefault < 2.6f)
        assertTrue("a weighted rim doubles with the width ($weighted)", weighted > 3.3f)
    }

    @Test
    fun `a seal drawn without weights keeps its dp weight`() {
        compose.setContent { PebblesTheme { Open("seal", 60, weighted = false) } }
        // The seal's own 1.1 dp rim on a 60 dp print: 812 px, measured on the default branch, which weights leave untouched.
        val dark = pixels("seal").dark()
        assertTrue("the default rim is the seal's dp rim ($dark)", dark in 780..850)
    }
}
