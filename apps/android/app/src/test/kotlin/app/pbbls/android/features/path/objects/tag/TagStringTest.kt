package app.pbbls.android.features.path.objects.tag

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathIterator
import androidx.compose.ui.graphics.PathSegment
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

    // The twist: short slanted hatches laid along the strand, so it reads as laid cord.

    /** The hatches of [path] as (start, end) pairs, in the order they were laid. */
    private fun hatches(path: Path): List<Pair<Offset, Offset>> {
        val found = mutableListOf<Pair<Offset, Offset>>()
        var from = Offset.Zero
        val iterator = PathIterator(path)
        while (iterator.hasNext()) {
            val segment = iterator.next()
            val p = segment.points
            when (segment.type) {
                PathSegment.Type.Move -> from = Offset(p[0], p[1])
                PathSegment.Type.Line -> found += Offset(p[0], p[1]) to Offset(p[2], p[3])
                else -> Unit
            }
        }
        return found
    }

    private fun middle(hatch: Pair<Offset, Offset>) = Offset((hatch.first.x + hatch.second.x) / 2f, (hatch.first.y + hatch.second.y) / 2f)

    private fun distanceToSegment(
        p: Offset,
        a: Offset,
        b: Offset,
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val f = (((p.x - a.x) * dx + (p.y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + f * dx), p.y - (a.y + f * dy))
    }

    /** The two bands of the print's face, in object units (the print's placement applied). */
    private fun bandsInObject(layout: TagAssembly.Layout): List<Pair<Offset, Offset>> {
        val toObject = TagString.placement(layout.print!!, TagAssembly.PRINT_TILT)
        return TagString.geometry(layout, mirrored = false).bands.map { toObject(it.start) to toObject(it.end) }
    }

    @Test
    fun `the twist lays hatches along the bands across the print and along the lead`() {
        for (ratio in listOf(0.5f, 1f, 1.5f, 2f)) {
            val string = TagString.geometry(TagAssembly.layout(hasPhoto = true, ratio = ratio), mirrored = false)
            assertTrue("hatches on the face at $ratio", hatches(string.overTwist).size > 4)
            assertTrue("hatches on the lead at $ratio", hatches(string.leadTwist).size > 4)
        }
    }

    @Test
    fun `along a band the hatches lie one twist and gap apart`() {
        val layout = TagAssembly.layout(hasPhoto = true, ratio = 1.5f)
        val thickness = TagAssembly.STRING * layout.tag.width / 100f
        val spacing = (TagAssembly.TWIST + TagAssembly.TWIST_GAP) / TagAssembly.STRING * thickness
        val (start, end) = bandsInObject(layout).first()
        val onFirstBand =
            hatches(TagString.geometry(layout, mirrored = false).overTwist)
                .map(::middle)
                .filter { distanceToSegment(it, start, end) < 0.01f }
        assertTrue("a band holds several hatches", onFirstBand.size >= 4)
        // The strand is walked at a twentieth of a spacing, so a gap is a spacing within that step.
        for ((a, b) in onFirstBand.zipWithNext()) {
            assertEquals(spacing, hypot(b.x - a.x, b.y - a.y), 0.06f * spacing)
        }
        assertEquals(4f / 3f, spacing / thickness, 1e-4f)
    }

    @Test
    fun `each hatch lies within the string's width of its curve`() {
        val layout = TagAssembly.layout(hasPhoto = true, ratio = 1.5f)
        val thickness = TagAssembly.STRING * layout.tag.width / 100f
        val bands = bandsInObject(layout)
        for (hatch in hatches(TagString.geometry(layout, mirrored = false).overTwist)) {
            val near = bands.minOf { (a, b) -> minOf(distanceToSegment(hatch.first, a, b), distanceToSegment(hatch.second, a, b)) }
            assertTrue("a hatch strays $near from its band", near <= thickness)
            assertTrue(hypot(hatch.second.x - hatch.first.x, hatch.second.y - hatch.first.y) <= 0.84f * thickness + 1e-3f)
        }
        // The lead: every hatch lies within a thickness of the lead as drawn (the path's own segments, sampled densely).
        val string = TagString.geometry(layout, mirrored = false)
        val lead = mutableListOf<Offset>()
        val iterator = PathIterator(string.lead)
        while (iterator.hasNext()) {
            val segment = iterator.next()
            val p = segment.points
            when (segment.type) {
                PathSegment.Type.Move -> lead += Offset(p[0], p[1])
                PathSegment.Type.Line -> lead += Offset(p[2], p[3])
                PathSegment.Type.Cubic ->
                    for (i in 1..200) {
                        val f = i / 200f
                        val g = 1f - f

                        fun at(k: Int) = g * g * g * p[k] + 3 * g * g * f * p[k + 2] + 3 * g * f * f * p[k + 4] + f * f * f * p[k + 6]
                        lead += Offset(at(0), at(1))
                    }
                else -> Unit
            }
        }
        assertTrue(lead.size > 10)
        for (hatch in hatches(string.leadTwist)) {
            val near = lead.zipWithNext().minOf { (a, b) -> distanceToSegment(middle(hatch), a, b) }
            assertTrue("a hatch strays $near from the lead", near <= thickness)
        }
    }

    @Test
    fun `the lone tag's loop is twisted and it has no lead to twist`() {
        val loop = TagString.geometry(TagAssembly.layout(hasPhoto = false, ratio = null), mirrored = false)
        assertTrue(loop.leadTwist.isEmpty)
        assertTrue(hatches(loop.overTwist).size > 4)
    }
}
