package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.Paused
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.SetDown
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.Settled
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPhase.ToItsDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS's `StoneCeremonyTests`, with its numbers. */
class StoneCeremonyTest {
    private val t0 = 1_000.0
    private val reach = listOf(2.388f, 2.245f)
    private val timeline = StoneCeremonyTimeline.of(Valence.NEUTRAL_MEDIUM, StoneCeremonyMode.FULL)
    private val ceremony = StoneCeremony(timeline, markedDay = 2, heroReach = reach, phase = SetDown(t0))
    private val birth = ceremony.copy(timeline = StoneCeremonyTimeline.of(Valence.NEUTRAL_MEDIUM, StoneCeremonyMode.FULL, birth = 6.0))

    @Test
    fun `before the contact Continue only skips`() {
        assertEquals(Paused, ceremony.tappedContinue(t0 + 0.1).phase)
    }

    @Test
    fun `a tap outside goes to the pause, then to the end`() {
        val paused = ceremony.tappedOutside(t0 + 0.5)
        assertEquals(Paused, paused.phase)
        assertEquals(timeline.act1(timeline.pause, reach), paused.frame(t0 + 0.5))
        assertEquals(paused, paused.tappedOutside(t0 + 1))
        val flying = ceremony.tappedContinue(t0 + 1)
        assertEquals(Settled, flying.tappedOutside(t0 + 1.2).phase)
    }

    @Test
    fun `Continue starts act 2 once the stone is down`() {
        val early = ceremony.tappedContinue(t0 + 1)
        assertEquals(ToItsDay(t0 + 1), early.phase)
        assertEquals(timeline.act2(0.0, 2), early.frame(t0 + 1))
        assertEquals(ToItsDay(t0 + 3), ceremony.tappedOutside(t0 + 0.5).tappedContinue(t0 + 3).phase)
    }

    @Test
    fun `a second tap on Continue lands the stone, and never starts act 2 again`() {
        assertEquals(Settled, ceremony.tappedContinue(t0 + 2).tappedContinue(t0 + 2.1).phase)
    }

    @Test
    fun ticks() {
        assertEquals(ceremony, ceremony.ticked(t0 + 1.3))
        assertEquals(Paused, ceremony.ticked(t0 + 1.41).phase)
        val flying = ceremony.tappedContinue(t0 + 10)
        assertEquals(flying, flying.ticked(t0 + 11.17))
        assertEquals(Settled, flying.ticked(t0 + 11.47).phase)
        val paused = ceremony.tappedOutside(t0)
        assertEquals(paused, paused.ticked(Double.MAX_VALUE))
    }

    @Test
    fun `richer input waits for the page`() {
        assertFalse(ceremony.acceptsRicherInput(t0 + 5))
        assertFalse(ceremony.tappedOutside(t0).acceptsRicherInput(t0 + 5))
        val flying = ceremony.tappedContinue(t0 + 10)
        assertFalse(flying.acceptsRicherInput(t0 + 11))
        assertTrue(flying.acceptsRicherInput(t0 + 11.2))
        assertTrue(flying.tappedOutside(t0 + 10.5).acceptsRicherInput(t0 + 10.5))
    }

    @Test
    fun `the clock stops at each rest`() {
        assertEquals(t0 + timeline.pause, ceremony.endsAt!!, 0.0)
        val flying = ceremony.tappedContinue(t0 + 10)
        assertEquals(t0 + 10 + timeline.still, flying.endsAt!!, 0.0)
        assertTrue(ceremony.isRunning && flying.isRunning)
        assertNull(ceremony.tappedOutside(t0).endsAt)
        assertFalse(flying.tappedOutside(t0 + 10.1).isRunning)
    }

    @Test
    fun `no tap spoils a birth, and Continue comes after it`() {
        for (seconds in listOf(0.1, 1.0, 3.0, 6.3)) {
            assertEquals(birth, birth.tappedOutside(t0 + seconds))
            assertEquals(birth, birth.tappedContinue(t0 + seconds))
        }
        assertEquals(ToItsDay(t0 + 6.33), birth.tappedContinue(t0 + 6.33).phase)
    }

    @Test
    fun `when a birth is lost on the way the words come from there`() {
        val now = t0 + 4
        val lost = birth.withBirthLost(now)
        assertNull(lost.timeline.birth)
        with(lost.frame(now)) {
            assertNull(birth)
            assertEquals(0f, nameOpacity, 0f)
            assertEquals(1f, stoneOpacity, 0f)
        }
        assertEquals(timeline.pause - timeline.rested, lost.endsAt!! - now, 1e-6)
    }

    @Test
    fun `a birth lost as the stone falls leaves the fall alone`() {
        assertEquals(ceremony, birth.withBirthLost(t0 + 0.1))
    }

    @Test
    fun `a birth that is over is not lost`() {
        assertEquals(birth, birth.withBirthLost(t0 + 6.4))
    }
}
