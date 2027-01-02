package app.pbbls.android.features.path.wrap.intro

import app.pbbls.android.features.path.wrap.month.cover.CoverSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

/** iOS `IntroScoreCoverTests` (#1241 §Choreography, the cover). */
class IntroScoreCoverTest {
    private fun stone(
        turn: Double,
        intensity: Int = 2,
        isSeen: Boolean = true,
    ) = IntroCoverStone(turn, intensity, isSeen)

    private fun List<IntroBeat>.of(key: IntroKey) = first { it.key == key }

    @Test
    fun `the name, the stones round the ring whatever the order given, the sand after them, then the band`() {
        val beats = IntroScore.cover(listOf(stone(0.9), stone(0.1), stone(0.5)), band = true)
        assertEquals(
            listOf(
                IntroKey.Kicker,
                IntroKey.MonthName,
                IntroKey.Year,
                IntroKey.Sand,
                IntroKey.Stone(1),
                IntroKey.Stone(2),
                IntroKey.Stone(0),
                IntroKey.Band,
            ),
            beats.map { it.key },
        )
        val sand = beats.of(IntroKey.Sand)
        assertEquals(0.4, sand.at, 0.0)
        assertEquals(CoverSweep.landing(1.0) + CoverSweep.RISE, sand.duration, 0.0)
        assertNull(sand.tick)
        assertEquals(IntroTick.light, beats.of(IntroKey.MonthName).tick)
        assertEquals(0.4, beats.of(IntroKey.Stone(1)).at, 1e-12)
        val band = beats.last()
        assertEquals(sand.at + sand.duration + 0.1, band.at, 1e-12)
        assertEquals(IntroTick.knot, band.tick)
        assertEquals(band.at + IntroMotion.RISE, IntroScore.duration(beats), 1e-12)
    }

    @Test
    fun `a whole turn of stones takes 1,4 s from the first`() {
        assertEquals(1.4, IntroScore.LANDING_SPAN, 0.0)
        // Half a turn on from the first, half the time.
        assertEquals(0.7, CoverSweep.landing(0.55), 1e-9)
    }

    @Test
    fun `every stone has landed before the sand shows at its place`() {
        listOf(listOf(0.5), listOf(1.0), listOf(0.0, 1.0), listOf(0.03, 0.2, 0.21, 0.6, 0.97), listOf(0.7, 0.72, 0.9, 1.0))
            .forEach { turns ->
                val beats = IntroScore.cover(turns.map { stone(it) }, band = false)
                val origin = CoverSweep.origin(turns)
                turns.forEachIndexed { rank, turn ->
                    val at = beats.of(IntroKey.Stone(rank)).at
                    assertTrue("$turns: $turn", CoverSweep.shown(min(turn - origin, 1.0), at - IntroScore.SAND_AT) < 1e-9)
                }
            }
    }

    @Test
    fun `the sand shows soon after the first stone`() {
        val elapsed = IntroScore.LANDING_AT + 0.4 - IntroScore.SAND_AT
        assertTrue((0..100).maxOf { CoverSweep.shown(it / 100.0, elapsed) } > 0.25)
    }

    @Test
    fun `the sand is done with the last stone of a full month, or it would have the eye again`() {
        val beats = IntroScore.cover((1..31).map { stone(it / 32.0) }, band = false)
        val last = beats.filter { it.key != IntroKey.Sand }.maxOf { it.at }
        assertTrue(IntroScore.SAND_AT + IntroScore.SAND_SPAN - last < 0.4)
    }

    @Test
    fun `without people there is no band, and the score ends with the sand`() {
        listOf(0.2, 1.0).forEach { turn ->
            val beats = IntroScore.cover(listOf(stone(turn)), band = false)
            assertFalse(beats.any { it.key == IntroKey.Band })
            assertEquals(IntroScore.SAND_AT + IntroScore.SAND_SPAN, IntroScore.duration(beats), 1e-12)
        }
    }

    @Test
    fun `a stone ticks by its intensity, and two that land together tick once, as firm as the firmer`() {
        val apart = IntroScore.cover(listOf(stone(0.1, 1), stone(0.5, 3)), band = false)
        assertEquals(listOf(IntroTick.light, IntroTick.seal(1), IntroTick.seal(3)), apart.mapNotNull { it.tick })
        val together = IntroScore.cover(listOf(stone(0.1, 2), stone(0.5, 1), stone(0.501, 3)), band = false)
        assertEquals(listOf(IntroTick.light, IntroTick.seal(2), IntroTick.seal(3)), together.mapNotNull { it.tick })
    }

    @Test
    fun `a stone the phone cannot show yet keeps its place and does not tick`() {
        val beats = IntroScore.cover(listOf(stone(0.5, isSeen = false)), band = false)
        assertNull(beats.of(IntroKey.Stone(0)).tick)
    }
}
