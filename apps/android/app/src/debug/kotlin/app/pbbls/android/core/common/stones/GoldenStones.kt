package app.pbbls.android.core.common.stones

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * The reference stones every port is checked against: what goes in, and the numbers `packages/stones` finds.
 * The files are the package's own (`packages/stones/golden/`), never a copy. `npm run golden` writes them.
 *
 * In the debug source set, because both the unit tests and the stone lab hold the engine to them.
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
        /** Only the picture reads it. */
        val night: Boolean = false,
    ) {
        fun toStoneInputs(
            displayed: Int = this.displayed,
            pebbleId: String = this.pebbleId,
        ): StoneInputs =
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

    @Serializable
    class BirthInput(
        val positiveness: Int,
        val intensity: Int,
        val families: List<String>,
        val sign: String?,
    ) {
        fun toStoneInputs(displayed: Int): StoneInputs =
            StoneInputs(positiveness, intensity, families, sign?.let(birthDrawings::getValue).orEmpty(), PEBBLE, displayed)
    }

    @Serializable
    class ExpectedClock(
        val begins: Double,
        val closes: Double,
        val ends: Double,
        val soft: Double,
        val shocks: List<Double>,
        /** When each begins, how long it lasts, and the two shares of the cut it lies between. */
        val strokes: List<List<Double>>,
        val pressure: List<Double>,
    )

    @Serializable
    class ExpectedHum(
        val at: Double,
        val lasts: Double,
        val edge: Double,
        val force: List<Double>,
    )

    @Serializable
    class ExpectedFeel(
        /** When, how hard, how dry. */
        val taps: List<List<Double>>,
        val hums: List<ExpectedHum>,
    )

    @Serializable
    class ExpectedBirth(
        val birth: String,
        val material: String,
        val clock: ExpectedClock,
        val feel: ExpectedFeel,
    )

    @Serializable
    class Birth(
        val input: BirthInput,
        val expect: ExpectedBirth,
    )

    @Serializable
    private class GoldenBirths(
        val drawings: Map<String, List<Stroke>>,
        val births: List<Birth>,
    )

    private const val PEBBLE = "3f2504e0-4f89-41d3-9a0c-0305e82c3301"

    private val goldenBirths by lazy { json.decodeFromString<GoldenBirths>(read("births.json")) }

    /** One of each pair of a stone and a birth, 23 in all, then some to feel the tool. */
    val births: List<Birth> get() = goldenBirths.births

    private val birthDrawings by lazy {
        drawings + goldenBirths.drawings.mapValues { (_, strokes) -> strokes.map { SignStroke(it.d, it.width) } }
    }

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

    /** What is wrong with a stone, one line per number. Empty when it is the engine's. */
    fun differences(
        path: String,
        expected: Expected,
        found: StoneUniforms,
        layout: StoneLayout,
    ): List<String> =
        differences("$path/uSeed", expected.uSeed, found.uSeed) +
            differences("$path/uSize", expected.uSize.toDouble(), found.uSize.toDouble()) +
            differences("$path/uPol", expected.uPol.toDouble(), found.uPol.toDouble()) +
            differences("$path/uEmo", expected.uEmo.toDouble(), found.uEmo.toDouble()) +
            differences("$path/uWeight", expected.uWeight, found.uWeight.toList()) +
            differences("$path/uHalf", expected.uHalf, found.uHalf.toList()) +
            differences("$path/uGw", expected.uGw, found.uGw) +
            differences("$path/uGs", expected.uGs, found.uGs) +
            differences("$path/uGbox", expected.uGbox, found.uGbox.toList()) +
            differences("$path/planes", expected.planes, layout.planes.map { it.toList() }) +
            differences("$path/data", expected.data, layout.data.map { it.toList() })

    /** Every number apart by more than the tolerance, and everything missing or too much, with its path. */
    fun differences(
        path: String,
        expected: Any?,
        found: Any?,
    ): List<String> =
        when {
            expected is Double && found is Double ->
                // Written this way round, so that a NaN is a difference.
                if (abs(expected - found) <= tolerance) emptyList() else listOf("$path: $expected became $found")
            expected is List<*> && found is List<*> ->
                (0 until maxOf(expected.size, found.size)).flatMap {
                    differences("$path/$it", expected.getOrNull(it), found.getOrNull(it))
                }
            else -> listOf("$path: $expected became $found")
        }

    /** A test resource on the JVM, an asset in the debug app, whose own loader sees the assets' folder. */
    private fun read(name: String): String =
        requireNotNull(javaClass.classLoader?.run { getResource(name) ?: getResource("assets/$name") }) { name }.readText()
}
