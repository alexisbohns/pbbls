package app.pbbls.android.core.common.stones

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** The assets the app ships, read as files: unit tests run in the module's directory. */
fun stoneAsset(name: String): InputStream = File("src/main/assets/stones", name).inputStream()

/** `packages/stones/src/fields.test.ts`. The engine's numbers are [EngineNumbers]. */
class StoneFieldsTest {
    @Test
    fun `every shape unpacks to the engine's fields`() {
        val fields = StoneFields(::stoneAsset)
        assertEquals(9, EngineNumbers.fields.size)
        for (engine in EngineNumbers.fields) {
            val name = "${engine.size} ${engine.polarity}"
            val field = fields.of(EngineNumbers.sizeOf(engine.size), EngineNumbers.polarityOf(engine.polarity))
            assertEquals("$name width", engine.width, field.width, 0.0)
            assertEquals("$name height", engine.height, field.height, 0.0)
            assertEquals("$name points", engine.points, field.points.size)
            assertEquals("$name centre", engine.centre, listOf(field.centre.x, field.centre.y))
            assertEquals("$name distance", engine.distance, digest(field.distance))
            assertEquals("$name membrane", engine.membrane, digest(field.membrane))
            val found = listOf(field.at(0.0, 0.0), field.at(0.31, -0.47), field.at(-9.0, 9.0))
            assertEquals("$name at", engine.at, found)
        }
    }

    @Test
    fun `gives the exact distance to every outline`() {
        val fields = StoneFields(::stoneAsset)
        for ((size, polarity) in StoneIntensity.entries.flatMap { size -> StonePolarity.entries.map { size to it } }) {
            val field = fields.of(size, polarity)
            val inside = insideOutline(field.points)
            val wrong =
                field.distance.indices.count { cell ->
                    val x = cellCentre(cell % FIELD_SIDE)
                    val y = cellCentre(cell / FIELD_SIDE)
                    var nearest = Double.POSITIVE_INFINITY
                    for (k in field.points.indices) nearest = minOf(nearest, squareTo(field.points, k, x, y))
                    val exact = (if (inside[cell]) 1 else -1) * sqrt(nearest)
                    // Held as the file holds it: a multiple of 1/10000, in 32 bits.
                    field.distance[cell] != (toTenThousandths(exact.toFloat().toDouble()) / 1e4).toFloat()
                }
            assertEquals("$size $polarity", 0, wrong)
        }
    }

    @Test
    fun `refuses a file of another size, and says its size`() {
        val twelve = gzip(ByteArray(12))
        val fields = StoneFields { if (it == "shapes.json") stoneAsset(it) else ByteArrayInputStream(twelve) }
        val error = assertThrows(IllegalStateException::class.java) { fields.of(StoneIntensity.SMALL, StonePolarity.NEUTRAL) }
        assertEquals("stone fields: 12 bytes, expected 2359440", error.message)
    }

    @Test
    fun `refuses a truncated file, and says how far it got`() {
        val whole = stoneAsset("fields-v2.bin").use { it.readBytes() }
        val half = whole.copyOf(whole.size / 2)
        val fields = StoneFields { if (it == "shapes.json") stoneAsset(it) else ByteArrayInputStream(half) }
        val error = assertThrows(IllegalStateException::class.java) { fields.of(StoneIntensity.SMALL, StonePolarity.NEUTRAL) }
        val message = error.message.orEmpty()
        assertTrue(message, Regex("""stone fields: cut short at [1-9]\d* bytes, expected 2359440""").matches(message))
    }

    @Test
    fun `unpacks each shape once, even when two threads ask, and closes what it opens`() {
        val open = AtomicInteger()
        val opened = AtomicInteger()
        val fields =
            StoneFields { name ->
                open.incrementAndGet()
                opened.incrementAndGet()
                object : FilterInputStream(stoneAsset(name)) {
                    private var closed = false

                    // An inflating stream closes its source, and so does the caller: once counts.
                    override fun close() {
                        if (!closed) open.decrementAndGet()
                        closed = true
                        super.close()
                    }
                }
            }
        val start = CyclicBarrier(2)
        val found = arrayOfNulls<StoneField>(2)
        List(2) { i ->
            thread {
                start.await()
                found[i] = fields.of(StoneIntensity.LARGE, StonePolarity.LOWLIGHT)
            }
        }.forEach { it.join() }
        assertSame(found[0], found[1])
        fields.of(StoneIntensity.SMALL, StonePolarity.LOWLIGHT)
        assertEquals("files read once", 2, opened.get())
        assertEquals("streams left open", 0, open.get())
    }

    @Test
    fun `the shipped file is the package's`() {
        assertArrayEquals(
            File("../../../packages/stones/fields/fields-v2.bin").readBytes(),
            stoneAsset("fields-v2.bin").use { it.readBytes() },
        )
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    /** Adding 0 turns -0 into 0, as the script that wrote the sums does. */
    private fun digest(values: FloatArray) = EngineNumbers.digest(FloatArray(values.size) { values[it] + 0f })
}
