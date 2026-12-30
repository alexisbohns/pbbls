package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MARKED = 2

/** iOS's `StoneCeremonyFrameTests`, with its numbers. */
class StoneCeremonyFrameTest {
    private val t = StoneCeremonyTimeline.of(Valence.NEUTRAL_MEDIUM, StoneCeremonyMode.FULL)
    private val born = StoneCeremonyTimeline.of(Valence.HIGHLIGHT_MEDIUM, StoneCeremonyMode.FULL, birth = 8.2)
    private val reach = listOf(2.388f, 2.245f)

    private fun timeline(
        polarity: ValencePolarity,
        quiet: Boolean = false,
        mode: StoneCeremonyMode = StoneCeremonyMode.FULL,
    ) = StoneCeremonyTimeline.of(ValenceSizeGroup.MEDIUM, polarity, quiet, mode)

    private fun times(
        from: Double,
        to: Double,
        step: Double,
    ) = generateSequence(0) { it + 1 }.map { from + it * step }.takeWhile { it <= to }

    private fun isStill(frame: StoneCeremonyFrame) = frame.waves.all { it.alpha == 0f } && frame.sweep == null && frame.sparkAlpha == 0f

    @Test
    fun `the stone is set down`() {
        val first = t.act1(0.0, reach)
        assertEquals(0f, first.stoneOpacity, 0f)
        assertEquals(1.12f, first.stoneScale, 0.0005f)
        assertEquals(1f, first.lift, 0f)
        assertEquals(0f, first.buttonOpacity, 0f)
        val contact = t.act1(0.32, reach)
        assertEquals(1f, contact.stoneOpacity, 0f)
        assertEquals(1f, contact.stoneScale, 0.0005f)
        assertEquals(0f, contact.lift, 0f)
        assertEquals(0.94f, times(0.32, 0.84, 0.005).minOf { t.act1(it, reach).stoneScale }, 0.005f)
    }

    @Test
    fun `the birth runs from the contact, holds on its end, and is over in act 2`() {
        assertEquals(0.0, born.act1(0.0, reach).birth!!, 0.0)
        assertEquals(0.0, born.act1(born.contact, reach).birth!!, 0.0)
        assertEquals(1.0, born.act1(born.contact + 1, reach).birth!!, 0.0005)
        assertEquals(8.2, born.act1(born.pause, reach).birth!!, 0.0)
        assertNull(born.act2(0.0, MARKED).birth)
        assertNull(t.act1(1.0, reach).birth)
    }

    @Test
    fun `nothing is said before the stone is born`() {
        for (time in times(0.0, born.rested, 0.05)) {
            val f = born.act1(time, reach)
            assertEquals(0f, f.nameOpacity + f.karmaOpacity + f.buttonOpacity, 0f)
        }
    }

    @Test
    fun ripple() {
        val start = t.contact + 0.08

        fun waves(at: Double) = t.act1(at, reach).waves
        assertEquals(0.85f, times(start, start + 0.7, 0.0002).maxOf { waves(it)[0].alpha }, 0.005f)
        assertEquals(0f, waves(start - 0.001)[0].alpha, 0f)
        assertTrue(waves(start + 0.049)[0].alpha > 0.5f)
        assertEquals(2, waves(0.5).size)
        assertEquals(0f, waves(start + 0.109)[1].alpha, 0f)
        assertEquals(2.388f, waves(start + 0.71)[0].scale, 0.0005f)
        assertEquals(1, timeline(ValencePolarity.NEUTRAL, quiet = true).act1(0.5, reach).waves.size)
        assertEquals(0, timeline(ValencePolarity.NEUTRAL, mode = StoneCeremonyMode.LOW_POWER).act1(0.1, reach).waves.size)
    }

    @Test
    fun `the pause is still`() {
        val p = t.act1(t.pause, reach)
        assertTrue(p.stoneScale == 1f && p.lift == 0f)
        assertTrue(p.nameOpacity == 1f && p.karmaOpacity == 1f && p.buttonOpacity == 1f && p.textDrop == 1f)
        assertTrue(isStill(p))
        assertEquals(0f, p.dayOpacity.sum() + p.rowOpacity.sum() + p.actionsOpacity + p.supportUnderContinue, 0f)
        assertEquals("an app that was left resumes on the pause", p, t.act1(60.0, reach))
        val high = timeline(ValencePolarity.HIGHLIGHT)
        assertTrue(isStill(high.act1(high.pause, reach)))
        val quiet = timeline(ValencePolarity.LOWLIGHT, quiet = true)
        val q = quiet.act1(quiet.pause, reach)
        assertTrue(q.buttonOpacity == 1f && q.supportUnderContinue == 1f && isStill(q))
    }

