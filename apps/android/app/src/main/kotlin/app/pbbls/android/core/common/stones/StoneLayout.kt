package app.pbbls.android.core.common.stones

import app.pbbls.android.core.common.stones.layouts.HotCrack
import app.pbbls.android.core.common.stones.layouts.Labradorite
import app.pbbls.android.core.common.stones.layouts.Malachite
import app.pbbls.android.core.common.stones.layouts.MendedBasalt
import app.pbbls.android.core.common.stones.layouts.Nicolo
import app.pbbls.android.core.common.stones.layouts.NightOpal
import app.pbbls.android.core.common.stones.layouts.Onyx
import app.pbbls.android.core.common.stones.layouts.StarryOpal
import app.pbbls.android.core.common.stones.layouts.VeinedPebble

/*
 * Everything about a stone that is decided before any shader runs: where the sign sits, the matter's data, and the
 * numbers the three programs are given. A port of `packages/stones/src/stone-layout.ts`; `layoutOf` is
 * [StoneLayouts.of], and what a concept says before its shaders is a [MaterialLayout].
 */

/** What the matter's layout and the placement of the sign decided for this stone. */
class StoneLayout(
    /** Half sides of the outline's box, stone units. */
    val halfWidth: Double,
    val halfHeight: Double,
    /** Half width of the engraved stroke. */
    val signHalfWidth: Double,
    val signScale: Double,
    /** Centre and half extents of the sign. */
    val signBox: DoubleArray,
    /** Rows of four: the planes of a cut gem. Empty, no matter makes any today. */
    val planes: List<DoubleArray>,
    /** Rows of four, 32 at most: what the matter tells its own shaders. */
    val data: List<DoubleArray>,
)

/** What a matter's layout may read. */
internal class LayoutInput(
    val spec: EngineSpec,
    val px: Int,
    val field: StoneField,
    /** Seats the stone's sign, and remembers where. Only for a stone that has one. */
    val place: (PlacementOptions) -> Placement,
)

/** The part of a matter that is decided before its shaders. */
internal interface MaterialLayout {
    /** Half width of the engraved stroke, stone units. */
    val stroke: Double

    /**
     * Where the sign may sit. Only asked when there is one. Margin and max are always written: the defaults of
     * [PlacementOptions] cannot tell "not given".
     */
    fun placement(input: LayoutInput): PlacementOptions

    /** Rows of four for `uData`. */
    fun data(input: LayoutInput): List<DoubleArray>
}

/** What is remembered under a key, made on the first call. The least recently used entry goes when there are too many. */
internal class Memory<K : Any, V : Any>(
    private val limit: Int,
) {
    private val entries =
        object : LinkedHashMap<K, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<K, V>) = size > limit
        }

    fun remember(
        key: K,
        make: () -> V,
    ): V = entries.getOrPut(key, make)
}

/** What a plan is remembered by, for a matter whose plan is the same at every size of layout. */
internal data class PlanKey(
    val sign: String?,
    val size: StoneIntensity,
    val polarity: StonePolarity,
    val several: Boolean,
    val seed: Int,
)

internal fun planKey(input: LayoutInput) = input.spec.run { PlanKey(sign?.key, size, polarity, emotions.size > 1, seed) }

private data class PlacementKey(
    val sign: String,
    val size: StoneIntensity,
    val polarity: StonePolarity,
    val margin: Double,
    val max: Double,
    val centre: Pt?,
    val radius: Double?,
)

private const val MAX_PLACEMENTS = 400
private const val MAX_DATA = 32

/**
 * Lays stones out. It remembers the last placements and plans it searched, which are slow to find, and lets them go with
 * itself.
 *
 * Not thread safe: one instance belongs to one background thread.
 */
