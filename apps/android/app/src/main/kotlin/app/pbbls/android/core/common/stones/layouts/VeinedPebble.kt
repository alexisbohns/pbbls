package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.FIELD_SIDE
import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.Memory
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.PlanKey
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.cellOf
import app.pbbls.android.core.common.stones.hypot
import app.pbbls.android.core.common.stones.pairRows
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.planKey
import app.pbbls.android.core.common.stones.sineHash
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sign
import kotlin.math.sqrt

private const val DEGREES = PI / 180

/** How far up the dome a unit of membrane reaches; the shader uses the same. */
private const val DEPTH_SCALE = 0.55

/** A point on the dome, or a direction. */
private class Pt3(
    val x: Double,
    val y: Double,
    val z: Double,
) {
    fun dot(o: Pt3) = x * o.x + y * o.y + z * o.z
}

/** A cell of the stone's face, and how far it is from the rim. */
private class FacePoint(
    val at: Pt3,
    val rim: Double,
)

/** A vein as planned: heading in degrees, half width, how much it branches. */
private class VeinPlan(
    val heading: Double,
    val width: Double,
    val branching: Double,
)

/** A vein as placed: the plane n·p = c. */
private class Vein(
    val n: Pt3,
    val c: Double,
    val width: Double,
    /** How much face is left beyond it; negative when it barely shows. */
    val room: Double,
)

private class Attempt(
    val options: PlacementOptions,
    /** The drawing as points on the dome. */
    val sign: List<Pt3>,
    val ends: List<Pt>,
)

private class VeinedLayout(
    val options: PlacementOptions,
    val face: List<FacePoint>,
    val ends: List<Pt>,
    val plans: List<VeinPlan>,
    val veins: List<Vein>,
)

/** A try, and how far it is from reading well. */
private class Found(
    val quality: Double,
    val bad: Double,
    val attempt: Attempt,
    val veins: List<Vein>,
)

/** The main vein may pass anywhere around the sign; the other crosses it at its own angle. */
private fun plansOf(
    size: StoneIntensity,
    seed: Double,
): List<VeinPlan> {
    val heading = sineHash(seed, 1) * 360
    val turn = if (sineHash(seed, 2) < 0.5) -1 else 1
    val x0 = sineHash(seed, 20)
    val x1 = sineHash(seed, 21)
    return when (size) {
        StoneIntensity.SMALL -> listOf(VeinPlan(heading, 0.036, if (x0 < 0.35) 0.3 else 0.0))
        StoneIntensity.MEDIUM -> listOf(VeinPlan(heading, 0.052, 0.32), VeinPlan(heading + turn * (48 + 40 * x1), 0.028, 0.0))
        StoneIntensity.LARGE -> listOf(VeinPlan(heading, 0.1, 0.42), VeinPlan(heading + turn * (52 + 34 * x1), 0.047, 0.3))
    }
}

private val DUO_NUDGES = intArrayOf(0, 14, -14, 28, -28, 45, -45)
private val NUDGES = intArrayOf(0, 12, -12, 24, -24, 38, -38, 55, -55, 75, -75)
private val CROSSINGS = intArrayOf(0, -12, 12, -24, 24)

/** The plane that leans by [nz] and heads to [angle], in radians. */
private fun planeNormal(
    angle: Double,
    nz: Double,
): Pt3 {
    val x = StrictMath.cos(angle)
    val y = StrictMath.sin(angle)
    val length = hypot(x, y, nz)
    return Pt3(x / length, y / length, nz / length)
}

