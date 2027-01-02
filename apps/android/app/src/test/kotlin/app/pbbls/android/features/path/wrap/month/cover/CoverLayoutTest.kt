package app.pbbls.android.features.path.wrap.month.cover

import org.junit.Assert.assertEquals
import org.junit.Test

/** The cover card's measures (iOS `CoverLayoutTests`). */
class CoverLayoutTest {
    private fun fit(
        width: Double,
        height: Double,
        band: Double? = 112.0,
    ) = CoverLayout.fitting(width, height, band)

    @Test
    fun `a tall card shares its spare room above and below the ring`() {
        val layout = fit(369.0, 640.0)
        assertEquals(361, layout.side)
        assertEquals(70.0, layout.ringTop, 0.0)
        // The band is 112 high and 27 from the foot.
        assertEquals(70.0, 640 - 27 - 112 - (layout.ringTop + layout.side), 0.0)
    }

    @Test
    fun `a card with just enough room shares none`() {
        assertEquals(CoverLayout(361, 0.0), fit(369.0, 500.0))
    }

    @Test
    fun `on a short card the ring gives way, not the band`() {
        assertEquals(CoverLayout(301, 0.0), fit(351.0, 440.0))
    }

    @Test
    fun `a narrow card limits the ring too`() {
        assertEquals(351, fit(351.0, 640.0).side)
    }

    @Test
    fun `without people the ring is in the middle`() {
        assertEquals(CoverLayout(361, 139.5), fit(369.0, 640.0, band = null))
    }

    @Test
    fun `the ring's side is a whole number of points, so that a third of one asks for no other picture`() {
        assertEquals(301, fit(369.0, 440.0).side)
        assertEquals(301, fit(369.0, 440 + 1.0 / 3).side)
        // A rounding's breadth under a whole point is that point.
        assertEquals(301, fit(369.0, 440 - 0.001).side)
    }

    @Test
    fun `the plain page's card is as tall as what it holds`() {
        val cases =
            listOf(
                Triple(369.0, 112.0 as Double?, 500.0),
                Triple(351.0, 112.0, 490.0),
                Triple(369.0, 125.0, 513.0),
                Triple(369.0, null, 415.0),
                Triple(351.0, null, 405.0),
            )
        for ((width, band, height) in cases) {
            assertEquals(height, CoverLayout.height(width, band), 0.0)
            // Fitted in that card, the ring keeps the side the height was counted with.
            assertEquals(minOf(width, 361.0).toInt(), fit(width, height, band).side)
        }
    }
}
