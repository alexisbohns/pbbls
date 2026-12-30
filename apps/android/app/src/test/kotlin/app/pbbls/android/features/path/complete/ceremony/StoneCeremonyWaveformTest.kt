package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.StoneBirthFeel.Hum
import app.pbbls.android.core.common.stones.StoneBirthFeel.Tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the motor is told of a score: everything felt is there, when it is seen. */
class StoneCeremonyWaveformTest {
    private fun wave(
        score: StoneBirthFeel,
        elapsed: Double = 0.0,
        hasAmplitude: Boolean = true,
    ) = StoneCeremonyWaveform.of(score, elapsed, hasAmplitude)

    /** The amplitude at [ms]. */
    private fun CeremonyWaveform.at(ms: Long): Int {
        var end = 0L
        return amplitudes[timings.indexOfFirst { step -> (end + step > ms).also { end += step } }]
    }

    private val hum = Hum(at = 0.5, lasts = 1.0, force = listOf(0.4, 0.4), edge = 0.3)

    @Test
    fun `a tap falls at its instant, dry ones shorter than dull ones`() {
        val dry = wave(StoneBirthFeel(listOf(Tap(at = 0.32, force = 1.0, edge = 1.0)), emptyList()))
        assertEquals(listOf(320L, 10L), dry.timings)
        assertEquals(listOf(0, 255), dry.amplitudes)
        val dull = wave(StoneBirthFeel(listOf(Tap(at = 0.32, force = 0.5, edge = 0.0)), emptyList()))
        assertEquals(listOf(320L, 24L), dull.timings)
        assertEquals(listOf(0, 128), dull.amplitudes)
    }

    @Test
    fun `a tap stands out of the hum it falls in, which goes on after it`() {
        val wave = wave(StoneBirthFeel(listOf(Tap(at = 1.0, force = 1.0, edge = 1.0)), listOf(hum)))
        assertEquals(0, wave.at(499))
        assertEquals(102, wave.at(990))
        assertEquals(255, wave.at(1005))
        assertEquals(0, wave.at(1015))
        assertEquals(102, wave.at(1100))
        assertEquals(1500, wave.lasts)
    }

    @Test
    fun `the grain under the tool never cuts the line`() {
        val grain = List(8) { Tap(at = 0.6 + it * 0.08, force = 0.6, edge = 0.75, isGrain = true) }
        assertEquals(wave(StoneBirthFeel(emptyList(), listOf(hum))), wave(StoneBirthFeel(grain, listOf(hum))))
    }

    @Test
    fun `the tool runs low and unevenly, and only stops where it lifts`() {
        val line = Hum(at = 0.0, lasts = 1.0, force = listOf(0.65, 0.65), edge = 0.45, isTool = true)
        val wave = wave(StoneBirthFeel(listOf(Tap(at = 0.5, force = 1.0, edge = 1.0, isEntry = true)), listOf(line)))
        val runs = (0L until 460L step 5).map { wave.at(it) }
        assertTrue("never dots", runs.all { it >= 15 })
        assertTrue("never a phone that rings", runs.max() < 128 && runs.max() > runs.min() * 1.8 && runs.distinct().size > 6)
        assertEquals("the tool lifts", 0, wave.at(485))
        assertEquals(153, wave.at(505))
    }

    @Test
    fun `a late start delays nothing that is still to come`() {
        val score = StoneBirthFeel(listOf(Tap(0.02, 1.0, 1.0), Tap(1.0, 1.0, 1.0)), listOf(hum))
        val late = wave(score, elapsed = 0.1)
        assertEquals("a tap just missed is felt at once", 255, late.at(0))
        assertEquals(255, late.at(905))
        assertEquals(1400, late.lasts)
        val later = wave(score, elapsed = 0.8)
        assertEquals("one long gone is not", 102, later.at(0))
        assertEquals(255, later.at(205))
    }

    @Test
    fun `taps closer than one lasts are both there`() {
        val wave = wave(StoneBirthFeel(listOf(Tap(0.1, 0.5, 0.0), Tap(0.11, 1.0, 1.0)), emptyList()))
        assertEquals(128, wave.at(105))
        assertEquals(255, wave.at(115))
    }

    @Test
    fun `a motor with no strengths is on for a share of the time`() {
        val wave = wave(StoneBirthFeel(emptyList(), listOf(hum)), hasAmplitude = false)
        assertTrue(wave.amplitudes.all { it == 0 || it == 255 })
        val on =
            wave.timings
                .zip(wave.amplitudes)
                .filter { it.second > 0 }
                .sumOf { it.first }
        assertEquals(400.0, on.toDouble(), 20.0)
    }

    @Test
    fun `nothing left to feel is no vibration`() {
        assertTrue(wave(StoneBirthFeel(emptyList(), emptyList())).timings.isEmpty())
        assertTrue(wave(StoneBirthFeel(listOf(Tap(0.1, 1.0, 1.0)), listOf(hum)), elapsed = 2.0).timings.isEmpty())
    }
}