/** Finds the seat of the sign and of the veins of one stone. */
private class VeinSearch(
    private val input: LayoutInput,
) {
    private val field = input.field
    private val size = input.spec.size
    private val seed = input.spec.seed.toDouble()
    private val sign = input.spec.sign
    private val density = sign?.density ?: 0.0
    private val duo = input.spec.emotions.size > 1
    private val plans = plansOf(size, seed)
    private val face =
        buildList {
            var x = -1.0
            while (x <= 1) {
                var y = -1.0
                while (y <= 1) {
                    val rim = field.at(x, y)
                    if (rim > 0.012) add(FacePoint(onDome(x, y), rim))
                    y += 0.045
                }
                x += 0.045
            }
        }

    private fun onDome(
        x: Double,
        y: Double,
    ) = Pt3(x, y, DEPTH_SCALE * sqrt(maxOf(0.0, field.membrane[cellOf(y) * FIELD_SIDE + cellOf(x)].toDouble())))

    /** Tries smaller signs and turned veins until both read. */
    fun find(): VeinedLayout {
        val first =
            when (size) {
                StoneIntensity.SMALL -> 0.45
                StoneIntensity.MEDIUM -> 0.46
                StoneIntensity.LARGE -> 0.39
            } + 0.07 * density
        val scales = if (duo) doubleArrayOf(0.45, 0.4, 0.35, 0.31) else doubleArrayOf(first, first - 0.05, first - 0.09)
        val turns = if (duo) intArrayOf(0, 40, -40, 90, -90, 150) else intArrayOf(0)
        var best: Found? = null
        for (scale in scales) {
            for (turn in turns) {
                val found = tryAt(scale, turn)
                if (best == null || found.quality > best.quality) best = found
                if (found.bad < 0.01) break
            }
            if (best != null && best.bad < 0.01) break
        }
        val found = checkNotNull(best) { "stones: no layout for the veins" }
        return VeinedLayout(found.attempt.options, face, found.attempt.ends, plans, found.veins)
    }

    private fun tryAt(
        scale: Double,
        turn: Int,
    ): Found {
        val push =
            when {
                duo -> 0.17
                size == StoneIntensity.LARGE -> 0.19
                else -> 0.13
            }
        val attempt = attempt(scale + (if (duo) 0.04 * density else 0.0), push, turn)
        var widen = 1.0
        if (duo) {
            // The main vein widens until the two cover a fifth of the face.
            var low = 0.6
            var high = 7.0
            repeat(9) {
                val middle = (low + high) / 2
                if (coverage(place(attempt, middle, turn)) < 0.2) low = middle else high = middle
            }
            widen = low
        }
        val veins = place(attempt, widen, turn)
        val covered = coverage(veins)
        val bad = maxOf(0.0, -veins[0].room) * 3 + maxOf(0.0, 0.18 - covered) * (if (duo) 4 else 0)
        return Found(-bad + scale * 0.25 - abs(turn) * 0.0002, bad, attempt, veins)
    }

    /** The sign, pushed away from where the veins lean. */
    private fun attempt(
        maxScale: Double,
        push: Double,
        turn: Int,
    ): Attempt {
        var mx = 0.0
        var my = 0.0
        for (plan in plans.take(if (duo) 1 else 2)) {
            val a = (plan.heading + turn) * DEGREES
            mx += StrictMath.cos(a) * plan.width
            my += StrictMath.sin(a) * plan.width
        }
        val length = hypot(mx, my).let { if (it == 0.0) 1.0 else it }
        val options =
            PlacementOptions(
                margin = 0.17 - 0.03 * density,
                max = maxScale,
                centre = Pt(field.centre.x - (mx / length) * push, field.centre.y - (my / length) * push),
            )
        if (sign == null) return Attempt(options, emptyList(), emptyList())
        val placement = input.place(options)
        val points = mutableListOf<Pt3>()
        val ends = mutableListOf<Pt>()
        for (stroke in sign.strokes) {
            val count = stroke.size / 2

            fun point(i: Int) = Pt(stroke[2 * i], stroke[2 * i + 1])

            // The whole strokes, not only their points: an arrow has very few.
            var last = placedPoint(placement, point(0))
            points += onDome(last.x, last.y)
            for (i in 1 until count) {
                val p = placedPoint(placement, point(i))
                val step = hypot(p.x - last.x, p.y - last.y)
                if (step < 0.045 && i < count - 1) continue
                val pieces = maxOf(1, ceil(step / 0.055).toInt())
                for (k in 1..pieces) {
                    points += onDome(last.x + ((p.x - last.x) * k) / pieces, last.y + ((p.y - last.y) * k) / pieces)
                }
                last = p
            }
            val a = point(0)
            val b = point(count - 1)
            if (hypot(a.x - b.x, a.y - b.y) > 4) {
                ends += placedPoint(placement, a)
                ends += placedPoint(placement, b)
            }
        }
        return Attempt(options, points, ends)
    }

    /** Places every vein, the main one scaled by [widen], keeping each clear of the sign. */
    private fun place(
        attempt: Attempt,
        widen: Double,
        turn: Int,
    ): List<Vein> {
        val placed = plans.indices.map { k -> placeOne(attempt, k, widen, turn) }
        if (placed.size < 2) return placed
        return listOf(placed[0], cross(placed[0], placed[1], attempt))
    }

    private fun placeOne(
        attempt: Attempt,
        k: Int,
        widen: Double,
        turn: Int,
    ): Vein {
        val plan = plans[k]
        val main = k == 0
        val wide = duo && main
        val w = if (wide) plan.width * widen else plan.width
        val nz = -(if (main) 0.5 else 0.28) * (0.4 + 1.1 * sineHash(seed, 5 + k))
        val rim =
            when (size) {
                StoneIntensity.SMALL -> 0.05
                StoneIntensity.MEDIUM -> 0.08
                StoneIntensity.LARGE -> 0.15
            }
        var best: Vein? = null
        for (nudge in if (wide) DUO_NUDGES else NUDGES) {
            val n = planeNormal((plan.heading + turn + nudge) * DEGREES, nz)
            var signReach = if (attempt.sign.isEmpty()) 0.25 else -9.0
            for (q in attempt.sign) signReach = maxOf(signReach, n.dot(q))
            var faceReach = -9.0
            for (q in face) if (!main || q.rim > rim) faceReach = maxOf(faceReach, n.dot(q.at))
            // Nearest the sign the vein may run.
            val near = signReach + w + (if (main && !duo) 0.11 else 0.085)
            val visible = minOf(2 * w, 0.22)
            val room = faceReach - (near - w) - visible - (if (main) 0.1 else 0.06) - abs(nudge) * 0.0006
            val slack = maxOf(0.0, faceReach - near - w - 0.12)
            val c = near + slack * (if (wide) 0.1 else sineHash(seed, 30 + k) * 0.45)
            if (best == null || room > best.room) best = Vein(n, c, w, room)
            if (room > 0) break
        }
        return checkNotNull(best) { "stones: no seat for a vein" }
    }

    /** The younger vein, aimed at a point of the lode well inside the face, and clear of the sign. As it was if none is. */
    private fun cross(
        main: Vein,
        younger: Vein,
        attempt: Attempt,
    ): Vein {
        val w = younger.width
        val lode = face.filter { it.rim > 0.15 && abs(main.n.dot(it.at) - main.c) < maxOf(0.02, main.width * 0.45) }
        if (lode.isEmpty()) return younger
        val heading = StrictMath.atan2(main.n.y, main.n.x)
        val wanted = plans[1].heading - plans[0].heading
        val nz = -0.26 * (0.4 + 1.1 * sineHash(seed, 6))
        val chances = DoubleArray(7) { sineHash(seed, 50 + it) * 0.12 }
        // Only what lies far enough from the rim counts as shown.
        val shown = face.filter { it.rim > 0.07 }
        var best: Vein? = null
        var bestScore = 0.0
        for (nudge in CROSSINGS) {
            for (flip in intArrayOf(1, -1)) {
                val n = planeNormal(heading + flip * wanted.sign * (abs(wanted) + nudge) * DEGREES, nz)
                val signDepths = DoubleArray(attempt.sign.size) { n.dot(attempt.sign[it]) }
                val shownDepths = DoubleArray(shown.size) { n.dot(shown[it].at) }
                for (i in lode.indices step 2) {
                    val c = n.dot(lode[i].at)
                    var clearance = 9.0
                    for (depth in signDepths) clearance = minOf(clearance, abs(depth - c))
                    if (clearance < w + 0.075) continue
                    val cells = shownDepths.count { abs(it - c) < w }
                    val score =
                        minOf(lode[i].rim, 0.3) * 3 +
                            minOf((cells * 0.045 * 0.045) / (2 * w), 1.4) +
                            minOf(clearance, 0.22) -
                            abs(nudge) * 0.004 +
                            chances[i % 7]
                    if (best == null || score > bestScore) {
                        bestScore = score
                        best = Vein(n, c, w, room = 1.0)
                    }
                }
            }
        }
        return best ?: younger
    }

    /** Share of the face the veins cover. */
    private fun coverage(veins: List<Vein>): Double =
        face.count { q -> veins.any { abs(it.n.dot(q.at) - it.c) < it.width } }.toDouble() / face.size
}

