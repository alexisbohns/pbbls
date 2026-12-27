package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.hypot
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.sineHash
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** In a list the drawing takes more of the stone. Margin, then max. */
private fun placementAt(px: Int): Pair<Double, Double> =
    when {
        px < 30 -> 0.12 to 0.68
        px < 60 -> 0.135 to 0.64
        else -> 0.16 to 0.54
    }

private class Frame(
    val centre: Pt,
    val normal: Pt,
    val large: Boolean,
    val three: Boolean,
    val options: PlacementOptions,
)

/** The sheet of the second emotion passes beside the sign: low right, low left or high right. */
private fun frame(input: LayoutInput): Frame {
    val spec = input.spec
    val px = input.px
    val seed = spec.seed.toDouble()
    val centre = input.field.centre
    val base =
        doubleArrayOf(-38.0, -142.0, -58.0, -20.0)[floor(sineHash(seed, 1) * 4).toInt()] + (sineHash(seed, 2) - 0.5) * 16
    val angle = (base * PI) / 180
    val normal = Pt(StrictMath.cos(angle), StrictMath.sin(angle))
    val large = spec.size == StoneIntensity.LARGE
    val shift =
        when (spec.size) {
            StoneIntensity.LARGE -> if (px < 40) 0.13 else 0.19
            StoneIntensity.MEDIUM -> 0.11
            StoneIntensity.SMALL -> 0.06
        }
    val (margin, max) = placementAt(px)
    val options =
        PlacementOptions(
            margin = margin,
            max = if (large && px >= 30) (if (px < 60) 0.53 else 0.47) else max,
            centre = Pt(centre.x - normal.x * shift, centre.y - normal.y * shift),
        )
    return Frame(centre, normal, large, spec.emotions.size > 2, options)
}

/** The placed drawing, sampled finely along every stroke. */
private fun signPoints(
    input: LayoutInput,
    strokes: List<DoubleArray>,
    options: PlacementOptions,
): List<Pt> {
    val placement = input.place(options)
    val out = mutableListOf<Pt>()
    for (stroke in strokes) {
        var a = placedPoint(placement, Pt(stroke[0], stroke[1]))
        out += a
        for (i in 1 until stroke.size / 2) {
            val b = placedPoint(placement, Pt(stroke[2 * i], stroke[2 * i + 1]))
            val steps = maxOf(1, ceil(hypot(b.x - a.x, b.y - a.y) / 0.025).toInt())
            for (k in 1..steps) out += Pt(a.x + ((b.x - a.x) * k) / steps, a.y + ((b.y - a.y) * k) / steps)
            a = b
        }
    }
    return out
}

private class Nest(
    val seat: Pt,
    val radius: Double,
)

private class Fallback(
    val shortfall: Double,
    val at: Pt,
    val radius: Double,
)

/** The nest never touches the sign: the nearest free seat inside the stone, and a smaller nest only if there is none. */
private fun clearNest(
    input: LayoutInput,
    strokes: List<DoubleArray>,
    options: PlacementOptions,
    seat: Pt,
    radius: Double,
): Nest {
    val sign = signPoints(input, strokes, options)

    fun gap(
        x: Double,
        y: Double,
    ): Double {
        var nearest = 1e9
        for (p in sign) nearest = minOf(nearest, hypot(x - p.x, y - p.y))
        return nearest
    }
    if (gap(seat.x, seat.y) >= 1.3 * radius + 3 * 0.027) return Nest(seat, radius)

    var fallback: Fallback? = null
    for (scale in doubleArrayOf(1.0, 0.92, 0.84, 0.75)) {
        val r = radius * scale
        val needed = 1.3 * r + 3 * 0.027
        val depth = r * (if (input.spec.size == StoneIntensity.LARGE) 0.5 else 0.62)
        var best: Pt? = null
        var bestDistance = 1e9
        var x = -1.0
        while (x <= 1.001) {
            var y = -1.0
            while (y <= 1.001) {
                if (input.field.at(x, y) >= depth) {
                    val free = gap(x, y)
                    val distance = hypot(x - seat.x, y - seat.y)
                    if (free >= needed) {
                        if (distance < bestDistance) {
                            bestDistance = distance
                            best = Pt(x, y)
                        }
                    } else if (scale == 0.75 && fallback.let { it == null || free - needed > it.shortfall }) {
                        fallback = Fallback(free - needed, Pt(x, y), r)
                    }
                }
                y += 0.025
            }
            x += 0.025
        }
        if (best != null) return Nest(best, r)
    }
    return fallback?.let { Nest(it.at, maxOf(radius * 0.6, it.radius + it.shortfall / 1.3)) } ?: Nest(seat, radius * 0.75)
}

/**
 * Calcite onyx, for a good moment with mixed feelings. The layout of `packages/stones/src/concepts/onyx.ts`. The sizes
 * under 40 and the third emotion are the engine's own: no pebble asks for them today.
 */
