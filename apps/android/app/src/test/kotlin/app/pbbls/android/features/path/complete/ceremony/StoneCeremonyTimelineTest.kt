package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS's `StoneCeremonyTimelineTests`, with its numbers. */
class StoneCeremonyTimelineTest {
    private fun full(
        valence: Valence,
        birth: Double? = null,
    ) = StoneCeremonyTimeline.of(valence, StoneCeremonyMode.FULL, birth)

    private fun near(
        expected: Double,
        actual: Double,
    ) = assertEquals(expected, actual, 0.0005)

    @Test
    fun `a medium river stone`() {
        val t = full(Valence.NEUTRAL_MEDIUM)
        near(0.32, t.contact)
        near(0.84, t.rested)
        near(0.94, t.nameIn)
        near(1.03, t.karmaIn)
        near(1.10, t.continueIn)
        near(1.40, t.pause)
        near(0.38, t.landing)
        near(0.43, t.dayIn(1))
        near(0.55, t.dayIn(3))
        near(0.58, t.rowIn(0))
        near(0.76, t.rowIn(3))
        near(0.86, t.actionsIn)
        near(1.16, t.settled)
        near(1.465, t.still)
        near(1.0, t.tempo)
    }

    @Test
    fun `without a birth the stone is set down finished`() {
        val low = full(Valence.LOWLIGHT_MEDIUM)
        near(0.42, low.contact)
        near(1.50, low.pause)
        val high = full(Valence.HIGHLIGHT_MEDIUM)
        near(0.28, high.contact)
        near(1.36, high.pause)
        for (i in 0..68) assertEquals(0f, high.act1(i * 0.02, listOf(2f, 2f)).sparkAlpha, 0f)
        near(1.465, high.still)
        assertTrue(high.still >= high.settled)
    }

    @Test
    fun `the sign sets the length, and the words keep their distances from the stone's end`() {
        val t = full(Valence.HIGHLIGHT_MEDIUM, birth = 8.2)
        near(0.28, t.contact)
        near(8.48, t.rested)
        near(9.04, t.pause)
        val without = full(Valence.HIGHLIGHT_MEDIUM)
        for (beat in listOf(
            StoneCeremonyTimeline::nameIn,
            StoneCeremonyTimeline::karmaIn,
            StoneCeremonyTimeline::continueIn,
            StoneCeremonyTimeline::pause,
        )) {
            near(beat(without) - without.rested, beat(t) - t.rested)
        }
        near(without.still, t.still)
        assertEquals(without, t.withoutBirth)
    }

    @Test
    fun `a quiet stone is set down more slowly, and cut at the one pace`() {
        val t = full(Valence.LOWLIGHT_LARGE, birth = 6.0)
        near(0.525, t.contact)
        near(6.525, t.rested)
        near(6.65, t.nameIn)
    }

    @Test
    fun `the calm modes play no birth`() {
        for (mode in listOf(StoneCeremonyMode.REDUCED_MOTION, StoneCeremonyMode.LOW_POWER)) {
            assertEquals(
                StoneCeremonyTimeline.of(Valence.HIGHLIGHT_MEDIUM, mode),
                StoneCeremonyTimeline.of(Valence.HIGHLIGHT_MEDIUM, mode, birth = 8.2),
            )
        }
    }

    @Test
    fun `quiet is slower`() {
        val q = full(Valence.LOWLIGHT_LARGE)
        val n =
            StoneCeremonyTimeline.of(ValenceSizeGroup.LARGE, ValencePolarity.LOWLIGHT, quiet = false, mode = StoneCeremonyMode.FULL)
        for (beat in listOf(
            StoneCeremonyTimeline::contact,
            StoneCeremonyTimeline::rested,
            StoneCeremonyTimeline::nameIn,
            StoneCeremonyTimeline::karmaIn,
            StoneCeremonyTimeline::continueIn,
            StoneCeremonyTimeline::pause,
            StoneCeremonyTimeline::landing,
            StoneCeremonyTimeline::actionsIn,
            StoneCeremonyTimeline::settled,
        )) {
            near(beat(n) * 1.25, beat(q))
        }
        // No sweep, spark or landing waves.
        near(q.settled, q.still)
        assertEquals(1, q.heroWaveCount)
        assertEquals(0, q.landingWaveCount)
        near(1 - (1 - 0.91) / 2, q.dipDepth)
    }

    @Test
    fun modes() {
        assertEquals(StoneCeremonyMode.LOW_POWER, StoneCeremonyMode.resolve(reduceMotion = true, lowPower = true))
        assertEquals(StoneCeremonyMode.REDUCED_MOTION, StoneCeremonyMode.resolve(reduceMotion = true, lowPower = false))
        assertEquals(StoneCeremonyMode.LOW_POWER, StoneCeremonyMode.resolve(reduceMotion = false, lowPower = true))
        assertEquals(StoneCeremonyMode.FULL, StoneCeremonyMode.resolve(reduceMotion = false, lowPower = false))

        val rm = StoneCeremonyTimeline.of(Valence.NEUTRAL_MEDIUM, StoneCeremonyMode.REDUCED_MOTION)
        near(0.25, rm.contact)
        near(0.40, rm.continueIn)
        near(0.30, rm.continueFade)
        near(0.70, rm.pause)
        near(0.25, rm.settled)
        near(0.25, rm.still)
        near(0.25, rm.landing)
        near(0.0, rm.dayIn(2))
        near(0.0, rm.rowIn(1))
        near(0.0, rm.actionsIn)
        assertEquals(0, rm.heroWaveCount + rm.landingWaveCount)

        val lp = StoneCeremonyTimeline.of(Valence.HIGHLIGHT_MEDIUM, StoneCeremonyMode.LOW_POWER)
        near(0.20, lp.contact)
        near(0.20, lp.continueIn)
        near(0.20, lp.continueFade)
        near(0.40, lp.pause)
        near(0.20, lp.settled)
        near(0.20, lp.still)
        assertEquals(0, lp.heroWaveCount + lp.landingWaveCount)
    }
}
