package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `packages/stones/src/glyph-layout.ts`, and the floor of `sign-floor.test.ts` for the placement alone. The engine's
 * numbers are [EngineNumbers].
 */
class SignPlacementTest {
    private val fields = StoneFields(::stoneAsset)

    private val shapes = StoneIntensity.entries.flatMap { size -> StonePolarity.entries.map { fields.of(size, it) } }

    private val drawings = GoldenStones.floorDrawings

    @Test
    fun `a sign keeps the floor on every outline`() {
        assertEquals(0.32, SIGN_FLOOR, 0.0)
        val small =
            listOf(PlacementOptions(), PlacementOptions(margin = 0.3)).flatMap { options ->
                drawings.flatMap { (name, sign) ->
                    shapes.mapIndexedNotNull { i, field ->
                        val s = placeSign(field, sign, options).s
                        if (s < SIGN_FLOOR * 0.99) "$name, shape $i, margin ${options.margin}: $s" else null
                    }
                }
            }
        assertEquals(emptyList<String>(), small)
    }

    @Test
    fun `places the engine's cases`() {
        assertEquals(8, EngineNumbers.cases.size)
        for (case in EngineNumbers.cases) {
            val name = "${case.drawing} on ${case.size} ${case.polarity} (${case.options})"
            val field = fields.of(EngineNumbers.sizeOf(case.size), EngineNumbers.polarityOf(case.polarity))
            val found = numbers(placeSign(field, drawings.getValue(case.drawing), EngineNumbers.options(case.options)))
            assertEquals(name, case.expect.size, found.size)
            case.expect.zip(found).forEachIndexed { i, (a, b) -> assertEquals("$name $i", a, b, GoldenStones.tolerance) }
        }
    }

    /** Every drawing on every outline under each set of options, to the bit. */
    @Test
    fun `places every drawing as the engine does`() {
        assertEquals(7, EngineNumbers.digests.size)
        for ((name, expected) in EngineNumbers.digests) {
            val options = EngineNumbers.options(name)
            val found = drawings.values.flatMap { sign -> shapes.flatMap { numbers(placeSign(it, sign, options)) } }
            assertEquals(name, expected, EngineNumbers.digest(found))
        }
    }

    @Test
    fun `samples a drawing as the engine does`() {
        fun samples(
            name: String,
            n: Int,
        ) = samplesOf(drawings.getValue(name), n)

        fun points(vararg xy: Int) = List(xy.size / 2) { Pt(xy[2 * it].toDouble(), xy[2 * it + 1].toDouble()) }

        assertEquals(points(0, 0, 160, 0, 160, 160, 0, 160, 0, 0), samples("square", 4))
        assertEquals(points(0, 0, 80, 144, 160, 0, 0, 0), samples("peak", 4))
        assertEquals(points(0, 0, 160, 160, 160, 0, 0, 160), samples("cross", 4))
        assertEquals(listOf(3, 4), EngineNumbers.samples.map { it.n })
        for (engine in EngineNumbers.samples) {
            val found = samples("face", engine.n)
            assertEquals("every ${engine.n}", engine.count, found.size)
            assertEquals("every ${engine.n}", engine.digest, EngineNumbers.digest(found.flatMap { listOf(it.x, it.y) }))
        }
    }

    @Test
    fun `moves a point of the drawing onto the stone`() {
        val field = fields.of(StoneIntensity.MEDIUM, StonePolarity.NEUTRAL)
        val placement = placeSign(field, drawings.getValue("face"), PlacementOptions())
        assertEquals(2, EngineNumbers.moved.size)
        for (point in EngineNumbers.moved) {
            val (x, y) = point.from
            val moved = placedPoint(placement, Pt(x, y))
            assertEquals(point.to, listOf(moved.x, moved.y))
        }
    }

    @Test
    fun `packs points two per row, the last one padded far outside`() {
        val rows = pairRows(listOf(Pt(1.0, 2.0), Pt(3.0, 4.0), Pt(5.0, 6.0)))
        assertEquals(listOf(listOf(1.0, 2.0, 3.0, 4.0), listOf(5.0, 6.0, 9.0, 9.0)), rows.map { it.toList() })
        assertTrue(pairRows(emptyList()).isEmpty())
    }

    private fun numbers(placed: Placement) = placed.run { listOf(c.x, c.y, s, half, mx, my, ex, ey) }
}
