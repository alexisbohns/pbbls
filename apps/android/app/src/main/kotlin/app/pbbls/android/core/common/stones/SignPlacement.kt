package app.pbbls.android.core.common.stones

import kotlin.math.sqrt

/*
 * Where a sign sits on an outline, and the measures of a drawing the layouts share. A port of
 * `packages/stones/src/glyph-layout.ts`; `GlyphPlacement` is [Placement] and `placeGlyph` is [placeSign].
 */

class Placement(
    /** Centre of the drawing, stone units. */
    val c: Pt,
    /** Scale: stone units per half drawing. */
    val s: Double,
    /** Half of the drawing's longest side, in its own units. */
    val half: Double,
    /** Centre of the drawing, in its own units. */
    val mx: Double,
    val my: Double,
    /** Half extents on the stone. */
    val ex: Double,
    val ey: Double,
)

/** Where the sign may sit: the largest scale that keeps [margin] from the rim. */
class PlacementOptions(
    val margin: Double = 0.2,
    val max: Double = 0.56,
    /** Where to look around; the stone's optical centre when none is given. */
    val centre: Pt? = null,
    /** How far from the centre the drawing may reach; no limit when none is given, or 0. */
    val radius: Double? = null,
)

/** Every nth point of the strokes and their ends: enough to know where the drawing is, and much faster than all. */
fun samplesOf(
    sign: StoneSign,
    n: Int,
): List<Pt> =
    sign.strokes.flatMap { stroke ->
        val last = stroke.size / 2 - 1
        (0..last)
            .filter { it % n == 0 || it == last || isCorner(stroke, it) }
            .map { Pt(stroke[2 * it], stroke[2 * it + 1]) }
    }

/** An end of a long straight line. [stroke] holds x then y. */
private fun isCorner(
    stroke: DoubleArray,
    i: Int,
): Boolean {
    fun far(next: Int) =
        next >= 0 && next < stroke.size / 2 && hypot(stroke[2 * next] - stroke[2 * i], stroke[2 * next + 1] - stroke[2 * i + 1]) > 6
    return far(i - 1) || far(i + 1)
}

/**
 * The smallest a sign may be: its longest side takes a third of the stone's, 14 points in a list. The smallest sign of
 * the approved stones is just above it.
 */
const val SIGN_FLOOR = 0.32

/** What the floor may take from the calm between the sign and the rim, at worst. */
private const val LEAST_MARGIN = 0.08

/** The largest scale of any sign, and the scale of a drawing as wide as it is high. */
private const val LARGEST = 0.56
private const val EVEN_SIZE = 0.47

/** The calm every matter keeps between the sign and the rim. */
private const val CALM = 0.17

/**
 * The largest scale at which every point of the drawing keeps the margin from the rim, searched on a small grid around
 * the optical centre. A sign that would be smaller than the floor goes nearer the rim instead.
 *
 * This is the search itself, and it is slow. [StoneLayouts] keeps what it found, as the engine does: ask it instead.
 */
fun placeSign(
    field: StoneField,
    sign: StoneSign,
    options: PlacementOptions,
): Placement {
    // One size to the eye, whatever the matter: a long, thin drawing may be longer than a square one.
    val fill = sqrt(sign.width * sign.height) / (2 * sign.half)
    val max = minOf(options.max, LARGEST, EVEN_SIZE / (0.55 + 0.45 * fill))
    val margin = maxOf(options.margin, CALM)
    var placement = place(field, sign, margin, max, options)
    // A layout that asks for less than the floor is only trying: it decides itself.
    if (max < SIGN_FLOOR) return placement
    var less = margin - 0.02
    while (placement.s < SIGN_FLOOR * 0.99 && less >= LEAST_MARGIN) {
        placement = place(field, sign, less, SIGN_FLOOR, options)
        less -= 0.02
    }
    return placement
}

private class Step(
    val dx: Double,
    val dy: Double,
    val off: Double,
    val order: Int,
)

