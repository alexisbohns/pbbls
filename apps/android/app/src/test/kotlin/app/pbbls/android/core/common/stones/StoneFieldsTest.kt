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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** The assets the app ships, read as files: unit tests run in the module's directory. */
fun stoneAsset(name: String): InputStream = File("src/main/assets/stones", name).inputStream()

/** `packages/stones/src/fields.test.ts`. The engine's numbers come from running it with tsx. */
class StoneFieldsTest {
    private class Engine(
        val size: StoneIntensity,
        val polarity: StonePolarity,
        val width: Double,
        val height: Double,
        val points: Int,
        val centre: Pt,
        /** SHA-256 of the engine's `Float32Array`, little endian. */
        val distance: String,
        val membrane: String,
        /** `at(0, 0)`, `at(0.31, -0.47)` and `at(-9, 9)`. */
        val at: List<Double>,
    )

    @Test
    fun `every shape unpacks to the engine's fields`() {
        val fields = StoneFields(::stoneAsset)
        for (engine in ENGINE) {
            val name = "${engine.size} ${engine.polarity}"
            val field = fields.of(engine.size, engine.polarity)
            assertEquals("$name width", engine.width, field.width, 0.0)
            assertEquals("$name height", engine.height, field.height, 0.0)
            assertEquals("$name points", engine.points, field.points.size)
            assertEquals("$name centre", engine.centre, field.centre)
            assertEquals("$name distance", engine.distance, digest(field.distance))
            assertEquals("$name membrane", engine.membrane, digest(field.membrane))
            val found = listOf(field.at(0.0, 0.0), field.at(0.31, -0.47), field.at(-9.0, 9.0))
            assertEquals("$name at", engine.at, found)
        }
    }

    @Test
    fun `gives the exact distance to every outline`() {
        val fields = StoneFields(::stoneAsset)
        for (engine in ENGINE) {
            val field = fields.of(engine.size, engine.polarity)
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
            assertEquals("${engine.size} ${engine.polarity}", 0, wrong)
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

    private fun digest(values: FloatArray): String {
        val bytes = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        // Adding 0 turns -0 into 0, as the script that made the sums did.
        for (value in values) bytes.putFloat(value + 0f)
        return MessageDigest.getInstance("SHA-256").digest(bytes.array()).joinToString("") { "%02x".format(it) }
    }

    private companion object {
        private val S = StoneIntensity.SMALL
        private val M = StoneIntensity.MEDIUM
        private val L = StoneIntensity.LARGE
        private val LOW = StonePolarity.LOWLIGHT
        private val MID = StonePolarity.NEUTRAL
        private val HIGH = StonePolarity.HIGHLIGHT

        private val ENGINE =
            listOf(
                Engine(
                    S,
                    LOW,
                    1.0,
                    0.8012,
                    315,
                    Pt(-0.04993097561093076, -0.035145609420386026),
                    "97dcebbb823498e43731a2d7100816feca9996f2edd31e54a0ff7eabd2ccad8d",
                    "dc156f06b013bf91bad10881c32fbd6ed7a99d03ae51e629e0de041333a13568",
                    listOf(0.6596999764442444, 0.23090000450611115, -1.371500015258789),
                ),
                Engine(
                    S,
                    MID,
                    1.0,
                    0.8012,
                    318,
                    Pt(-0.04002514827001828, -0.02467648563246728),
                    "bba14a582c20b132f15829ff2db589735e83273089676fce2bb54210a238732e",
                    "23712265de617448b8afcbc2c215f9026a06f6bdefb291c3802331b95455e2a0",
                    listOf(0.6593999862670898, 0.24289999902248383, -1.3135000467300415),
                ),
                Engine(
                    S,
                    HIGH,
                    1.0,
                    0.8012,
                    323,
                    Pt(-0.01935295513241084, -0.019616446474051977),
                    "374edb75d5187bd4640e95f5c0f3ddf56680c1e1d6c17ceee0d5e82bb6a0cdbf",
                    "5425a2d20ccab4e709c95ae6b79ab4ba10f12d9be717eb5cae98ddcb92f0256a",
                    listOf(0.7537000179290771, 0.2531999945640564, -1.3912999629974365),
                ),
                Engine(
                    M,
                    LOW,
                    1.0,
                    1.0,
                    343,
                    Pt(-0.056934718813318484, 0.09101413932356232),
                    "8573254e65f710ba8b0412958b32566d469cb38227f48b4889a7a03337571567",
                    "50d3085ad03fe4b172b8b55f7b0a3837a5fee00735d6be8742d3e6c1dfeb5569",
                    listOf(0.6416000127792358, 0.08489999920129776, -1.2516000270843506),
                ),
                Engine(
                    M,
                    MID,
                    1.0,
                    1.0,
                    363,
                    Pt(-0.0188218241020421, -0.003936020023369691),
                    "bea4f0e515527eeb338ad30d4e09bb2e3911cc10f73ed34c90e7ceb22aea5729",
                    "acb31d9233251d72f7085854df23d7851a961788151a21371827d9ec785919a8",
                    listOf(0.8507999777793884, 0.3310000002384186, -1.2604999542236328),
                ),
                Engine(
                    M,
                    HIGH,
                    1.0,
                    1.0,
                    354,
                    Pt(-0.02249561264935347, -0.06102621434160251),
                    "89ad5b5eee58d4a9fc2670c4fcb95e685ff6231981051c1a3b631ba68a88536b",
                    "ba2de42c5da1998bb27e4059ea56839d03f13f541c1a80b1e380d0193ebf6f9b",
                    listOf(0.7907999753952026, 0.39089998602867126, -1.3666000366210938),
                ),
                Engine(
                    L,
                    LOW,
                    0.8375,
                    1.0,
                    393,
                    Pt(-0.04260649702977601, 0.02495010316161761),
                    "301129fffc195eace60abf189039913e7f26cac046f00163b36ffca9642c1f80",
                    "6cc08b9e831f5d5f05fd6e8aa5046c2d0066b246b13f343c4352a48bb16c06c2",
                    listOf(0.680899977684021, 0.3199999928474426, -1.2027000188827515),
                ),
                Engine(
                    L,
                    MID,
                    0.8375,
                    1.0,
                    380,
                    Pt(-0.01197768910037266, 0.0014259996760073606),
                    "ba8ceba4404ac07ff3269f490a554e4d1e16410b0e4baece5b6181ffe61a7450",
                    "d5d54bf04e9725deb3b065c389134abfd3f0352adf4752d7a7891d75097cc610",
                    listOf(0.769599974155426, 0.31119999289512634, -1.3228000402450562),
                ),
                Engine(
                    L,
                    HIGH,
                    0.8375,
                    1.0,
                    378,
                    Pt(0.004730628351570265, 0.002058961773050585),
                    "0952e8fa2b43ffea6b281320e7538540ab9cb70c2ec5647616773db687b54991",
                    "b7595bb100d155a2e8145bbe05b49c10b8a0606291a57aca1ff9c5464ae6bcc2",
                    listOf(0.798799991607666, 0.3605000078678131, -1.3454999923706055),
                ),
            )
    }
}
