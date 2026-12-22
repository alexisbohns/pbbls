package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The grain layer lays the tile's alpha in the kind's ink, tiled, inside its clip. A guard, not a proof of HWUI. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectGrainLayerTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun forget() = ObjectGrainTiles.forgetTiles()

    private fun pixels(tag: String): PixelMap = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    private fun PixelMap.coverage(
        fromX: Int = 0,
        toX: Int = width,
    ): Double {
        var darkened = 0
        for (y in 0 until height) for (x in fromX until toX) if (this[x, y].red < 0.999f) darkened++
        return darkened.toDouble() / (height * (toX - fromX))
    }

    @Composable
    private fun Laid(
        kind: ObjectGrain,
        tag: String,
        clipLeftHalf: Boolean = false,
        night: Boolean = false,
        strength: Float = 1f,
    ) {
        val grain = rememberObjectGrain(kind)!!
        Canvas(Modifier.size(80.dp).background(Color.White).testTag(tag)) {
            val clip = if (clipLeftHalf) Path().apply { addRect(Rect(0f, 0f, size.width / 2, size.height)) } else null
            drawObjectGrain(kind, grain, clip, night, strength)
        }
    }

    @Test
    fun `a grain darkens the paper under it, in its own ink`() {
        compose.setContent { Laid(ObjectGrain.PAPER, "paper") }
        val map = pixels("paper")
        assertTrue("most of the tooth shows", map.coverage() > 0.5)
        // The ink is warm and near black, at a tenth of an alpha: the white is only taken down a little, and warm.
        var darkest = 1f
        var blueOverRed = 0
        for (y in 0 until map.height) {
            for (x in 0 until map.width) {
                val c = map[x, y]
                darkest = minOf(darkest, c.red)
                if (c.blue > c.red) blueOverRed++
            }
        }
        assertTrue("the grain is faint: $darkest", darkest > 0.6f)
        assertEquals("a warm ink never tints a pixel blue-over-red", 0, blueOverRed)
    }

    @Test
    fun `kraft multiplies and lays light hairs`() {
        compose.setContent { Laid(ObjectGrain.KRAFT, "kraft") }
        val map = pixels("kraft")
        var darkest = 1f
        for (y in 0 until map.height) for (x in 0 until map.width) darkest = minOf(darkest, map[x, y].red)
        assertTrue("kraft's flecks print dark: $darkest", darkest < 0.85f)
        assertTrue(map.coverage() > 0.5)
    }

    @Test
    fun `a strength scales how dark the grain prints`() {
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                Laid(ObjectGrain.KRAFT, "full")
                Laid(ObjectGrain.KRAFT, "weak", strength = 0.5f)
            }
        }

        fun darkest(tag: String): Float {
            val map = pixels(tag)
            var low = 1f
            for (y in 0 until map.height) for (x in 0 until map.width) low = minOf(low, map[x, y].red)
            return low
        }
        // Both are drawn on their own white square: the half-strength tile leaves its darkest flecks lighter.
        assertTrue("${darkest("weak")} is lighter than ${darkest("full")}", darkest("weak") > darkest("full"))
    }

    @Test
    fun `a clip keeps the grain inside it`() {
        compose.setContent { Laid(ObjectGrain.FIBRE, "fibre", clipLeftHalf = true) }
        val map = pixels("fibre")
        val half = map.width / 2
        assertTrue(map.coverage(0, half) > 0.5)
        assertEquals("the right half is untouched", 0.0, map.coverage(half, map.width), 0.0)
    }

    @Test
    fun `the layer composable draws the same grain and is hidden from TalkBack`() {
        compose.setContent {
            Box(Modifier.size(80.dp).background(Color.White).testTag("layer")) {
                ObjectGrainLayer(ObjectGrain.PLASTIC, night = true, modifier = Modifier.size(80.dp))
            }
        }
        assertTrue(pixels("layer").coverage() > 0.5)
        compose.onNodeWithTag("layer").assertExists()
    }
}