internal object Onyx : MaterialLayout {
    override val stroke = 0.027

    override fun placement(input: LayoutInput) = frame(input).options

    /** The sheet (normal, offset, width), the nest (seat, radius), the centre, then the nest's crystals. */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val frame = frame(input)
        val centre = frame.centre
        val normal = frame.normal
        val large = frame.large
        val field = input.field
        val sign = input.spec.sign
        val px = input.px
        val seed = input.spec.seed.toDouble()
        val size = input.spec.size
        val tangent = Pt(-normal.y, normal.x)
        val reach = maxOf(0.0, field.points.maxOf { (it.x - centre.x) * normal.x + (it.y - centre.y) * normal.y })

        var offset = reach * 0.6
        if (sign != null) {
            val placed = input.place(frame.options)
            offset =
                (placed.c.x - centre.x) * normal.x +
                (placed.c.y - centre.y) * normal.y +
                0.82 * hypot(placed.ex * normal.x, placed.ey * normal.y) +
                (if (large) 0.19 else 0.11)
        }
        offset = minOf(maxOf(offset, reach * (if (large) 0.56 else 0.52)), reach - (if (large) 0.2 else 0.13))

        val width =
            when (size) {
                StoneIntensity.LARGE -> 0.165
                StoneIntensity.MEDIUM -> 0.135
                StoneIntensity.SMALL -> 0.05
            }
        val nest = (large || frame.three) && px >= 30
        val fullRadius =
            when (size) {
                StoneIntensity.LARGE -> if (frame.three) 0.27 else 0.245
                StoneIntensity.MEDIUM -> 0.175
                StoneIntensity.SMALL -> 0.15
            }
        var radius = fullRadius * (if (px < 40) 0.82 else 1.0)
        val side = (if (sineHash(seed, 5) < 0.5) -1 else 1) * (0.24 + 0.2 * abs(sineHash(seed, 5) - 0.5))
        val away = offset + (if (large) 0.05 else 0.01)
        var seat =
            Pt(
                centre.x + normal.x * away + tangent.x * side,
                centre.y + normal.y * away + tangent.y * side,
            )
        // Pull the seat inward until there is stone around it.
        var pulls = 0
        while (pulls < 14 && field.at(seat.x, seat.y) < radius * (if (large) 0.55 else 0.7)) {
            seat = Pt(seat.x + (centre.x - seat.x) * 0.035, seat.y + (centre.y - seat.y) * 0.035)
            pulls++
        }
        if (nest && sign != null) {
            val clear = clearNest(input, sign.strokes, frame.options, seat, radius)
            seat = clear.seat
            radius = clear.radius
        }

        val rows =
            listOf(
                doubleArrayOf(normal.x, normal.y, offset, width),
                doubleArrayOf(seat.x, seat.y, radius, if (nest) 1.0 else 0.0),
                doubleArrayOf(centre.x, centre.y, 0.0, 0.0),
            )
        if (!nest) return rows
        val count =
            when (size) {
                StoneIntensity.LARGE -> 10
                StoneIntensity.MEDIUM -> 9
                StoneIntensity.SMALL -> 8
            }
        return rows + crystals(seed, count, tangent, seat, radius)
    }

    /** Where each crystal of the nest sits, where it points and how long it is. */
    private fun crystals(
        seed: Double,
        count: Int,
        tangent: Pt,
        seat: Pt,
        radius: Double,
    ): List<DoubleArray> {
        val outer = floor(count * 0.7 + 0.5).toInt()
        val lean = StrictMath.atan2(tangent.y, tangent.x)
        val cosLean = StrictMath.cos(lean)
        val sinLean = StrictMath.sin(lean)
        return List(count) { i ->
            val inner = i >= outer
            val turn = if (inner) (i - outer) * 2.3 + 1.1 else (i.toDouble() / outer) * 6.2832
            val q = lean + turn + (sineHash(seed, 30 + i) - 0.5) * 0.6
            val ring =
                if (inner) radius * (0.3 + 0.3 * sineHash(seed, 50 + i)) else radius * (1.0 + 0.1 * sineHash(seed, 60 + i))
            val cos = StrictMath.cos(q)
            val sin = StrictMath.sin(q)
            val x = seat.x + cos * ring * 1.3 * cosLean - sin * ring * 0.85 * sinLean
            val y = seat.y + cos * ring * 1.3 * sinLean + sin * ring * 0.85 * cosLean
            val heading = StrictMath.atan2(seat.y - y, seat.x - x) + (sineHash(seed, 80 + i) - 0.5) * (if (inner) 2.6 else 1.0)
            val length = if (inner) 0.7 + 0.35 * sineHash(seed, 90 + i) else 0.72 + 0.62 * sineHash(seed, 90 + i)
            doubleArrayOf(x, y, heading, radius * length)
        }
    }
}
