package app.pbbls.android.core.common.stones

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of `packages/stones/src/sign.test.ts`. The keys written out are the ones the engine gives. */
class StoneSignTest {
    private fun one(
        d: String,
        width: Double = 6.0,
    ) = signFrom(listOf(SignStroke(d, width)))

    private fun segments(sign: StoneSign?) = sign?.let { signSegments(it).segments.size / 4 } ?: 0

    private fun reach(sign: StoneSign?) = sign?.let { maxOf(it.width, it.height) } ?: 0.0

    /** Lines up and down, [n] points from left to right. */
    private fun zigzag(
        n: Int,
        tall: Int,
    ) = "M0 0" + (0 until n).joinToString("") { "L${it * 160.0 / n} ${(it and 1) * tall}" }

    @Test
    fun `reads the same shape however it is written`() {
        val square = one("M10,10 L60,10 L60,60 L10,60 Z")!!.key
        assertEquals(square, one("m10 10 50 0 0 50-50 0z")?.key)
        assertEquals(square, one("M10 10H60V60H10V10")?.key)
        assertEquals(square, one("M1e1,1.0E+1 h.5e2 v50 h-50 z")?.key)
        assertEquals("the box it was drawn in does not matter", square, one("M1,1 L6,1 L6,6 L1,6 Z", 1.0)?.key)
    }

    @Test
    fun `follows curves, their short forms and arcs`() {
        assertEquals(one("M0 0C0 30 50 30 50 0C50-30 100-30 100 0")!!.key, one("M0 0C0 30 50 30 50 0S100-30 100 0")?.key)
        assertEquals(one("M0 0Q25 40 50 0Q75-40 100 0")!!.key, one("M0 0Q25 40 50 0T100 0")?.key)
        val circle = one("M0 50A50 50 0 1 1 100 50A50 50 0 1 1 0 50z")!!.strokes.single()
        for (i in circle.indices step 2) assertEquals(80.0, hypot(circle[i] - 80, circle[i + 1] - 80), 0.05)
        assertEquals("flags glued to what follows", one("M0 50A50 50 0 0 1 100 50")!!.key, one("M0 50a50 50 0 01100 0")?.key)
    }

    @Test
    fun `gives no sign for what cannot be read`() {
        assertNull(signFrom(emptyList()))
        val unreadable =
            listOf("", "hello", "M", "M10,10", "M NaN NaN L 1 1", "M0 0 L1e300 5", "10 10 L 20 20", "M0 0L${"1".repeat(300_000)} 5")
        for (d in unreadable) assertNull(d.take(20), one(d))
    }

    @Test
    fun `keeps what comes before a mistake, as the engine does`() {
        val corner = "eb0181dbeae97ad8"
        val line = "a35c425b656c3bba"
        val keys =
            mapOf(
                "M0 0 L50 0 L50 50" to corner,
                "M0 0 L50 0 L50 50 L oops" to corner,
                "M0 0L50 0L50 50L60" to corner,
                "M0 0L50 0L50 50R9 9L80 80" to corner,
                // Digits of other scripts are no numbers. Android's `\d` takes them.
                "M0 0L50 0L50 50L\u0663 9" to corner,
                "M0 0L50 0L50 50Z9 9L80 80" to "bbb2848b58b96357",
                "M0 0L50 0..5 7" to "7ccd9e1e0f9ef884",
                // Flags that are not flags leave a letter, a sign or a dot where a number should be.
                "M0 0L50 0a5 5 0 1e5 9 9" to line,
                "M0 0L50 0a5 5 0 -1 9 9" to line,
                "M0 0L50 0a5 5 0 1.5 9 9" to line,
                "M0 0L50 0A0 5 0 0 1 80 80" to "3ee0eda2cec8241c",
                "M0 0Q1e6 0 50 50T-1e6 9" to "2090519b0a53618a",
                "M0 0L-0 50L0 50L0 0" to "dfe7371b613258eb",
            )
        for ((d, key) in keys) assertEquals(d, key, one(d)?.key)
    }

    @Test
    fun `a width that is not one counts as the pen's`() {
        fun touch(width: Double) = signFrom(listOf(SignStroke("M0 0L50 0", 1.0), SignStroke("M20 20l5 0", width)))?.key
        for (width in listOf(6.0, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 1e7)) {
            assertEquals("$width", "2e3c36daa93fb061", touch(width))
        }
        assertEquals("d7b2856085494d8e", touch(12.0))
    }

    @Test
    fun `reads the start of a drawing too long to be read`() {
        assertEquals("24d8c7d5655a60be", one("M0 0L9 9".repeat(1_000_000))?.key)
        assertEquals("ae1bde374329de4d", one("M0 0" + "C0 900 900 0 900 900S0 0 0 0".repeat(20_000))?.key)
        assertEquals("959541b5e2282688", one("M0 0" + "a50 20 30 1 1 9 9".repeat(20_000))?.key)
        val many = signFrom(List(200_000) { SignStroke("M${it % 100} ${it % 77}l5 5", 6.0) })
        assertEquals("63b561035a90a3cb", many?.key)
        assertTrue(segments(many) <= MAX_SEGMENTS)
    }

