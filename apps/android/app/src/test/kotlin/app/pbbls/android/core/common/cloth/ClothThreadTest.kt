package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.stones.MAX_SEGMENTS
import app.pbbls.android.core.common.stones.SignStroke
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** `packages/cloth/src/thread.test.ts`, and the thread tables of `plans.json`. */
class ClothThreadTest {
    private val hard = GoldenCloth.drawings("hard")
    private val mara = checkNotNull(GoldenCloth.drawings("people").getValue("mara"))

    private fun line(length: Int) = listOf(SignStroke("M10,100 L${10 + length},100", 6.0))

    private fun widest(thread: ClothThread): Float {
        val xs = thread.ends.filterIndexed { i, _ -> i % 2 == 0 }
        return xs.max() - xs.min()
    }

    @Test
    fun `a drawing fits its room and a tiny one stays small`() {
        assertEquals(54f, widest(threadOf(line(200), 54.0)!!), 0.005f)
        // 45 / 90 of the room.
        assertEquals(27f, widest(threadOf(line(45), 54.0)!!), 0.005f)
    }

    @Test
    fun `a drawing is centred and keeps y down`() {
        val thread = threadOf(listOf(SignStroke("M0,0 L200,0 L200,100", 6.0)), 160.0)!!
        assertEquals(2, thread.count)
        assertArrayEquals(floatArrayOf(-80f, -40f, 80f, -40f, 80f, -40f, 80f, 40f), thread.ends, 0f)
        assertArrayEquals(floatArrayOf(0f, 240f, 0f, 0f, 160f, 240f, 0f, 0f), thread.along, 0f)
    }

    @Test
    fun `an empty or broken drawing is left out`() {
        val nothing = listOf(null, emptyList(), listOf(SignStroke("", 6.0)), listOf(SignStroke("M nonsense", 6.0)))
        for (strokes in nothing) assertNull(threadOf(strokes, 54.0))
    }

    @Test
    fun `a dot stays one knot`() {
        val thread = threadOf(hard.getValue("point"), 54.0)!!
        assertTrue(thread.count > 0)
        assertTrue((thread.ends + thread.along).all { it.isFinite() })
        assertTrue(thread.ends.maxOf { abs(it) } < threadRadius(54.0))
    }

    @Test
    fun `each stroke starts again at zero`() {
        val thread = threadOf(mara, 54.0)!!
        val starts = (0 until thread.count).count { thread.along[it * 4] == 0f }
        assertEquals(mara.sumOf { stroke -> stroke.d.count { it == 'M' || it == 'm' } }, starts)
    }

    @Test
    fun `every difficult drawing stays within the shader's limit`() {
        for ((name, strokes) in hard) {
            val thread = threadOf(strokes, 54.0)
            assertNotNull(name, thread)
            assertTrue(name, thread!!.count <= MAX_SEGMENTS)
            assertEquals(name, thread.count * 4, thread.ends.size)
            assertEquals(name, thread.count * 4, thread.along.size)
        }
    }

    @Test
    fun `the size sets the thread's width`() {
        assertEquals(listOf(1.05, 1.35, 2.5), listOf(30.0, 54.0, 150.0).map(::threadRadius))
    }

    @Test
    fun `a name that cannot be sewn gives nothing, and one with nothing to sew is bare`() {
        val lines = clothLines()
        assertNull(threadOfName(lines, "李娜", 17.0))
        assertEquals(NameThreading.Bare, threadOfName(lines, " ", 17.0))
        assertEquals(NameThreading.Bare, threadOfName(lines, "", 17.0))
        assertTrue(threadOfName(lines, "Mara", 17.0) is NameThreading.Sewn)
    }

    /** The tables of the pieces whose marks are drawings alone, or one drawing and one name, assembled as a plan does. */
    @Test
    fun `the thread tables of the golden plans`() {
        val lines = clothLines()
        val seen = mutableSetOf<String>()
        val wrong =
            GoldenCloth.pieces.flatMap { (name, piece) ->
                val threads =
                    when {
                        piece is ClothPatch ->
                            listOfNotNull(
                                threadOf(piece.strokes, piece.radius * if (piece.stitching >= 3) 1.0 else 1.08),
                            )
                        piece is ClothBand && (name.startsWith("hard ") || name == "band of 1") ->
                            piece.marks.mapNotNull { threadOf(it.strokes, it.side) } +
                                piece.names?.texts.orEmpty().map {
                                    (threadOfName(lines, it.text, it.size) as NameThreading.Sewn).thread
                                }
                        else -> return@flatMap emptyList()
                    }
                val at = GoldenCloth.plans.first { (it.getValue("piece").toString()) == "\"$name\"" }.getValue("thread")
                val index = at.toString().toIntOrNull() ?: return@flatMap emptyList()
                seen += name
                GoldenCloth.differences(name, GoldenCloth.threads[index], table(threads, GoldenCloth.threads[index]))
            }
        assertTrue("band of 1" in seen && "patch pebble 4" in seen && "hard satin" in seen)
        assertEquals("", wrong.joinToString("\n"))
    }

    /** [threads] as a golden table says it: whole, or by its first and last rows and the sum down each column. */
    private fun table(
        threads: List<ClothThread>,
        golden: JsonObject,
    ): JsonObject {
        val width = threads.maxOf { it.count }
        val rows = threads.flatMap { listOf(it.ends.copyOf(width * 4), it.along.copyOf(width * 4)) }
        val fields =
            if ("floats" in golden) {
                mapOf("floats" to rows.flatMap { it.toList() }.toFloatArray())
            } else {
                mapOf(
                    "first" to rows.first(),
                    "last" to rows.last(),
                    "sums" to DoubleArray(width * 4) { column -> rows.fold(0.0) { sum, row -> sum + row[column] } },
                )
            }
        return GoldenCloth.json(mapOf("width" to width, "height" to rows.size) + fields) as JsonObject
    }
}
