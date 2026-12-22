package app.pbbls.android.features.path.objects.tag

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** `tag`'s layout: the lone tag under its loop, the print over the tag's shoulder, the clamps, the tilts' overhang. Pure geometry. */
class TagAssemblyTest {
    private fun close(
        a: Float,
        b: Float,
        tolerance: Float = 0.05f,
    ) = abs(a - b) <= tolerance

    private fun Rect.holds(other: Rect) = other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    @Test
    fun `without a photo the tag stands alone under its loop`() {
        val layout = TagAssembly.layout(hasPhoto = false, ratio = null)
        assertEquals(Size(100f, 179f), layout.size)
        assertTrue(layout.loop)
        assertNull(layout.print)
        assertEquals(Rect(0f, 22f, 100f, 179f), layout.tag)
        assertEquals(100f / 179f, TagAssembly.aspect(null, hasPhoto = false), 0.0005f)
    }

    @Test
    fun `a landscape photo puts the print over the tag's shoulder`() {
        val layout = TagAssembly.layout(hasPhoto = true, ratio = 1.5f)
        val print = layout.print
        assertNotNull(print)
        print!!
        assertTrue(close(print.left, 6f) && close(print.top, 6f))
        assertTrue(close(print.width, 75.8f) && close(print.height, 52.13f))
        assertTrue(close(layout.tag.top, 42.13f))
        assertTrue(close(layout.tag.left, 43f) && close(layout.tag.width, 52f))
        assertTrue(close(layout.size.height, 123.77f))
        assertFalse(layout.loop)
    }

    @Test
    fun `a portrait photo is 44 by 66 and the tag sits lower`() {
        val layout = TagAssembly.layout(hasPhoto = true, ratio = 2f / 3f)
        val print = layout.print!!
        assertTrue(close(print.width - 2 * TagAssembly.BORDER, 44f))
        assertTrue(close(print.height - 2 * TagAssembly.BORDER, 66f))
        assertTrue(close(layout.tag.top, 60.8f))
    }

    @Test
    fun `a photo of unknown ratio is a square print, and the tag has no print`() {
        assertEquals(TagAssembly.layout(true, 1f), TagAssembly.layout(true, null))
        assertEquals(TagAssembly.layout(false, null), TagAssembly.layout(false, 1.5f))
    }

    @Test
    fun `the print and the tag stay inside the object, and the tilts overhang by under two units`() {
        val ratios: List<Float?> = (0..15).map { 0.5f + it * 0.1f } + listOf(null)
        for (ratio in ratios) {
            val layout = TagAssembly.layout(hasPhoto = ratio != null, ratio = ratio)
            val bounds = Rect(0f, 0f, layout.size.width, layout.size.height)
            assertTrue("tag at $ratio", bounds.holds(layout.tag))
            layout.print?.let { assertTrue("print at $ratio", bounds.holds(it)) }
            val overhang = TagAssembly.overhang(layout)
            assertTrue("overhang at $ratio: $overhang", overhang.top < 2f && overhang.leading < 2f && overhang.bottom < 2f)
            assertEquals(overhang.leading, overhang.trailing, 0f)
        }
    }

    @Test
    fun `a tilted print overhangs, and the overhang is the same mirrored`() {
        val layout = TagAssembly.layout(hasPhoto = true, ratio = 1.5f)
        val overhang = TagAssembly.overhang(layout)
        assertTrue(overhang.leading > 0f || overhang.top > 0f || overhang.bottom > 0f)
        assertEquals(overhang, TagAssembly.overhang(layout.mirrored))
    }

    @Test
    fun `a panorama or a screenshot is cropped to 2 to 1 or 1 to 2, a probing photo is square`() {
        assertEquals(TagAssembly.aspect(2f, true), TagAssembly.aspect(4f, true), 0f)
        assertEquals(TagAssembly.aspect(0.5f, true), TagAssembly.aspect(0.2f, true), 0f)
        assertEquals(TagAssembly.aspect(1f, true), TagAssembly.aspect(null, true), 0f)
        assertEquals(100f / 179f, TagAssembly.aspect(1.5f, false), 0f)
    }

    @Test
    fun `mirrored, the assembly is flipped across the width`() {
        val mirror = TagAssembly.layout(hasPhoto = true, ratio = 1.5f).mirrored
        assertTrue(close(mirror.print!!.right, 94f) && close(mirror.tag.left, 5f))
        assertEquals(TagAssembly.layout(true, 1.5f).tag.top, mirror.tag.top, 0f)
    }

    @Test
    fun `a rotation turns clockwise on screen about its centre, and zero leaves the point`() {
        val turned = TagAssembly.rotate(Offset(10f, 0f), Offset.Zero, 90f)
        assertTrue(close(turned.x, 0f, 0.001f) && close(turned.y, 10f, 0.001f))
        val still = Offset(3f, 4f)
        assertEquals(still, TagAssembly.rotate(still, Offset(1f, 1f), 0f))
    }

    @Test
    fun `the eyelet sits ten tag units under the tag's top, turned with it`() {
        val lone = TagAssembly.layout(hasPhoto = false, ratio = null)
        val eyelet = TagAssembly.eyeletCentre(lone, 0f)
        assertTrue(close(eyelet.x, 50f, 0.001f) && close(eyelet.y, 32f, 0.001f))
        val tilted = TagAssembly.eyeletCentre(TagAssembly.layout(true, 1.5f), TagAssembly.TAG_TILT)
        val upright = TagAssembly.eyeletCentre(TagAssembly.layout(true, 1.5f), 0f)
        assertTrue("clockwise on screen carries a point above the centre to the right", tilted.x > upright.x)
    }
}
