package app.pbbls.android.features.path.objects.forms

import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.PebbleOutlineGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pebble's printed forms keep the outline's own aspect by valence, and wear each moment's mark differently, within bounds. */
class PebbleMarkGeometryTest {
    @Test
    fun `the frame keeps the outline's aspect for every valence`() {
        Valence.entries.forEach { valence ->
            val frame = PebbleMarkGeometry.frame(60.dp, valence)
            assertEquals(60.dp, frame.width)
            assertEquals(PebbleOutlineGeometry.aspectRatio(valence.sizeGroup), frame.width / frame.height, 0.001f)
        }
    }

    @Test
    fun `a moment's noise is one of the four fixed seeds, whatever its seed`() {
        val seeds = listOf(0L, 1L, 7L, 0xFFFF_FFFFL, 123_456_789L, -1L, Long.MIN_VALUE, Long.MAX_VALUE)
        seeds.forEach { assertTrue(PebbleMarkGeometry.noiseSeed(it) in PebbleMarkGeometry.NOISE_SEEDS) }
        assertEquals(4, PebbleMarkGeometry.NOISE_SEEDS.distinct().size)
    }

    @Test
    fun `every seed lands on every noise seed, so no moment is left without wear`() {
        val used = (0L until 64L).map { PebbleMarkGeometry.noiseSeed(it) }.toSet()
        assertEquals(PebbleMarkGeometry.NOISE_SEEDS.toSet(), used)
    }

    @Test
    fun `the wear is the same for a seed every time and stays in its ranges`() {
        (0L until 2000L step 7).forEach { seed ->
            val wear = PebbleMarkWear(seed * 2_654_435_761L)
            assertTrue(wear.quarterTurns in 0..3)
            assertTrue(wear.quadrant in 0..3)
            assertTrue(wear.light >= 0f && wear.light < 2f * Math.PI.toFloat())
            val again = PebbleMarkWear(seed * 2_654_435_761L)
            assertEquals(wear.quarterTurns, again.quarterTurns)
            assertEquals(wear.mirrored, again.mirrored)
            assertEquals(wear.quadrant, again.quadrant)
            assertEquals(wear.light, again.light, 0f)
        }
    }

    @Test
    fun `two moments that share a noise seed do not all wear alike`() {
        val sharing = (0L until 4096L).filter { PebbleMarkGeometry.noiseSeed(it) == PebbleMarkGeometry.NOISE_SEEDS[0] }
        val wears = sharing.map { PebbleMarkWear(it) }
        assertTrue(wears.map { it.quarterTurns }.toSet().size > 1)
        assertTrue(wears.map { it.mirrored }.toSet().size > 1)
        assertTrue(wears.map { it.quadrant }.toSet().size > 1)
    }

    @Test
    fun `a seed is read as thirty-two bits`() {
        assertEquals(PebbleMarkWear(0x1234_5678L).light, PebbleMarkWear(0x7_1234_5678L).light, 0f)
        assertEquals(PebbleMarkGeometry.noiseSeed(5L), PebbleMarkGeometry.noiseSeed(5L + (1L shl 32)))
    }
}