class StoneLayouts(
    private val fields: StoneFields,
) {
    private val placements = Memory<PlacementKey, Placement>(MAX_PLACEMENTS)

    // These keep the plans they made, so they are this instance's own.
    private val mendedBasalt = MendedBasalt()
    private val labradorite = Labradorite()
    private val hotCrack = HotCrack()
    private val veinedPebble = VeinedPebble()

    fun of(stone: EngineStone): StoneLayout {
        val spec = stone.spec
        val material = layoutOf(stone.material)
        val field = fields.of(spec.size, spec.polarity)
        val input = LayoutInput(spec, stone.px, field) { options -> place(spec, field, options) }
        val placement = spec.sign?.let { input.place(material.placement(input)) }
        val scale = placement?.s ?: 0.4
        return StoneLayout(
            halfWidth = field.width,
            halfHeight = field.height,
            // Never thinner than a list can show.
            signHalfWidth = maxOf(material.stroke * (0.72 + (0.28 * scale) / 0.45), 1.25 / stone.px),
            signScale = scale * 1.18,
            signBox = placement?.run { doubleArrayOf(c.x, c.y, ex, ey) } ?: DoubleArray(4),
            planes = emptyList(),
            data = material.data(input).take(MAX_DATA),
        )
    }

    private fun place(
        spec: EngineSpec,
        field: StoneField,
        options: PlacementOptions,
    ): Placement {
        val sign = requireNotNull(spec.sign) { "stones: no sign to place" }
        val key = options.run { PlacementKey(sign.key, spec.size, spec.polarity, margin, max, centre, radius) }
        return placements.remember(key) { placeSign(field, sign, options) }
    }

    private fun layoutOf(material: StoneMaterial): MaterialLayout =
        when (material) {
            StoneMaterial.STARRY_OPAL -> StarryOpal
            StoneMaterial.ONYX -> Onyx
            StoneMaterial.MALACHITE -> Malachite
            StoneMaterial.NICOLO -> Nicolo
            StoneMaterial.NIGHT_OPAL -> NightOpal
            StoneMaterial.MENDED_BASALT -> mendedBasalt
            StoneMaterial.LABRADORITE -> labradorite
            StoneMaterial.HOT_CRACK -> hotCrack
            StoneMaterial.VEINED_PEBBLE -> veinedPebble
        }
}

/** The uniforms that belong to the stone, not to how it is looked at. The names are the shaders'. */
class StoneUniforms(
    /** Three slots of five tones, linear RGB. */
    val uPal: DoubleArray,
    /** The five tones of every family, linear RGB, in the order of [StoneData.FAMILIES]. */
    val uFam: DoubleArray,
    val uWeight: DoubleArray,
    val uEmo: Int,
    val uSeed: Double,
    val uSize: Int,
    val uPol: Int,
    val uHalf: DoubleArray,
    val uGw: Double,
    val uGs: Double,
    /** 1 with a sign, 0 without. */
    val uGlyph: Double,
    val uGbox: DoubleArray,
)

/** sRGB hex to linear RGB. */
private fun linear(hex: String): List<Double> =
    listOf(1, 3, 5).map { i ->
        val v = hex.substring(i, i + 2).toInt(16) / 255.0
        if (v <= 0.04045) v / 12.92 else StrictMath.pow((v + 0.055) / 1.055, 2.4)
    }

private fun tonesOf(family: String): List<Double> = StoneData.PALETTES.getValue(family).flatMap(::linear)

private val FAMILY_TONES by lazy { StoneData.FAMILIES.flatMap(::tonesOf).toDoubleArray() }

/** Share of each emotion, the main one first. */
private val WEIGHTS = listOf(1.0, 0.5, 0.3)

fun stoneUniforms(
    stone: EngineStone,
    layout: StoneLayout,
): StoneUniforms {
    val spec = stone.spec
    val emotions = spec.emotions
    val weights = List(3) { if (it < emotions.size) WEIGHTS[it] else 0.0 }
    val total = weights.sum()
    return StoneUniforms(
        // A missing emotion repeats the last one.
        uPal = (0 until 3).flatMap { slot -> tonesOf(emotions[minOf(slot, emotions.size - 1)].slug) }.toDoubleArray(),
        uFam = FAMILY_TONES.copyOf(),
        uWeight = DoubleArray(3) { weights[it] / total },
        uEmo = emotions.size,
        uSeed = (spec.seed * 7.31) % 1000,
        uSize = spec.size.ordinal,
        uPol = spec.polarity.ordinal - 1,
        uHalf = doubleArrayOf(layout.halfWidth, layout.halfHeight),
        uGw = layout.signHalfWidth,
        uGs = layout.signScale,
        uGlyph = if (spec.sign != null) 1.0 else 0.0,
        uGbox = layout.signBox,
    )
}
