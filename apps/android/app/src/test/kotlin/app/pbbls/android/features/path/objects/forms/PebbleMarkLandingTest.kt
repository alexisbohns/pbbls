package app.pbbls.android.features.path.objects.forms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The curve every model's pebble mark lands on: iOS's cases, verbatim. */
class PebbleMarkLandingTest {
    private val tolerance = 1e-6f
    private val grid = (0..100).map { it / 100f }

    @Test
    fun `the mark is absent at the start and laid at the end`() {
        assertEquals(0f, PebbleMarkLanding.opacity(0f), tolerance)
        assertEquals(1f, PebbleMarkLanding.opacity(1f), tolerance)
        assertEquals(1.6f, PebbleMarkLanding.scale(0f), tolerance)
        assertEquals(1f, PebbleMarkLanding.scale(1f), tolerance)
    }

    @Test
    fun `the press is the smallest the mark gets`() {
        assertEquals(0.96f, PebbleMarkLanding.scale(PebbleMarkLanding.PRESS_AT), tolerance)
        assertTrue(grid.all { PebbleMarkLanding.scale(it) >= 0.96f - tolerance })
        assertEquals(PebbleMarkLanding.PRESS_AT, grid.minBy { PebbleMarkLanding.scale(it) }, 0.011f)
    }

    @Test
    fun `the mark never fades back out`() {
        grid.zipWithNext().forEach { (a, b) -> assertTrue(PebbleMarkLanding.opacity(a) <= PebbleMarkLanding.opacity(b) + tolerance) }
    }

    @Test
    fun `the mark is fully there when its fade ends`() {
        assertEquals(1f, PebbleMarkLanding.opacity(0.35f), tolerance)
    }

    @Test
    fun `a progress outside the run is clamped to its ends`() {
        assertEquals(0f, PebbleMarkLanding.opacity(-1f), tolerance)
        assertEquals(1.6f, PebbleMarkLanding.scale(-1f), tolerance)
        assertEquals(1f, PebbleMarkLanding.opacity(2f), tolerance)
        assertEquals(1f, PebbleMarkLanding.scale(2f), tolerance)
    }
}
