package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The births of `packages/stones/golden/births.json`. A number off means the port moved, never the number. */
class StoneBirthsTest {
    private val births = StoneBirths(::stoneAsset)

    private fun birthOf(stone: EngineStone) = birthFor(stone.spec.polarity, stone.spec.size, stone.spec.emotions)

    private fun clockOf(stone: EngineStone) = clockOf(births.row(birthOf(stone)).course, stone.spec.sign)

    @Test
    fun `every birth matches the golden ones`() {
        assertEquals(30, GoldenStones.births.size)
        val wrong =
            GoldenStones.births.flatMapIndexed { i, golden ->
                val stone = stoneFor(golden.input.toStoneInputs(displayed = 50))
                assertEquals("birth $i", golden.expect.material, stone.material.id)
                assertEquals("birth $i", golden.expect.birth, birthOf(stone).id)
                val clock = clockOf(stone)
                val want = golden.expect.clock
                GoldenStones.differences(
                    "$i",
                    listOf(want.begins, want.closes, want.ends, want.soft, want.shocks, want.strokes.map { it.take(2) }, want.pressure),
                    listOf(
                        clock.begins,
                        clock.closes,
                        clock.ends,
                        clock.soft,
                        clock.shocks,
                        clock.strokes.map { listOf(it.at, it.lasts) },
                        clock.pressure,
                    ),
                )
            }
        assertEquals(emptyList<String>(), wrong)
        assertEquals(
            23,
            GoldenStones.births
                .take(23)
                .distinctBy { it.expect.material to it.expect.birth }
                .size,
        )
    }

    @Test
    fun `a film goes forward, from a bare stone to the stone at rest`() {
        for ((i, golden) in GoldenStones.births.withIndex()) {
            val stone = stoneFor(golden.input.toStoneInputs(displayed = 50))
            val clock = clockOf(stone)
            val at = filmOf(births.row(birthOf(stone)), clock)
            val images = List(201) { at(clock.ends * it / 200) }
            assertEquals("birth $i", 0.0, images.first().progress, 0.0)
            if (stone.spec.sign != null) {
                assertEquals("birth $i", 0.0, images.first().cut, 0.0)
                assertEquals("birth $i, once cut", 1.0, at(clock.closes).cut, 0.0)
            }
            images.zipWithNext { a, b -> assertTrue("birth $i", b.progress >= a.progress && b.cut >= a.cut) }
            with(at(clock.ends + 5)) {
                assertEquals(1.0, progress, 0.0)
                assertEquals(1.0, cut, 0.0)
                assertEquals(0f to 0f, lean)
            }
        }
    }
}
