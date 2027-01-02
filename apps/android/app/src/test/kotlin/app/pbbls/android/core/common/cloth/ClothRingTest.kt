package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.cloth.GoldenCloth.number
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The months of `packages/cloth/golden/ring.json`, and `ring.test.ts`. A number off means the port moved. */
class ClothRingTest {
    @Test
    fun `the nine months are placed as the approved picture does`() {
        assertEquals(9, GoldenCloth.ringMonths.size)
        val wrong =
            GoldenCloth.ringMonths.flatMap { month ->
                val places = ringOf(GoldenCloth.pebbles(month.getValue("pebbles")))
                GoldenCloth.differences(
                    month.getValue("name").toString(),
                    month.getValue("places"),
                    GoldenCloth.json(places.map { mapOf("x" to it.x, "y" to it.y, "width" to it.width) }),
                    GoldenCloth.RING_TOLERANCE,
                )
            }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun `a hundred stones stay apart and inside the ring`() {
        val ring = ringOf(List(100) { RingPebble(day = 1 + (it * 7) % 31, intensity = it % 3 + 1) })
        assertEquals(100, ring.size)
        ring.forEachIndexed { i, a ->
            val out = hypot(a.x - CENTRE, a.y - CENTRE)
            assertTrue(out - a.width / 2 >= 90 - 1e-9)
            assertTrue(out + a.width / 2 <= 168 + 1e-9)
            for (b in ring.take(i)) assertTrue((a.width + b.width) / 2 - hypot(a.x - b.x, a.y - b.y) <= 0.5)
        }
    }

    @Test
    fun `a month without a pebble has no seat`() {
        assertEquals(emptyList<ClothSeat>(), ringOf(emptyList()))
    }

    @Test
    fun `the length of a side is worked out as the engine's script does`() {
        // Math.hypot of Node, to the bit: the JVM's own differs in the last digit of some.
        assertEquals(5.0, scriptHypot(3.0, 4.0), 0.0)
        assertEquals(0.0, scriptHypot(0.0, -0.0), 0.0)
        assertEquals(1.4142135623730951, scriptHypot(1.0, 1.0), 0.0)
    }

    @Test
    fun `a row of people is laid as the engine lays it`() {
        val wrong =
            GoldenCloth.rows.flatMapIndexed { i, asked ->
                val row =
                    ClothRow.of(
                        widths = asked.getValue("widths").let { widths -> numbers(widths) },
                        side = asked.number("side"),
                        gap = asked.number("gap"),
                        end = asked.number("end"),
                        viewport = asked.number("viewport"),
                    )
                val expected = listOf("width", "centres", "scrolls").associateWith(asked::getValue)
                val found = mapOf("width" to row.width, "centres" to row.centres, "scrolls" to row.scrolls)
                GoldenCloth.differences("/$i", GoldenCloth.json(expected), GoldenCloth.json(found))
            }
        assertTrue(GoldenCloth.rows.isNotEmpty())
        assertEquals("", wrong.joinToString("\n"))
    }

    private fun numbers(json: kotlinx.serialization.json.JsonElement) =
        (json as kotlinx.serialization.json.JsonArray).map { it.toString().toDouble() }

    private companion object {
        const val CENTRE = 180.5
    }
}
