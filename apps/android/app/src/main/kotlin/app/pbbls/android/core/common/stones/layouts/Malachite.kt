package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.common.stones.StoneField
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.hypot
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.sineHash
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private class Eye(
    val e: Pt,
    val r: Double,
)

private fun hash(
    a: Int,
    b: Int,
) = sineHash(a.toDouble(), b, 12.9898, 78.233)

/** Which side the eyes grow on; the drawing is pushed to the other one. */
private fun eyeAngle(seed: Int): Double =
    doubleArrayOf(3.9, 5.5, 0.75, 2.4, 4.3, 0.45)[floor(hash(seed, 1) * 6).toInt()] + (hash(seed, 2) - 0.5) * 0.5

/** The placed drawing as closely spaced points. */
private fun drawingPoints(
    input: LayoutInput,
    options: (LayoutInput) -> PlacementOptions,
): List<Pt> {
    val sign = input.spec.sign ?: return emptyList()
    val placement = input.place(options(input))
    val out = mutableListOf<Pt>()
    for (stroke in sign.strokes) {
        for (i in 1 until stroke.size / 2) {
            val a = placedPoint(placement, Pt(stroke[2 * i - 2], stroke[2 * i - 1]))
            val b = placedPoint(placement, Pt(stroke[2 * i], stroke[2 * i + 1]))
            val steps = maxOf(1, ceil(hypot(b.x - a.x, b.y - a.y) / 0.015).toInt())
            for (k in 0..steps) out += Pt(a.x + ((b.x - a.x) * k) / steps, a.y + ((b.y - a.y) * k) / steps)
        }
    }
    return out
}

/** Evenly spread samples, so the bake knows where the drawing is far beyond its own box. */
private fun spread(
    points: List<Pt>,
    count: Int,
): List<Pt> {
    if (points.isEmpty()) return List(count) { Pt(9.0, 9.0) }
    val first = points[0]
    val out = mutableListOf(first)
    val distances = DoubleArray(points.size) { hypot(points[it].x - first.x, points[it].y - first.y) }
    while (out.size < count) {
        var furthest = 0
        // The first of two that are equally far, whatever a sine does to their last bits.
        for (i in 1 until distances.size) if (distances[i] > distances[furthest] + 1e-9) furthest = i
        val next = points[furthest]
        out += next
        for (i in distances.indices) distances[i] = minOf(distances[i], hypot(points[i].x - next.x, points[i].y - next.y))
    }
    return out
}

private class Seat(
    val at: Pt,
    /** Distance to the rim. */
    val rim: Double,
    /** Distance to the drawing. */
    val clear: Double,
    val angle: Double,
)

/** Everywhere an eye may open: inside the stone and clear of the drawing. */
private fun seats(
    field: StoneField,
    drawing: List<Pt>,
): List<Seat> {
    fun clearOf(
        x: Double,
        y: Double,
    ): Double {
        var nearest = 2.0
        for (q in drawing) nearest = minOf(nearest, hypot(q.x - x, q.y - y))
        return nearest
    }

    val out = mutableListOf<Seat>()
    var x = -1.0
    while (x <= 1.001) {
        var y = -1.0
        while (y <= 1.001) {
            val rim = field.at(x, y)
            val clear = if (rim < 0.03) 0.0 else clearOf(x, y)
            if (clear >= 0.2) out += Seat(Pt(x, y), rim, clear, StrictMath.atan2(y - field.centre.y, x - field.centre.x))
            y += 0.04
        }
        x += 0.04
    }
    return out
}

private fun alignment(
    a: Double,
    b: Double,
) = StrictMath.cos(a - b)

/** On a small stone: one eye, as large as the room allows. */
private fun oneEye(
    seats: List<Seat>,
    start: Double,
): List<Eye> {
    var best: Eye? = null
    var bestScore = -1e9
    for (seat in seats) {
        val r = minOf(seat.rim / 1.05, (seat.clear - 0.07) / 1.12, 0.47)
        val score = r * 3 + 0.16 * alignment(seat.angle, start) - 0.7 * maxOf(0.0, seat.rim - r * 1.12)
        if (score > bestScore) {
            bestScore = score
            best = Eye(seat.at, r)
        }
    }
    return listOfNotNull(best)
}

/** On the others: unequal eyes, each one leaning on those before it. */
private fun manyEyes(
    seats: List<Seat>,
    start: Double,
    medium: Boolean,
): List<Eye> {
    val radii = if (medium) doubleArrayOf(0.56, 0.46) else doubleArrayOf(0.5, 0.4, 0.33, 0.27, 0.23)
    val turns = if (medium) doubleArrayOf(-0.25, 0.55) else doubleArrayOf(0.0, 0.85, -0.8, 1.6, -1.5)
    val out = mutableListOf<Eye>()
    radii.forEachIndexed { i, target ->
        var best: Eye? = null
        var bestScore = -1e9
        for (seat in seats) {
            val r = minOf(target, (seat.clear - 0.09) / 1.1)
            if (r < 0.15) continue
            var nearest = 9.0
            var buried = 0
            for (eye in out) {
                val d = hypot(seat.at.x - eye.e.x, seat.at.y - eye.e.y)
                nearest = minOf(nearest, d / (r + eye.r))
                if (d < maxOf(r, eye.r) * 0.85) buried = 1
            }
            val score =
                r * 2.6 +
                    0.45 * alignment(seat.angle, start + turns[i]) -
                    1.1 * abs(seat.rim - r * (if (medium) 0.72 else 0.55)) -
                    (if (i > 0) 2.4 * abs(nearest - (if (medium) 0.86 else 0.8)) else 0.0) -
                    buried * 3
            if (score > bestScore) {
                bestScore = score
                best = Eye(seat.at, r)
            }
        }
        if (best != null && bestScore > -1.5) out += best
    }
    return out
}