    @Test
    fun `the stone goes to its day while the page comes in`() {
        fun at(u: Double) = t.act2(u, MARKED)
        assertEquals(0f, at(0.0).flight, 0f)
        assertEquals(1f, at(0.38).flight, 0f)
        assertEquals(1.04f, times(0.0, 0.375, 0.005).maxOf { at(it).stoneScale }, 0.005f)
        assertTrue(times(0.0, 0.375, 0.005).all { at(it).lift <= 0.7f + 1e-6f })
        assertEquals(1f, at(0.0).textDrop, 0f)
        assertEquals(0f, at(0.456).textDrop, 0f)
        assertTrue(times(0.0, 1.16, 0.01).all { at(it).buttonOpacity == 1f })
        assertEquals(0f, at(0.86).actionsOpacity, 0f)
        assertEquals(1f, at(1.16).actionsOpacity, 0f)
        assertEquals(1f, at(0.38).dayOpacity[2], 0f)
        assertEquals(0f, at(0.37).dayOpacity[2], 0f)
        assertEquals(0f, at(0.43).dayOpacity[1], 0f)
        assertEquals(1f, at(0.73).dayOpacity[1], 0f)
        assertEquals(0f, at(0.60).dayOpacity[6], 0f)
        assertTrue(at(0.611).dayOpacity[6] > 0f)
        assertEquals(0f, at(0.58).rowOpacity[0], 0f)
        assertEquals(6f, at(0.58).rowRise[0], 0f)
        assertEquals(1f, at(0.88).rowOpacity[0], 0f)
        assertEquals(0f, at(0.88).rowRise[0], 0f)
        assertTrue(at(0.60).rowRise[0] < 6f && at(0.60).rowRise[0] > 0f)
        assertEquals(0f, at(0.439).waves[0].alpha, 0f)
        assertTrue(at(0.45).waves[0].alpha > 0f)
        assertNull(at(0.50).sweep)
        assertNotNull(at(0.53).sweep)
        assertTrue(at(0.52).stoneOpacity == 1f && at(0.52).cellStoneOpacity == 0f)
        val high = timeline(ValencePolarity.HIGHLIGHT)
        assertTrue(high.act2(high.landing + 0.566, MARKED).sparkAlpha > 0f)
        val quiet = timeline(ValencePolarity.NEUTRAL, quiet = true)
        assertTrue(quiet.act2(quiet.landing + 0.3, MARKED).let { it.waves.isEmpty() && it.sweep == null })
    }

    @Test
    fun `a quiet pebble always has one support link`() {
        for (mode in StoneCeremonyMode.entries) {
            val quiet = timeline(ValencePolarity.NEUTRAL, quiet = true, mode = mode)
            for (u in times(0.0, quiet.still + 0.1, 0.01)) {
                val f = quiet.act2(u, MARKED)
                assertEquals("$mode at $u", 1f, f.supportUnderContinue + f.actionsOpacity, 0.0005f)
            }
        }
        assertEquals(0f, t.act2(0.0, MARKED).supportUnderContinue, 0f)
    }

    @Test
    fun `the day's stone takes over once all is still`() {
        val before = t.act2(t.still - 0.01, MARKED)
        assertTrue(before.stoneOpacity == 1f && before.cellStoneOpacity == 0f)
        val s = t.settledFrame(MARKED)
        assertTrue(s.stoneOpacity == 0f && s.cellStoneOpacity == 1f && s.flight == 1f && s.textDrop == 0f)
        assertTrue(s.nameOpacity == 1f && s.karmaOpacity == 1f && s.buttonOpacity == 1f && s.actionsOpacity == 1f)
        assertTrue(s.dayOpacity.all { it == 1f } && s.rowOpacity.all { it == 1f } && s.rowRise.all { it == 0f })
        assertTrue(isStill(s) && s.lift == 0f)
        assertEquals(1f, s.stoneScale, 0.0005f)
    }

    @Test
    fun `the calm modes only fade`() {
        for (mode in listOf(StoneCeremonyMode.REDUCED_MOTION, StoneCeremonyMode.LOW_POWER)) {
            val calm = timeline(ValencePolarity.HIGHLIGHT, mode = mode)
            val contact = calm.act1(calm.contact, reach)
            assertTrue(contact.stoneOpacity == 1f && contact.stoneScale == 1f && contact.lift == 0f)
            val pause = calm.act1(calm.pause, reach)
            assertTrue(pause.nameOpacity == 0f && pause.karmaOpacity == 0f && pause.buttonOpacity == 1f)
            for (u in times(0.0, calm.flight, 0.01)) {
                val f = calm.act2(u, MARKED)
                assertTrue(f.flight == 0f && f.stoneScale == 1f && f.textDrop == 0f && isStill(f))
                assertEquals(1f, f.stoneOpacity + f.cellStoneOpacity, 0.0005f)
                assertTrue((f.dayOpacity + f.rowOpacity + f.nameOpacity + f.actionsOpacity).all { it == f.cellStoneOpacity })
            }
            assertEquals(calm.settledFrame(MARKED), calm.act2(calm.flight, MARKED))
        }
    }
}
