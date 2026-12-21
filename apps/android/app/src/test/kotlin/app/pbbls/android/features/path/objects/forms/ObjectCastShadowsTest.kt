package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
}
