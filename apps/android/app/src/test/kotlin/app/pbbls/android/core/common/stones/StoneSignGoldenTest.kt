package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The signs of `packages/stones/golden/stones.json`. A number off means the port moved, never the number. */
class StoneSignGoldenTest {
    @Test
    fun `every reference drawing gives the engine's sign`() {
        assertEquals(GoldenStones.drawings.keys, GoldenStones.signs.keys)
        assertEquals(28, GoldenStones.signs.size)
        for ((name, expected) in GoldenStones.signs) {
            val sign = signFrom(GoldenStones.drawings.getValue(name))
            assertNotNull(name, sign)
            sign!!
            assertEquals("$name key", expected.key, sign.key)
            assertEquals("$name segments", expected.segments, signSegments(sign).segments.size / 4)
            assertEquals("$name strokes", expected.strokes, sign.strokes.size)
            assertNumbers("$name box", expected.box, listOf(sign.mx, sign.my, sign.half, sign.width, sign.height))
            assertEquals("$name density", expected.density, sign.density, GoldenStones.tolerance)
            assertEquals("$name ends", expected.ends, sign.ends.size)
        }
    }

    @Test
    fun `the small drawings agree point by point`() {
        val small = GoldenStones.signs.filterValues { it.points != null }
        assertEquals(setOf("dot", "dash", "face", "commands", "dotted"), small.keys)
        for ((name, expected) in small) {
            val strokes = signFrom(GoldenStones.drawings.getValue(name))!!.strokes
            expected.points!!.zip(strokes).forEachIndexed { i, (points, stroke) ->
                assertNumbers("$name stroke $i", points.flatten(), stroke.toList())
            }
        }
    }

    private fun assertNumbers(
        what: String,
        expected: List<Double>,
        found: List<Double>,
    ) {
        assertEquals("$what size", expected.size, found.size)
        expected.zip(found).forEachIndexed { i, (a, b) -> assertEquals("$what $i", a, b, GoldenStones.tolerance) }
    }
}
