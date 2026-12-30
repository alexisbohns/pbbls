package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.StoneBirthFeel.Hum
import app.pbbls.android.core.common.stones.StoneBirthFeel.Tap
import app.pbbls.android.core.model.Valence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS's `StoneCeremonyScoreTests`, with its numbers. */
class StoneCeremonyScoreTest {
    private val feel = StoneBirthFeel(listOf(Tap(1.0, 1.0, 1.0)), listOf(Hum(1.0, 2.0, listOf(0.5, 0.7), 0.5)))

    private fun full(
        valence: Valence,
        birth: Double? = null,
    ) = StoneCeremonyTimeline.of(valence, StoneCeremonyMode.FULL, birth)

    private fun assertTap(
        tap: Tap,
        at: Double,
        force: Double,
        edge: Double,
    ) {
        assertEquals(at, tap.at, 1e-9)
        assertEquals(force, tap.force, 1e-6)
        assertEquals(edge, tap.edge, 1e-6)
    }

    @Test
    fun `the stone lands with its weight`() {
        val t = full(Valence.NEUTRAL_MEDIUM)
        // Set down finished, it has nothing but its landing.
        val score = StoneCeremonyScore.act1(t, feel)
        assertEquals(2, score.taps.size)
        assertTap(score.taps[0], t.contact, 0.90, 0.45)
        assertTap(score.taps[1], t.contact + 0.070, 0.405, 0.35)
        assertEquals(t.contact, score.hums.single().at, 0.0)
        assertEquals(
            0.0,
            score.hums
                .single()
                .force
                .last(),
            0.0,
        )
        val small = full(Valence.LOWLIGHT_SMALL)
        assertTap(StoneCeremonyScore.act1(small).taps[0], small.contact, 0.80, 0.25)
        val large = full(Valence.HIGHLIGHT_LARGE)
        assertTap(StoneCeremonyScore.act1(large).taps[0], large.contact, 1.00, 0.80)
    }

    @Test
    fun `every moment is felt, the hard ones as much, and never before the contact`() {
        for (valence in Valence.entries) {
            for (mode in StoneCeremonyMode.entries) {
                val t = StoneCeremonyTimeline.of(valence, mode, birth = 5.0)
                val score = StoneCeremonyScore.act1(t, feel)
                assertTrue(score.taps.first().at >= t.contact)
                assertFalse(StoneCeremonyScore.act2(t).isEmpty)
                if (mode != StoneCeremonyMode.FULL) {
                    assertTrue(score.taps.size == 1 && score.hums.isEmpty())
                    continue
                }
                assertTap(score.taps.last(), t.contact + 1.03, 1.0, 1.0)
                assertEquals(t.contact + 1.03, score.hums.last().at, 1e-9)
            }
        }
    }

    @Test
    fun `Continue, then the stone on its day`() {
        val taps = StoneCeremonyScore.act2(full(Valence.NEUTRAL_MEDIUM)).taps
        assertEquals(2, taps.size)
        assertTap(taps[0], 0.0, 0.45, 0.45)
        assertTap(taps[1], 0.38, 0.80, 0.50)
        assertEquals(0.70, StoneCeremonyScore.act2(full(Valence.NEUTRAL_SMALL)).taps[1].force, 0.0)
        assertEquals(0.90, StoneCeremonyScore.act2(full(Valence.NEUTRAL_LARGE)).taps[1].force, 0.0)
    }
}
