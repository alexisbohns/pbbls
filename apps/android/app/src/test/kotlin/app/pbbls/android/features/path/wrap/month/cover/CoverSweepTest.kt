package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothSeat
import org.junit.Assert.assertEquals
import org.junit.Test

/** The sand's turn (iOS `CoverSweep`), whose own cases come with the intro's score. */
class CoverSweepTest {
    @Test
    fun `the sand starts just before the first stone`() {
        assertEquals(0.2, CoverSweep.origin(listOf(0.5, 0.25, 0.9)), 1e-9)
        assertEquals(-0.05, CoverSweep.origin(emptyList()), 1e-9)
    }

    @Test
    fun `a stone sits on the turn where its seat is, counted from the foot`() {
        // The 8th is a quarter of the way round: on the left.
        assertEquals(0.25, CoverSweep.turn(8, ClothSeat(49.5, 180.5, 22.0)), 1e-9)
        // A stone of the 1st pushed back over the foot still comes first, one of the 31st past it still last.
        assertEquals(0.0, CoverSweep.turn(1, ClothSeat(181.5, 311.5, 22.0)), 1e-9)
        assertEquals(1.0, CoverSweep.turn(31, ClothSeat(179.5, 311.5, 22.0)), 1e-9)
    }

    @Test
    fun `stones land at the pace of a whole turn`() {
        assertEquals(0.0, CoverSweep.landing(0.05), 1e-9)
        assertEquals(0.7, CoverSweep.landing(0.55), 1e-9)
        assertEquals(CoverSweep.landing(1.0), CoverSweep.landing(1.4), 0.0)
    }

    @Test
    fun `nothing shows before the sand sets out, and all of it once round`() {
        assertEquals(0.0, CoverSweep.shown(0.5, 0.0), 0.0)
        assertEquals(1.0, CoverSweep.shown(0.5, 5.0), 0.0)
        assertEquals(1.0, CoverSweep.shown(0.0, 5.0), 0.0)
    }
}