/** The seats tried around the centre, nearest first. A slightly smaller sign near the centre beats a bigger one off to a side. */
private val STEPS =
    List(81) { order ->
        val dx = (order / 9 - 4) * 0.035
        val dy = (order % 9 - 4) * 0.035
        Step(dx, dy, 0.9 * hypot(dx, dy), order)
    }.sortedWith(compareBy<Step> { it.off }.thenBy { it.order })

/** Two points read from their nearest cells: their distances to the rim differ by this much more than they are apart. */
private const val CELL_SLACK = 0.02

/** [margin] and [max] are given apart from [options]: the floor lowers one and sets the other. */
private fun place(
    field: StoneField,
    sign: StoneSign,
    margin: Double,
    max: Double,
    options: PlacementOptions,
): Placement {
    val distance = field.distance
    // The furthest from the drawing's middle first: they are the ones a rim refuses, and the rest often need no look.
    val samples =
        samplesOf(sign, 4)
            .map { Pt((it.x - sign.mx) / sign.half, -(it.y - sign.my) / sign.half) }
            .sortedByDescending { hypot(it.x, it.y) }
    val xs = DoubleArray(samples.size) { samples[it].x }
    val ys = DoubleArray(samples.size) { samples[it].y }
    val reaches = DoubleArray(samples.size) { hypot(xs[it], ys[it]) }
    val centre = options.centre ?: field.centre
    // 0 is no limit, as in the engine.
    val radius = options.radius?.takeIf { it != 0.0 }
    // The point that did not fit last time is asked first: most scales are refused at once.
    var suspect = 0

    fun fits(
        cx: Double,
        cy: Double,
        scale: Double,
    ): Boolean {
        // A point is at most its reach nearer the rim than the middle is: under this reach, every point keeps the margin.
        val safe = field.at(cx, cy) - margin - CELL_SLACK
        for (k in -1 until xs.size) {
            val i = if (k < 0) suspect else k
            if (k >= 0 && radius == null && reaches[i] * scale <= safe) return true
            val x = cx + xs[i] * scale
            val y = cy + ys[i] * scale
            if (distance[cellOf(y) * FIELD_SIDE + cellOf(x)] < margin ||
                (radius != null && hypot(x - centre.x, y - centre.y) > radius)
            ) {
                suspect = i
                return false
            }
        }
        return true
    }

    var bestS = 0.0
    var bestQ = -9.0
    var bestC = centre
    var bestOrder = 0
    for (step in STEPS) {
        // Even at full size it would not be better than what is found, and the next ones are further.
        if (max - step.off < bestQ) break
        val cx = centre.x + step.dx
        val cy = centre.y + step.dy
        var low = 0.0
        var high = max
        repeat(9) {
            val middle = (low + high) / 2
            if (fits(cx, cy, middle)) low = middle else high = middle
        }
        val quality = low - step.off
        if (quality > bestQ || (quality == bestQ && step.order < bestOrder)) {
            bestS = low
            bestQ = quality
            bestC = Pt(cx, cy)
            bestOrder = step.order
        }
    }

    return Placement(
        c = bestC,
        s = bestS,
        half = sign.half,
        mx = sign.mx,
        my = sign.my,
        ex = (sign.width / 2 / sign.half) * bestS,
        ey = (sign.height / 2 / sign.half) * bestS,
    )
}

/** A point of a drawing, moved onto the stone. */
fun placedPoint(
    placement: Placement,
    point: Pt,
): Pt =
    Pt(
        placement.c.x + ((point.x - placement.mx) / placement.half) * placement.s,
        placement.c.y - ((point.y - placement.my) / placement.half) * placement.s,
    )

/** Packs points two per row of four, padding the last one far outside the stone. */
fun pairRows(points: List<Pt>): List<DoubleArray> =
    points.chunked(2).map { pair ->
        val second = pair.getOrNull(1) ?: Pt(9.0, 9.0)
        doubleArrayOf(pair[0].x, pair[0].y, second.x, second.y)
    }
