package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the hand feels of the golden births, beside `packages/stones/golden/births.json`. A number off means the port moved. */
class StoneBirthFeelTest {
    private val births = StoneBirths(::stoneAsset)

    private class Played(
        val golden: GoldenStones.Birth,
        val clock: StoneBirthClock,
        val feel: StoneBirthFeel,
    )

    private val played =
        GoldenStones.births.map { golden ->
            val stone = stoneFor(golden.input.toStoneInputs(displayed = 50))
            val row = births.row(birthFor(stone.spec.polarity, stone.spec.size, stone.spec.emotions))
            val clock = clockOf(row.course, stone.spec.sign)
            Played(golden, clock, feelOf(row, clock, stone.spec.size))
        }

    @Test
    fun `every birth is felt as the package says`() {
        val wrong =
            played.flatMapIndexed { i, birth ->
                val want = birth.golden.expect.feel
                GoldenStones.differences(
                    "$i",
                    listOf(want.taps, want.hums.map { listOf(it.at, it.lasts, it.edge, it.force) }),
                    listOf(
                        birth.feel.taps.map { listOf(it.at, it.force, it.edge) },
                        birth.feel.hums.map { listOf(it.at, it.lasts, it.edge, it.force) },
                    ),
                )
            }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `it is in order, within the birth, and never two blows in one`() {
        for ((i, birth) in played.withIndex()) {
            birth.feel.taps.zipWithNext { a, b -> assertTrue("birth $i", b.at - a.at >= FEEL_FLOOR - 1e-9) }
            for (tap in birth.feel.taps) {
                assertTrue("birth $i", tap.at > 0 && tap.at <= birth.clock.ends)
                assertTrue("birth $i", tap.force in 0.0..1.0 && tap.edge in 0.0..1.0)
            }
            for (hum in birth.feel.hums) {
                assertTrue("birth $i", hum.lasts > 0 && hum.at + hum.lasts <= birth.clock.ends + 1e-6)
                assertTrue("birth $i", hum.force.all { it in 0.0..1.0 })
            }
        }
    }

    @Test
    fun `no birth is silent, the hard ones no more than the others`() {
        for ((i, birth) in played.withIndex().filter { (_, it) -> it.clock.strokes.isNotEmpty() }) {
            for (stroke in birth.clock.strokes) {
                assertTrue("birth $i", birth.feel.taps.any { kotlin.math.abs(it.at - stroke.at) < FEEL_FLOOR })
            }
            assertEquals("birth $i, one breath", 1, birth.feel.hums.count { it.edge == BREATH_EDGE })
        }
    }
}
