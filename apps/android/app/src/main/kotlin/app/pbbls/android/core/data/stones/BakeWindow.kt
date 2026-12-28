package app.pbbls.android.core.data.stones

import kotlin.math.floor

/** A bake's rectangle: lower left corner, size in texels, one texel in stone units. */
class BakeWindow(
    val x: Double,
    val y: Double,
    val width: Int,
    val height: Int,
    val texel: Double,
)

/** The square a whole stone may be baked on, stone units. */
private const val HALF = 1.15

/** Kept around the outline: the light pass looks a little past it. */
private const val MARGIN = 0.24

/** Longest side of a bake, texels. */
private const val MAX_WHOLE = 1280

/** JavaScript's `Math.round`. */
internal fun roundHalfUp(value: Double): Int = floor(value + 0.5).toInt()

/**
 * Which part of a stone a bake covers, and how finely: the stone's own box only. The whole-stone half of
 * `packages/stones/src/bake-window.ts`; this app draws no close view.
 */
fun bakeWindow(
    px: Int,
    dpr: Double,
    supersample: Double,
    /** Half width and half height of the stone's box. */
    halfWidth: Double,
    halfHeight: Double,
): BakeWindow {
    val samples = px * dpr * minOf(supersample, 2.0)
    val side = roundHalfUp(samples * HALF).coerceIn(96, MAX_WHOLE)
    val texel = (HALF * 2) / side

    // Whole texels of the full square, so trimming it moves no sample.
    fun trim(reach: Double) = maxOf(0, floor((HALF - minOf(HALF, reach + MARGIN)) / texel).toInt())
    val left = trim(halfWidth)
    val bottom = trim(halfHeight)
    return BakeWindow(
        x = -HALF + left * texel,
        y = -HALF + bottom * texel,
        width = side - 2 * left,
        height = side - 2 * bottom,
        texel = texel,
    )
}