private fun eyes(
    input: LayoutInput,
    drawing: List<Pt>,
): List<Eye> {
    val centre = input.field.centre
    val start = eyeAngle(input.spec.seed)
    val seats = seats(input.field, drawing)
    val found =
        when (input.spec.size) {
            StoneIntensity.SMALL -> oneEye(seats, start)
            StoneIntensity.MEDIUM -> manyEyes(seats, start, medium = true)
            StoneIntensity.LARGE -> manyEyes(seats, start, medium = false)
        }
    return found.ifEmpty {
        listOf(Eye(Pt(centre.x + StrictMath.cos(start) * 0.7, centre.y + StrictMath.sin(start) * 0.5), 0.24))
    }
}

/** One healed fracture: a chord that misses the drawing. Its normal, then its offset. */
private fun fracture(
    input: LayoutInput,
    drawing: List<Pt>,
): DoubleArray {
    val centre = input.field.centre
    val seed = input.spec.seed
    var best = doubleArrayOf(1.0, 0.0, 0.0)
    var bestScore = Double.NEGATIVE_INFINITY
    for (k in 0 until 16) {
        val angle = (k / 16.0) * 6.2831853 + hash(seed, 11) * 0.4
        val nx = StrictMath.cos(angle)
        val ny = StrictMath.sin(angle)
        var shift = 0.22
        while (shift <= 0.62) {
            val offset = nx * centre.x + ny * centre.y + shift
            var clearance = 9.0
            for (q in drawing) clearance = minOf(clearance, abs(q.x * nx + q.y * ny - offset))
            val score = minOf(clearance, 0.2) * 3 - abs(shift - 0.4) + 0.22 * hash(seed + k, 13)
            if (score > bestScore) {
                bestScore = score
                best = doubleArrayOf(nx, ny, offset)
            }
            shift += 0.04
        }
    }
    return best
}

/** Worn chips bitten out of the outline. */
private fun chips(input: LayoutInput): List<DoubleArray> {
    val points = input.field.points
    val centre = input.field.centre
    val seed = input.spec.seed
    val start = hash(seed, 21) * 6.28
    return listOf(0.0 to 0.17, 2.2 to 0.11, 3.9 to 0.135).mapIndexed { i, (turn, radius) ->
        val angle = start + turn + (hash(seed, 22 + i) - 0.5) * 0.7
        val dx = StrictMath.cos(angle)
        val dy = StrictMath.sin(angle)
        var at = points[0]
        var most = -9.0
        for (p in points) {
            val x = p.x - centre.x
            val y = p.y - centre.y
            val length = hypot(x, y)
            val along = (x * dx + y * dy) / (if (length == 0.0) 1.0 else length)
            if (along > most) {
                most = along
                at = p
            }
        }
        val r = radius * (if (input.spec.size == StoneIntensity.SMALL) 0.85 else 1.0)
        doubleArrayOf(at.x + dx * r * 0.62, at.y + dy * r * 0.62, r, hash(seed, 30 + i) * 40)
    }
}

/** The eye the hand kept most of. */
private fun heartOf(
    found: List<Eye>,
    field: StoneField,
): Int {
    var heart = 0
    var heartScore = -9.0
    found.forEachIndexed { i, eye ->
        val score = minOf(field.at(eye.e.x, eye.e.y), eye.r * 0.7) + eye.r * 0.6
        if (score > heartScore) {
            heartScore = score
            heart = i
        }
    }
    return heart
}

/**
 * Polished malachite, for heavy feelings in a good or an ordinary moment. The layout of
 * `packages/stones/src/concepts/malachite.ts`.
 */
internal object Malachite : MaterialLayout {
    override fun placement(input: LayoutInput): PlacementOptions {
        val angle = eyeAngle(input.spec.seed)
        val push =
            when (input.spec.size) {
                StoneIntensity.SMALL -> 0.17
                StoneIntensity.MEDIUM -> 0.13
                StoneIntensity.LARGE -> 0.11
            }
        return PlacementOptions(
            margin = 0.2,
            max = if (input.spec.size == StoneIntensity.SMALL) 0.47 else 0.5,
            centre = Pt(-StrictMath.cos(angle) * push, -StrictMath.sin(angle) * push),
        )
    }

    /** Eye count and families, five eyes, the heart and the fracture, a spare row, the drawing's samples, the chips. */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val drawing = drawingPoints(input, ::placement)
        val found = eyes(input, drawing)
        val emotions = input.spec.emotions
        val families = List(3) { StoneData.FAMILIES.indexOf(emotions[minOf(it, emotions.size - 1)].slug).toDouble() }
        val samples = spread(drawing, 42)
        val crack = fracture(input, drawing)
        val five =
            List(5) { i ->
                found.getOrNull(i)?.let { doubleArrayOf(it.e.x, it.e.y, it.r, hash(input.spec.seed, i + 5) * 40) }
                    ?: doubleArrayOf(9.0, 9.0, 0.1, 0.0)
            }
        return listOf(doubleArrayOf(found.size.toDouble(), families[0], families[1], families[2])) +
            five +
            listOf(doubleArrayOf(heartOf(found, input.field).toDouble(), crack[0], crack[1], crack[2]), DoubleArray(4)) +
            List(21) { doubleArrayOf(samples[2 * it].x, samples[2 * it].y, samples[2 * it + 1].x, samples[2 * it + 1].y) } +
            chips(input)
    }
}
