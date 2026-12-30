package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.StoneBirthFeel.Hum
import app.pbbls.android.core.common.stones.StoneBirthFeel.Tap
import app.pbbls.android.features.path.complete.ceremony.CeremonyTick.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The train of small blows a score becomes: a line stays a line, and everything felt is at its instant. */
class StoneCeremonyTicksTest {
    /** As on a Pixel 8. */
    private fun lasts(kind: Kind) =
        when (kind) {
            Kind.GRAIN -> 0.012
            Kind.SMALL -> 0.005
            Kind.FULL -> 0.026
        }

    private fun ticks(
        score: StoneBirthFeel,
        elapsed: Double = 0.0,
    ) = StoneCeremonyTicks.of(score, elapsed, ::lasts)

    private val line = Hum(at = 0.5, lasts = 1.0, force = listOf(0.6, 0.6), edge = 0.45, isTool = true)

    @Test
    fun `a line has no hole, and is never even`() {
        val grain = List(8) { Tap(at = 0.6 + it * 0.08, force = 0.6, edge = 0.75, isGrain = true) }
        val ticks = ticks(StoneBirthFeel(grain, listOf(line)))
        assertTrue(ticks.all { it.kind == Kind.GRAIN && it.force in 0.6 * 0.35..0.6 * 0.85 })
        ticks.zipWithNext { a, b -> assertEquals(a.at + 0.012, b.at, 1e-9) }
        assertTrue(ticks.map { it.force }.distinct().size > 40)
    }

    @Test
    fun `a blow falls at its instant, in the place of the grains there`() {
        val taps = listOf(Tap(0.2, 0.4, 1.0), Tap(1.0, 1.0, 1.0), Tap(1.2, 1.0, 1.0, isEntry = true))
        val ticks = ticks(StoneBirthFeel(taps, listOf(line)))
        assertEquals(listOf(Kind.SMALL, Kind.FULL, Kind.FULL), ticks.filter { it.kind != Kind.GRAIN }.map { it.kind })
        assertEquals(listOf(0.4, 1.0, 0.6), ticks.filter { it.kind != Kind.GRAIN }.map { it.force })
        for ((tap, tick) in taps.zip(ticks.filter { it.kind != Kind.GRAIN })) assertEquals(tap.at, tick.at, 0.012)
        ticks.zipWithNext { a, b -> assertTrue("one at a time", b.at >= a.at + lasts(a.kind) - 1e-9) }
    }

    @Test
    fun `a late start delays nothing, and gives the blow just missed`() {
        val ticks = ticks(StoneBirthFeel(listOf(Tap(0.02, 1.0, 1.0), Tap(1.0, 1.0, 1.0)), emptyList()), elapsed = 0.1)
        assertEquals(listOf(0.1, 1.0), ticks.map { it.at })
        assertEquals(1, ticks(StoneBirthFeel(listOf(Tap(0.02, 1.0, 1.0), Tap(1.0, 1.0, 1.0)), emptyList()), elapsed = 0.5).size)
    }

    @Test
    fun `nothing left to feel is no tick`() {
        assertTrue(ticks(StoneBirthFeel(emptyList(), emptyList())).isEmpty())
        assertTrue(ticks(StoneBirthFeel(listOf(Tap(0.1, 1.0, 1.0)), listOf(line)), elapsed = 2.0).isEmpty())
    }
}