private const val MAX_LAYOUTS = 64

/**
 * Veined river pebble, for an ordinary moment with only bright feelings: one quartz vein, or two that cross beside the
 * sign. The layout of `packages/stones/src/concepts/veined-pebble.ts`.
 */
internal class VeinedPebble : MaterialLayout {
    private val layouts = Memory<PlanKey, VeinedLayout>(MAX_LAYOUTS)

    override val stroke = 0.029

    override fun placement(input: LayoutInput): PlacementOptions = layoutOf(input).options

    private fun layoutOf(input: LayoutInput) = layouts.remember(planKey(input)) { VeinSearch(input).find() }

    /** Rows: each vein's plane and looks, 8 the count, 9 where the pocket sits, then the free stroke ends. */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val layout = layoutOf(input)
        val seed = input.spec.seed.toDouble()
        val out = mutableListOf<DoubleArray>()
        layout.veins.forEachIndexed { k, vein ->
            // A vein is never thinner than a list can show.
            val width = if (input.px < 60) maxOf(vein.width, 1.9 / input.px) else vein.width
            out += doubleArrayOf(vein.n.x, vein.n.y, vein.n.z, vein.c)
            out +=
                doubleArrayOf(
                    width,
                    sineHash(seed, 9 + k) * 40,
                    layout.plans[k].branching,
                    (sineHash(seed, 13 + k) - 0.5) * 0.6,
                )
        }
        while (out.size < 8) out += DoubleArray(4)
        out += doubleArrayOf(layout.veins.size.toDouble(), input.spec.sign?.density ?: 0.0, 0.0, 0.0)
        out += doubleArrayOf(pocket(layout, seed), 0.0, 0.0, 0.0)

        val ends = layout.ends
        val free =
            ends.filterIndexed { i, e ->
                ends.withIndex().all { (j, g) -> i == j || hypot(e.x - g.x, e.y - g.y) > 0.02 }
            }
        return out + pairRows(free.take(40))
    }

    /** Where the pocket sits on the lode (also where the glint rests): well inside the face, clear of the sign. */
    private fun pocket(
        layout: VeinedLayout,
        seed: Double,
    ): Double {
        val main = layout.veins[0]
        val n = main.n
        val length = hypot(n.x, n.y).let { if (it == 0.0) 1.0 else it }
        val tangent = Pt(n.y / length, -n.x / length)
        val onLode = layout.face.filter { abs(n.dot(it.at) - main.c - main.width * 0.35) < 0.04 }
        val deepest = onLode.maxOfOrNull { it.rim } ?: 0.0
        val good =
            onLode
                .filter { it.rim > minOf(0.2, deepest * 0.85) }
                .map { it.at.x * tangent.x + it.at.y * tangent.y }
                .sorted()
        return if (good.isEmpty()) 0.0 else good[floor(good.size * (0.25 + 0.5 * sineHash(seed, 41))).toInt()]
    }
}
