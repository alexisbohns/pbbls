package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.Paused
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.SetDown
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.Settled
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.ToItsDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS's `StoneCeremonyDriverTests`, less what warms its haptic engine: Android's has nothing to warm. */
class StoneCeremonyDriverTest {
    private class Spy : StoneCeremonyHapticPlaying {
        val plays = mutableListOf<Pair<StoneBirthFeel, Double>>()
        var stops = 0

        override fun play(
            score: StoneBirthFeel,
            begin: Double,
        ) {
            plays += score to begin
        }

        override fun stop() {
            stops++
        }
    }

    private val t0 = 1_000.0
    private val spy = Spy()
    private val feel = StoneBirthFeel(emptyList(), listOf(StoneBirthFeel.Hum(at = 1.0, lasts = 2.0, force = listOf(1.0, 1.0), edge = 0.5)))

    private fun driver(
        valence: Valence = Valence.NEUTRAL_MEDIUM,
        birth: Double? = null,
        phase: StoneCeremonyPhase = SetDown(t0),
    ): StoneCeremonyDriver {
        val timeline = StoneCeremonyTimeline.of(valence, StoneCeremonyMode.FULL, birth)
        return StoneCeremonyDriver(StoneCeremony(timeline, 2, listOf(2.388f, 2.245f), phase), feel.takeIf { birth != null }, spy)
    }

    @Test
    fun `the first act plays from the first frame, and a skip is silent`() {
        val d = driver()
        d.start()
        assertEquals(t0, spy.plays.single().second, 0.0)
        assertEquals(
            0.32,
            spy.plays
                .single()
                .first.taps
                .first()
                .at,
            1e-9,
        )
        d.tapOutside(t0 + 0.5)
        assertEquals(1, spy.stops)
        assertEquals(1, spy.plays.size)
        d.tapOutside(t0 + 0.6)
        assertEquals("a tap that changes nothing stops nothing", 1, spy.stops)
    }

    @Test
    fun `Continue before the pause ends the first act and plays the second`() {
        val d = driver()
        d.start()
        d.tapContinue(t0 + 1)
        assertEquals(1, spy.stops)
        assertEquals(t0 + 1, spy.plays.last().second, 0.0)
        assertEquals(
            2,
            spy.plays
                .last()
                .first.taps.size,
        )
        d.tapContinue(t0 + 1.1)
        assertEquals("a second Continue only skips", 2, spy.plays.size)
    }

    @Test
    fun `a tap during the birth stops neither it nor its haptics`() {
        val d = driver(birth = 5.0)
        d.start()
        assertEquals(
            2.0,
            spy.plays
                .single()
                .first.hums
                .last()
                .lasts,
            0.0,
        )
        d.tapOutside(t0 + 2)
        d.tapContinue(t0 + 2.1)
        d.tapContinue(t0 + 2.2)
        assertEquals(SetDown(t0), d.ceremony.phase)
        assertEquals(0 to 1, spy.stops to spy.plays.size)
    }

    @Test
    fun `a birth that is lost falls silent, once`() {
        val d = driver(birth = 5.0)
        d.start()
        d.loseBirth(t0 + 2)
        d.loseBirth(t0 + 2.1)
        assertEquals(1, spy.stops)
        assertNull(d.ceremony.timeline.birth)
        d.tapContinue(t0 + 2.5)
        assertEquals(ToItsDay(t0 + 2.5), d.ceremony.phase)
    }

    @Test
    fun `a skipped birth gives its stone at once, in one blow, and Continue follows`() {
        val d = driver(birth = 5.0)
        val now = t0 + 2
        d.start()
        d.skipBirth(now)
        // The player then says that the birth is lost, and a third tap may come: neither changes anything.
        d.loseBirth(now)
        d.skipBirth(now)
        assertEquals(1 to 2, spy.stops to spy.plays.size)
        assertEquals(now, spy.plays.last().second, 0.0)
        assertEquals(
            1,
            spy.plays
                .last()
                .first.taps.size,
        )
        val frame = d.ceremony.frame(now)
        assertNull(frame.birth)
        assertEquals(1f, frame.stoneOpacity, 0f)
        assertTrue(checkNotNull(d.ceremony.endsAt) - now < 0.6)
        d.tapContinue(now)
        assertEquals(ToItsDay(now), d.ceremony.phase)
    }

    @Test
    fun `a birth skipped as the stone falls still lands`() {
        val d = driver(birth = 5.0)
        d.start()
        d.skipBirth(t0 + 0.1)
        assertEquals(SetDown(t0), d.ceremony.phase)
        val (score, begin) = spy.plays.last()
        assertEquals(t0, begin, 0.0)
        assertEquals(d.ceremony.timeline.contact, score.taps.first().at, 0.0)
    }

    @Test
    fun `nothing is skipped where nothing is born, once it is, or after the step is left`() {
        val plain = driver()
        plain.skipBirth(t0 + 0.4)
        val born = driver(birth = 5.0)
        born.skipBirth(t0 + 5.4)
        val left = driver(birth = 5.0)
        left.close()
        left.skipBirth(t0 + 1)
        assertEquals(SetDown(t0), plain.ceremony.phase)
        assertNotNull(born.ceremony.timeline.birth)
        assertNotNull(left.ceremony.timeline.birth)
        assertTrue(spy.plays.isEmpty())
    }

    @Test
    fun `closing stops what plays, and nothing plays after`() {
        val d = driver()
        d.start()
        d.close()
        assertEquals(1, spy.stops)
        d.tapContinue(t0 + 1)
        d.tapOutside(t0 + 1.1)
        d.tick(t0 + 10)
        d.start()
        assertEquals(1, spy.plays.size)
        assertEquals(SetDown(t0), d.ceremony.phase)
    }

    @Test
    fun `a hard moment is felt like any other`() {
        val d = driver(Valence.LOWLIGHT_LARGE)
        d.start()
        d.tapContinue(t0 + 1)
        assertEquals(2, spy.plays.size)
        assertTrue(spy.plays.none { it.first.isEmpty })
    }

    @Test
    fun `a ceremony found again at rest plays nothing until Continue`() {
        driver(phase = Settled).start()
        val d = driver(phase = Paused)
        d.start()
        assertTrue(spy.plays.isEmpty())
        d.tapContinue(t0)
        assertEquals(t0, spy.plays.single().second, 0.0)
    }
}