    @Test
    fun `takes segments from what is dense and leaves a simple stroke whole`() {
        val sign =
            signFrom(
                listOf("M0 0H160V160H0Z", zigzag(1000, 60), "M40 120L90 150L140 120").map { SignStroke(it, 6.0) },
            )!!
        assertArrayEquals(doubleArrayOf(0.0, 0.0, 160.0, 0.0, 160.0, 160.0, 0.0, 160.0, 0.0, 0.0), sign.strokes[0], 0.0)
        assertArrayEquals(doubleArrayOf(40.0, 120.0, 90.0, 150.0, 140.0, 120.0), sign.strokes[2], 0.0)
        assertEquals(MAX_SEGMENTS, segments(sign))
    }

    @Test
    fun `thins many equal strokes alike`() {
        val sign = signFrom(List(150) { SignStroke("M$it 0l1 60l1 -60l1 60l1 -60l1 60", 1.0) })!!
        assertEquals(150, sign.strokes.size)
        assertEquals(MAX_SEGMENTS, segments(sign))
        assertTrue(sign.strokes.all { it.size / 2 > 2 })
    }

    @Test
    fun `keeps the drawing's extent when there are more strokes than segments`() {
        val rain = List(2000) { SignStroke("M${4 * (it % 50)} ${5 * (it / 50)}l1 3", 1.0) }
        val sign = signFrom(listOf(SignStroke("M0 0H200V200H0Z", 1.0)) + rain)!!
        assertEquals(10, sign.strokes[0].size)
        assertTrue(segments(sign) in 560..MAX_SEGMENTS)
        assertEquals(160.0, reach(sign), 0.0)
    }

    @Test
    fun `keeps the dots of a dense drawing round, and turns many dots into points`() {
        val sign = signFrom(listOf(SignStroke(zigzag(1000, 60), 6.0), SignStroke("M80 100l0 0", 6.0)))!!
        assertEquals(14 * 2, sign.strokes[1].size)
        assertEquals(MAX_SEGMENTS, segments(sign))
        val dots = List(300) { SignStroke("M${it % 20 * 10} ${it / 20 * 10} l0 0", 6.0) }
        assertEquals(300, segments(signFrom(dots)))
    }

    @Test
    fun `makes a dot of a touch of the pen, alone or among lines`() {
        val face = signFrom(GoldenStones.drawings.getValue("face"))!!
        assertEquals(listOf(14, 14), face.strokes.subList(1, 3).map { it.size / 2 })
        assertEquals("only the mouth has ends", 2, face.ends.size)
        val dot = signFrom(GoldenStones.drawings.getValue("dot"))!!
        assertTrue(reach(dot) / 2 / dot.half < 0.1)
        assertTrue(segments(one("M0 0l1e-9 0", 1e-300)) > 0)
    }

    @Test
    fun `never gives a number that is not one`() {
        val sizes = listOf("0", "1e-300", "1e-9", ".5", "3", "10", "1e5", "-7", "1e6")

        fun pick(n: Int) = sizes[n % sizes.size]
        for (i in 0 until 6000) {
            fun n(k: Int) = pick(i / listOf(1, 7, 49, 343)[k % 4] + k)
            val d =
                "M${n(1)} ${n(2)}a${pick(i)} ${pick(i / 9)} ${n(3)} ${i and 1} ${i shr 1 and 1} " +
                    "${pick(i / 81)} ${pick(i / 729)}L${n(4)} ${n(5)}"
            val sign = one(d, if (i % 3 != 0) 6.0 else 1e-300) ?: continue
            val cut = signSegments(sign)
            assertTrue(d, (cut.segments + cut.pens).all(Float::isFinite))
            val measures = listOf(sign.mx, sign.my, sign.half, sign.width, sign.height, sign.density)
            assertTrue(d, (measures + sign.ends.flatMap { listOf(it.x, it.y) }).all(Double::isFinite))
        }
    }

    @Test
    fun `segments are in half drawings, y up, with how far along they lie`() {
        val cut = signSegments(one("M0 0H100V50")!!)
        // 160 then 80 long, cut every 9.
        assertEquals((18 + 9) * 4, cut.segments.size)
        assertArrayEquals(floatArrayOf(-1f, 0.5f), cut.segments.copyOf(2), 1e-6f)
        assertArrayEquals(floatArrayOf(1f, -0.5f), cut.segments.takeLast(2).toFloatArray(), 1e-6f)
        assertEquals(0f, cut.pens[0], 0f)
        assertEquals(2 / 3f, cut.pens[18 * 4], 1e-6f)
        assertEquals(1f, cut.pens[cut.pens.size - 3], 1e-6f)
    }

    @Test
    fun `the tool goes in square and wide, and comes out in a point`() {
        val pens = signSegments(one("M0 0H100V50")!!).pens
        assertTrue(pens[2] < -1.5f)
        assertEquals(1, pens.count { it < 0 })
        assertTrue(pens.last() < 0.4f)
        assertEquals(0, signSegments(one("M0 0H100V100H0Z")!!).pens.count { it < 0 })
    }

    @Test
    fun `the key is the drawing's content`() {
        assertEquals(
            28,
            GoldenStones.drawings.values
                .mapNotNull { signFrom(it)?.key }
                .toSet()
                .size,
        )
        assertNotEquals(one("M0 0L50 0")?.key, one("M0 0L0 50")?.key)
    }
}
