package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.sineHash
import kotlin.math.PI
import kotlin.math.abs

/** How far a vein may stray from its line; the shader's own waver stays inside it. */
private const val STRAY = 0.055

/** Half widths of the seams. */
private fun widthsOf(size: StoneIntensity) =
    when (size) {
        StoneIntensity.SMALL -> listOf(0.056)
        StoneIntensity.MEDIUM -> listOf(0.056, 0.034)
        StoneIntensity.LARGE -> listOf(0.054, 0.035, 0.023)
    }

/** A direction a vein may lie across: how far the sign reaches that way, and how far the face does. */
private class Side(
    val a: Double,
    val nx: Double,
    val ny: Double,
    val inner: Double,
    val outer: Double,
    val score: Double,
)

private fun reach(
    points: List<Pt>,
    nx: Double,
    ny: Double,
): Double = points.fold(-9.0) { far, p -> maxOf(far, p.x * nx + p.y * ny) }

/**
 * Seam opal, for a good moment with mixed feelings: a pale sandstone crossed by one, two or three seams of opal. The
 * layout of `packages/stones/src/concepts/onyx.ts`, whose id is older than this look.
 */
internal object Onyx : MaterialLayout {
    override fun placement(input: LayoutInput) = PlacementOptions(margin = 0.19, max = 0.52, centre = input.field.centre)

    /**
     * Lays each vein just outside the sign, on the side where the face has most room, and lets the next ones cross it.
     * A row is (nx, ny, distance, half width); the first is empty.
     */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val seed = input.spec.seed.toDouble()
        val sign = signPoints(input)
        val sides = sidesOf(sign, facePoints(input), seed)
        val rows = mutableListOf(DoubleArray(4))
        val taken = mutableListOf<Double>()
        for (w in widthsOf(input.spec.size)) {
            if (taken.size == 2) {
                rows += crossing(sign, seed, taken[0], rows[1], w)
                break
            }
            val side = sides.find { side -> taken.all { abs(StrictMath.sin(side.a - it)) > 0.55 } } ?: sides[0]
            taken += side.a
            val near = side.inner + 0.045 + STRAY + w
            rows += doubleArrayOf(side.nx, side.ny, maxOf(near, minOf(side.outer - w - 0.1, near + 0.05)), w)
        }
        return rows
    }

    private fun signPoints(input: LayoutInput): List<Pt> {
        val sign = input.spec.sign ?: return emptyList()
        val placed = input.place(placement(input))
        return sign.strokes.flatMap { stroke ->
            List(stroke.size / 2) { placedPoint(placed, Pt(stroke[2 * it], stroke[2 * it + 1])) }
        }
    }

    /** The face of the stone, on a grid. The steps add up as the engine's do, last bits included. */
    private fun facePoints(input: LayoutInput): List<Pt> {
        val steps = generateSequence(-1.2) { it + 0.06 }.takeWhile { it <= 1.2 }.toList()
        return steps.flatMap { x -> steps.filter { y -> input.field.at(x, y) > 0.02 }.map { y -> Pt(x, y) } }
    }

    private fun sidesOf(
        sign: List<Pt>,
        face: List<Pt>,
        seed: Double,
    ): List<Side> =
        List(36) { i ->
            val a = (i * PI) / 18
            val nx = StrictMath.cos(a)
            val ny = StrictMath.sin(a)
            val inner = if (sign.isEmpty()) 0.25 else reach(sign, nx, ny)
            val outer = reach(face, nx, ny)
            Side(a, nx, ny, inner, outer, outer - inner + 0.16 * sineHash(seed, i + 3) - 0.05 * ny)
        }.sortedByDescending { it.score }

    /** The third vein turns about a point of the first one's line, so the two part from one end. */
    private fun crossing(
        sign: List<Pt>,
        seed: Double,
        firstAngle: Double,
        first: DoubleArray,
        w: Double,
    ): DoubleArray {
        val a = firstAngle + (if (sineHash(seed, 91) < 0.5) -1 else 1) * (0.2 + 0.16 * sineHash(seed, 92))
        val nx = StrictMath.cos(a)
        val ny = StrictMath.sin(a)
        val past = reach(sign, nx, ny) + 0.045 + STRAY + w
        return doubleArrayOf(nx, ny, maxOf(past, first[2] * StrictMath.cos(a - firstAngle) + first[3] + w + 0.045), w)
    }
}
