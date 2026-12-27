package app.pbbls.android.core.common.stones

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The reference stones every port is checked against: what goes in, and the numbers `packages/stones` finds.
 * The files are the package's own (`packages/stones/golden/`), never a copy. `npm run golden` writes them.
 */
object GoldenStones {
    private val json = Json { ignoreUnknownKeys = true }

    private const val PEN = 6.0

    @Serializable
    private class Stroke(
        val d: String,
        val width: Double,
    )

    @Serializable
    class Sign(
        val key: String,
        val segments: Int,
        val strokes: Int,
        /** Centre, half of the longest side, width, height. */
        val box: List<Double>,
        val density: Double,
        val ends: Int,
        /** Every point of every stroke, for the small drawings only. */
        val points: List<List<List<Double>>>? = null,
    )

    @Serializable
    class Input(
        val positiveness: Int,
        val intensity: Int,
        val families: List<String>,
        val sign: String?,
        val pebbleId: String,
        val displayed: Int,
    ) {
        fun toStoneInputs(): StoneInputs =
            StoneInputs(
                positiveness = positiveness,
                intensity = intensity,
                families = families,
                strokes = sign?.let(drawings::getValue).orEmpty(),
                pebbleId = pebbleId,
                displayed = displayed,
            )
    }

    @Serializable
    class Expected(
        val material: String,
        val seed: Int,
        val px: Int,
        val emotions: List<String>,
        val uSeed: Double,
        val uSize: Int,
        val uPol: Int,
        val uEmo: Int,
        val uWeight: List<Double>,
        val uHalf: List<Double>,
        val uGw: Double,
        val uGs: Double,
        val uGbox: List<Double>,
        val planes: List<List<Double>>,
        val data: List<List<Double>>,
    )

    @Serializable
    class Stone(
        val input: Input,
        val expect: Expected,
    )

    @Serializable
    private class Golden(
        val tolerance: Double,
        val uFam: List<Double>,
        val signs: Map<String, Sign>,
        val stones: List<Stone>,
    )

    private val golden by lazy { json.decodeFromString<Golden>(read("stones.json")) }

    val tolerance: Double get() = golden.tolerance

    /** The linear tones of every family, the same for every stone. */
    val uFam: List<Double> get() = golden.uFam
    val signs: Map<String, Sign> get() = golden.signs
    val stones: List<Stone> get() = golden.stones

    /** The eighteen domains' signs. */
    private val domains: Map<String, List<SignStroke>> by lazy {
        json.decodeFromString<Map<String, List<String>>>(read("signs.json")).mapValues { (_, paths) ->
            paths.map { SignStroke(it, PEN) }
        }
    }

    /** The drawings the signs are read from, by name: `DRAWINGS` in `packages/stones/scripts/golden-set.ts`. */
    val drawings: Map<String, List<SignStroke>> by lazy {
        val people =
            json.decodeFromString<Map<String, List<Stroke>>>(read("drawings.json")).mapValues { (_, strokes) ->
                strokes.map { SignStroke(it.d, it.width) }
            }
        domains + people + madeInCode()
    }

    /** The signs of `sign-floor.test.ts`, in its order: the domains', a face and three that fill their box. */
    val floorDrawings: Map<String, StoneSign> by lazy {
        val filling =
            mapOf("square" to "M0 0H100V100H0Z", "cross" to "M0 0L99 99M99 0L0 99", "peak" to "M0 0L50 90L100 0Z")
                .mapValues { (_, d) -> listOf(SignStroke(d, PEN)) }
        (domains + mapOf("face" to drawings.getValue("face")) + filling)
            .mapValues { (name, strokes) -> requireNotNull(signFrom(strokes)) { name } }
    }

    /** Too long to be kept as files: more strokes than segments, more points than are read, more letters than are read. */
    private fun madeInCode(): Map<String, List<SignStroke>> =
        mapOf(
            "rain" to
                listOf(SignStroke("M0 0H200V200H0Z", PEN)) +
                List(900) { i -> SignStroke("M${7 * (i % 30)} ${7 * (i / 30)}l${1 + i % 4} 4", 1.0) },
            "endless" to
                listOf(SignStroke("M0 0" + (0 until 30000).joinToString("") { "L${it % 200} ${it * 7 % 173}" }, PEN)),
            // 200,000 letters end inside the last number, which must be left out: its point would be far off.
            "longwinded" to
                listOf(SignStroke("M0 0L100.${"0".repeat(199999 - 31)} 0L100 100L0 100L50 160", PEN)),
        )

    private fun read(name: String): String = requireNotNull(javaClass.classLoader?.getResource(name)) { name }.readText()
}
