package app.pbbls.android.core.common.cloth

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI

/** `packages/cloth/src/outline.test.ts`. */
class ClothOutlineTest {
    private class Table(
        table: FloatArray,
    ) {
        val radius = column(table, 0)
        val slope = column(table, 1)
        val arc = column(table, 2)
        val core = column(table, 3)

        private fun column(
            table: FloatArray,
            n: Int,
        ) = FloatArray(table.size / 4) { table[it * 4 + n] }
    }

    private fun read(
        shape: PatchShape,
        scalloped: Boolean = false,
    ) = Table(outlineTable(shape, 60.0, scalloped))

    @Test
    fun `the edge of every patch closes on itself`() {
        for (shape in PatchShape.entries) {
            for (scalloped in listOf(false, true)) {
                assertEquals(1441 * 4, outlineTable(shape, 60.0, scalloped).size)
                val table = read(shape, scalloped)
                assertEquals(table.radius[0], table.radius[END], 5e-5f)
                assertEquals(table.slope[0], table.slope[END], 5e-5f)
                assertEquals(table.core[0], table.core[END], 5e-5f)
            }
        }
    }

    @Test
    fun `the way round is measured in points`() {
        val table = read(PatchShape.ROUND)
        for (i in listOf(RIGHT, BOTTOM, TOP)) {
            assertEquals(0.97f, table.radius[i], 5e-7f)
            assertEquals(1f, table.slope[i], 0f)
        }
        assertEquals(0f, table.arc[0], 0f)
        assertEquals((2 * PI * 0.97 * 60).toFloat(), table.arc[END], 0.005f)
    }

    @Test
    fun `each shape is cut to its shape`() {
        // Distances from the centre to the right, the bottom, the left and the top.
        val expected =
            mapOf(
                PatchShape.PEBBLE to listOf(0.98f, 0.9114f, 0.98f, 0.9114f),
                PatchShape.PENTAGON to listOf(0.9434f, 0.8976f, 0.9434f, 1.0417f),
                PatchShape.HEXAGON to listOf(0.9732f, 0.8975f, 0.9732f, 0.8975f),
                PatchShape.SHIELD to listOf(0.8768f, 1.0112f, 0.8768f, 0.8568f),
            )
        for ((shape, distances) in expected) {
            val radius = read(shape).radius
            listOf(RIGHT, BOTTOM, LEFT, TOP).forEachIndexed { i, at -> assertEquals("$shape", distances[i], radius[at], 5e-4f) }
        }
    }

    @Test
    fun `the edge leans where it does not face the centre`() {
        val slope = read(PatchShape.HEXAGON).slope
        assertEquals(1f, slope[BOTTOM], 5e-5f)
        assertEquals(0.9704f, slope[BOTTOM + 80], 5e-5f)
    }

    @Test
    fun `the scallop is added to the radius and never to the core`() {
        val plain = read(PatchShape.ROUND)
        val scalloped = read(PatchShape.ROUND, scalloped = true)
        assertArrayEquals(plain.core, plain.radius, 0f)
        assertArrayEquals(plain.core, scalloped.core, 0f)
        assertArrayEquals(plain.arc, scalloped.arc, 0f)
        assertArrayEquals(plain.slope, scalloped.slope, 0f)
        // A lobe stands at the top, and an even number of them goes round.
        assertEquals(0.97f * 1.015f, scalloped.radius[TOP], 5e-6f)
        val all = scalloped.radius
        val notches = (1 until END).count { all[it] < all[it - 1] && all[it] <= all[it + 1] }
        assertEquals(16, notches)
    }

    private companion object {
        /** The directions of the table, y down: 0 is to the right. */
        const val RIGHT = 0
        const val BOTTOM = 360
        const val LEFT = 720
        const val TOP = 1080
        const val END = 1440
    }
}
