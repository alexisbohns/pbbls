package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-mdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectCastShadowsTest {
    @get:Rule
    val compose = createComposeRule()

    private val layers =
        listOf(
            ObjectShadowLayer(opacity = 0.8f, radius = 0.1f, y = 0.2f),
            ObjectShadowLayer(opacity = 0.4f, radius = 0.65f, y = 0.7f),
            ObjectShadowLayer(opacity = 1f, radius = 3.65f, x = 1f, y = 4.7f, inset = 3.3f),
        )

    // iOS `roomFromShadows`, verbatim.
    @Test
    fun `the room holds every layer's reach, at the object's unit`() {
        val room = ObjectShadowLayer.room(layers, u = 2f, extra = ObjectInsets(top = 1f))
        assertEquals(2 * (2 * 3.65f + 4.7f - 3.3f), room.bottom, 1e-4f)
        assertEquals(2 * maxOf(2 * 0.65f - 0.7f, 2 * 3.65f - 4.7f - 3.3f) + 1, room.top, 1e-4f)
        assertEquals(2 * (2 * 3.65f + 1 - 3.3f), room.leading, 1e-4f)
        assertEquals(room.leading, room.trailing, 1e-4f)
    }

    @Test
    fun `a lone contact layer asks for no room above or beside`() {
        val room = ObjectShadowLayer.room(listOf(ObjectShadowLayer(opacity = 1f, radius = 0.1f, y = 0.2f)), u = 1f)
        assertEquals(0f, room.top, 1e-4f)
        assertEquals(0.2f, room.bottom, 1e-4f)
        assertEquals(0f, room.leading, 1e-4f)
    }

    @Test
    fun `room adds the extra on its own side only`() {
        val room = ObjectShadowLayer.room(layers, u = 1f, extra = ObjectInsets(top = 3f, leading = 5f, bottom = 7f, trailing = 11f))
        val bare = ObjectShadowLayer.room(layers, u = 1f)
        assertEquals(bare.top + 3f, room.top, 1e-4f)
        assertEquals(bare.leading + 5f, room.leading, 1e-4f)
        assertEquals(bare.bottom + 7f, room.bottom, 1e-4f)
        assertEquals(bare.trailing + 11f, room.trailing, 1e-4f)
    }

    @Test
    fun `a layer is a contact when its blur is under the contact radius`() {
        assertTrue(layers[0].isContact)
        assertTrue(!layers[1].isContact)
        assertTrue(ObjectShadowLayer(1f, ObjectShadowLayer.CONTACT_RADIUS, y = 0f).isContact)
    }

    private fun ground(
        tag: String,
        layers: List<ObjectShadowLayer>,
        night: Boolean,
    ): @androidx.compose.runtime.Composable () -> Unit =
        {
            Box(
                Modifier
                    .size(100.dp)
                    .background(Color.White)
                    .testTag(tag)
                    .padding(30.dp),
            ) {
                Canvas(Modifier.size(40.dp)) {
                    val shape = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
                    drawObjectCastShadows(shape, layers, u = 1f, night = night)
                }
            }
        }

    private fun pixels(tag: String) = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    @Test
    fun `a soft shadow darkens the ground below its shape and not far past it`() {
        compose.setContent(ground("ground", listOf(ObjectShadowLayer(opacity = 1f, radius = 6f, y = 8f)), night = false))
        val map = pixels("ground")
        // The shape sits at 30..70; the shadow is offset 8 down and blurred: 72 is under it, 98 is clear.
        assertTrue("the ground below the shape is shaded", map[50, 72].red < 0.95f)
        assertEquals("far past the reach the ground is bare", 1f, map[50, 98].red, 0.01f)
        assertEquals("above the shape the ground is bare", 1f, map[50, 5].red, 0.01f)
    }

    @Test
    fun `a contact layer is a sharp offset fill`() {
        compose.setContent(ground("ground", listOf(ObjectShadowLayer(opacity = 1f, radius = 0.1f, y = 4f)), night = false))
        val map = pixels("ground")
        assertTrue("under the lower edge, inside the offset", map[50, 72].red < 0.95f)
        assertEquals("one pixel past the offset, bare", 1f, map[50, 76].red, 0.01f)
    }

    @Test
    fun `night casts a deeper shadow than day`() {
        val soft = listOf(ObjectShadowLayer(opacity = 1f, radius = 6f, y = 8f))
        compose.setContent {
            Box {
                Box(Modifier.size(100.dp)) { ground("day", soft, night = false)() }
                Box(Modifier.padding(top = 110.dp).size(100.dp)) { ground("night", soft, night = true)() }
            }
        }
        val day = pixels("day")[50, 72].red
        val night = pixels("night")[50, 72].red
        assertTrue("night $night is darker than day $day", night < day)
    }

    /** The normal CDF, by Abramowitz and Stegun 7.1.26 (|error| < 1.5e-7). */
    private fun phi(x: Float): Double {
        val z = Math.abs(x.toDouble()) / Math.sqrt(2.0)
        val t = 1.0 / (1.0 + 0.3275911 * z)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
        val erf = 1.0 - poly * Math.exp(-z * z)
        return if (x >= 0f) 0.5 * (1.0 + erf) else 0.5 * (1.0 - erf)
    }

    /** The red a day's cast (`0x463016` at 0.30) leaves on white where a unit shadow covers [coverage] of the pixel. */
    private fun dayRed(coverage: Double): Float = (1.0 - 0.30 * coverage * (1.0 - 0x46 / 255.0)).toFloat()

    // SwiftUI's `.shadow(radius:)` blurs with σ = radius (measured on iOS's renders): a layer's blur radius is its σ, in
    // pixels at u = 1. Under the shape's lower edge (y = 70), a distance d below it holds 1 - Φ(d / σ) of the shadow.
    @Test
    fun `the shadow's darkness at a distance follows a gaussian whose sigma is the layer's radius`() {
        val radii = listOf(3f, 6f)
        compose.setContent {
            Column {
                radii.forEach { radius ->
                    ground("ground$radius", listOf(ObjectShadowLayer(opacity = 1f, radius = radius, y = 0f)), night = false)()
                }
            }
        }
        for (radius in radii) {
            val map = pixels("ground$radius")
            for (d in listOf(0, 3, 6, 10)) {
                // The pixel row y = 70 + d is centred d + 0.5 under the edge.
                val expected = dayRed(1.0 - phi((d + 0.5f) / radius))
                assertEquals("radius $radius, $d px under the edge", expected, map[50, 70 + d].red, 0.012f)
            }
        }
    }

    @Test
    fun `a wider blur leaves more shadow at a distance`() {
        compose.setContent {
            Column {
                ground("narrow", listOf(ObjectShadowLayer(opacity = 1f, radius = 2f, y = 0f)), night = false)()
                ground("wide", listOf(ObjectShadowLayer(opacity = 1f, radius = 6f, y = 0f)), night = false)()
            }
        }
        assertTrue("at 8 px the wide shadow is darker", pixels("wide")[50, 78].red < pixels("narrow")[50, 78].red)
    }

    @Test
    fun `a soft shadow of a stroke follows the stroke, in its own colour, offset and blurred`() {
        compose.setContent {
            Box(Modifier.size(100.dp).background(Color.White).testTag("stroke")) {
                Canvas(Modifier.size(100.dp)) {
                    val line =
                        Path().apply {
                            moveTo(20f, 30f)
                            lineTo(80f, 30f)
                        }
                    drawSoftShadow(
                        line,
                        Color.Black,
                        sigma = 2f,
                        dx = 0f,
                        dy = 10f,
                        stroke =
                            androidx.compose.ui.graphics.drawscope
                                .Stroke(6f),
                    )
                }
            }
        }
        val map = pixels("stroke")
        assertTrue("under the stroke, moved 10 down: ${map[50, 40].red}", map[50, 40].red < 0.2f)
        assertEquals("where the stroke itself lies, nothing: only its shadow is drawn", 1f, map[50, 30].red, 0.05f)
        assertEquals("beyond the line's end the shadow stops", 1f, map[10, 40].red, 0.05f)
    }
}
