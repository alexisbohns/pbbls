package app.pbbls.android.features.path.objects.tag

import android.app.Application
import androidx.compose.ui.geometry.Offset
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The tag's string really fastens: round the print, its two turns reach past the print's sides and start and end under it,
 * its two bands cross the whole face, it knots on the face, and its lead reaches the eyelet. Without a photo, the loop leaves
 * the eyelet and comes back to it, rising above the tag inside the object. Which strand lies over which is the drawing's.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class TagStringTest {
    private fun distance(
        a: Offset,
        b: Offset,
    ) = hypot(a.x - b.x, a.y - b.y)

    @Test
    fun `the string fastens a print of every ratio`() {
        for (ratio in listOf(0.5f, 2f / 3f, 1f, 1.5f, 2f)) {
            val layout = TagAssembly.layout(hasPhoto = true, ratio = ratio)
            val print = layout.print!!
            val string = TagString.geometry(layout, mirrored = false)

            assertEquals(2, string.turns.size)
            for (turn in string.turns) {
                assertTrue("a turn reaches past the edge at $ratio", turn.reach.x < 0f || turn.reach.x > print.width)
                for (end in listOf(turn.start, turn.end)) {
                    assertTrue("a turn's end is tucked under the print at $ratio", end.x > 0f && end.x < print.width)
                }
            }
            assertTrue(string.turns.any { it.reach.x < 0f } && string.turns.any { it.reach.x > print.width })

            assertEquals(2, string.bands.size)
            for (band in string.bands) {
                assertTrue("a band crosses the face at $ratio", band.start.x <= 0f && band.end.x >= print.width)
            }

            val knot = string.knotOnPrint
            assertTrue(knot.x > 0f && knot.x < print.width && knot.y > 0f && knot.y < print.height)

            val eyelet = TagAssembly.eyeletCentre(layout, TagAssembly.TAG_TILT)
            assertEquals(eyelet.x, string.leadEnd.x, 0.001f)
            assertEquals(eyelet.y, string.leadEnd.y, 0.001f)
            assertFalse(string.lead.isEmpty)
            assertFalse(string.under.isEmpty)
            assertFalse(string.over.isEmpty)
            assertFalse(string.knot.isEmpty)

            assertTrue("the lead reaches the eyelet at $ratio", string.leadPoints.any { distance(it, eyelet) < 0.001f })
            val ring = TagAssembly.RING / 2f * layout.tag.width / 100f
            assertTrue("the lead ends on the eyelet's ring at $ratio", distance(string.leadPoints.last(), eyelet) <= ring)
        }
    }

    @Test
    fun `the lone tag has a loop that starts and ends in its eyelet`() {
        val lone = TagAssembly.layout(hasPhoto = false, ratio = null)
        val loop = TagString.geometry(lone, mirrored = false)
        assertTrue(loop.turns.isEmpty() && loop.bands.isEmpty() && loop.lead.isEmpty)
        val eyelet = TagAssembly.eyeletCentre(lone, 0f)
        for (end in listOf(loop.loopStart, loop.loopEnd)) {
            assertTrue("the loop ends in the eyelet", distance(end, eyelet) < TagAssembly.EYELET / 2f)
        }
        assertTrue(loop.loopApex.y < lone.tag.top && loop.loopApex.y > 0f)
        assertFalse(loop.over.isEmpty)
        assertFalse(loop.knot.isEmpty)
    }

    @Test
    fun `mirrored, the lead ends in the eyelet turned the other way`() {
        val mirror = TagAssembly.layout(hasPhoto = true, ratio = 1.5f).mirrored
        val string = TagString.geometry(mirror, mirrored = true)
        val eyelet = TagAssembly.eyeletCentre(mirror, -TagAssembly.TAG_TILT)
        assertEquals(eyelet.x, string.leadEnd.x, 0.001f)
        assertEquals(eyelet.y, string.leadEnd.y, 0.001f)
    }

    @Test
    fun `mirroring puts the knot on the other side of the face and the string's reach is symmetric`() {
        val layout = TagAssembly.layout(hasPhoto = true, ratio = 1.5f)
        val print = layout.print!!
        val ltr = TagString.geometry(layout, mirrored = false)
        val rtl = TagString.geometry(layout.mirrored, mirrored = true)
        assertTrue(ltr.knotOnPrint.x > print.width / 2f)
        assertTrue(rtl.knotOnPrint.x < print.width / 2f)
        assertTrue(abs((ltr.knotOnPrint.x + rtl.knotOnPrint.x) - print.width) < 0.001f)
    }
}
