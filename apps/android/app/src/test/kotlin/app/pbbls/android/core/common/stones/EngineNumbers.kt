package app.pbbls.android.core.common.stones

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * More of the engine's numbers than the reference stones hold: its fields and placements to the bit, and the stones
 * that reach what no reference stone reaches. Written by `npm run android:numbers --workspace=@pbbls/stones`.
 */
object EngineNumbers {
    @Serializable
    class Field(
        val size: String,
        val polarity: String,
        val width: Double,
        val height: Double,
        val points: Int,
        val centre: List<Double>,
        /** SHA-256 of the engine's `Float32Array`, little endian. */
        val distance: String,
        val membrane: String,
        /** `at(0, 0)`, `at(0.31, -0.47)` and `at(-9, 9)`. */
        val at: List<Double>,
    )

    @Serializable
    private class Zone(
        val c: List<Double>? = null,
        val r: Double? = null,
    )

    @Serializable
    private class Options(
        val margin: Double = 0.2,
        val max: Double = 0.56,
        val zone: Zone? = null,
    )

    @Serializable
    class Case(
        val drawing: String,
        val size: String,
        val polarity: String,
        val options: String,
        /** Centre, scale, half, middle of the drawing, half extents. */
        val expect: List<Double>,
    )

    /** Every nth point of a drawing: how many there are, and their SHA-256. */
    @Serializable
    class Samples(
        val n: Int,
        val count: Int,
        val digest: String,
    )

    @Serializable
    class Moved(
        val from: List<Double>,
        val to: List<Double>,
    )

    @Serializable
    private class Placements(
        val options: Map<String, Options>,
        val cases: List<Case>,
        val digests: Map<String, String>,
        val samples: List<Samples>,
        val moved: List<Moved>,
    )

    @Serializable
    private class Forged(
        val key: String,
        val strokes: List<List<List<Double>>>,
        val mx: Double,
        val my: Double,
        val half: Double,
        val width: Double,
        val height: Double,
        val density: Double,
        val ends: List<List<Double>>,
    )

    @Serializable
    class Layout(
        val reaches: String,
        val sign: String?,
        val expect: GoldenStones.Expected,
    ) {
        fun toStone(): EngineStone =
            EngineStone(
                material = StoneMaterial.entries.first { it.id == expect.material },
                spec =
                    EngineSpec(
                        size = StoneIntensity.entries[expect.uSize],
                        polarity = StonePolarity.entries[expect.uPol + 1],
                        emotions = expect.emotions.map { slug -> StoneFamily.entries.first { it.slug == slug } },
                        sign = sign?.let(::signOf),
                        seed = expect.seed,
                    ),
                px = expect.px,
            )
    }

    @Serializable
    private class All(
        val fields: List<Field>,
        val placements: Placements,
        val flood: Forged,
        val layouts: List<Layout>,
    )

    private val all by lazy {
        val file = requireNotNull(javaClass.classLoader?.getResource("stones/engine.json")) { "stones/engine.json" }
        Json.decodeFromString<All>(file.readText())
    }

    val fields get() = all.fields
    val cases get() = all.placements.cases
    val samples get() = all.placements.samples
    val moved get() = all.placements.moved
    val layouts get() = all.layouts

    /** Of every drawing on every outline, by the name of the options. */
    val digests get() = all.placements.digests

    fun options(name: String): PlacementOptions =
        all.placements.options.getValue(name).run {
            PlacementOptions(margin, max, zone?.c?.let { (x, y) -> Pt(x, y) }, zone?.r)
        }

    /** A drawing of [GoldenStones], or the sign no drawing gives. */
    private fun signOf(name: String): StoneSign {
        val flood = all.flood
        if (name != flood.key) return requireNotNull(signFrom(GoldenStones.drawings.getValue(name))) { name }
        return flood.run {
            val points = strokes.map { it.flatten().toDoubleArray() }
            StoneSign(key, points, mx, my, half, width, height, density, ends.map { (x, y) -> Pt(x, y) })
        }
    }

    fun sizeOf(name: String) = StoneIntensity.valueOf(name.uppercase())

    fun polarityOf(name: String) = StonePolarity.valueOf(name.uppercase())

    fun digest(values: FloatArray): String = digest(values.size * 4) { values.forEach(::putFloat) }

    fun digest(values: List<Double>): String = digest(values.size * 8) { values.forEach(::putDouble) }

    private fun digest(
        size: Int,
        fill: ByteBuffer.() -> Unit,
    ): String {
        val bytes = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill)
        return MessageDigest.getInstance("SHA-256").digest(bytes.array()).joinToString("") { "%02x".format(it) }
    }
}
