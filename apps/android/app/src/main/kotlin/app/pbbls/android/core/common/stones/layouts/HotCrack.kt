package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.Memory
import app.pbbls.android.core.common.stones.Placement
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.SIGN_FLOOR
import app.pbbls.android.core.common.stones.StoneField
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.StonePolarity
import app.pbbls.android.core.common.stones.pairRows
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.sineHash
import app.pbbls.android.core.common.stones.smoothstep
import kotlin.math.PI
import kotlin.math.abs

private fun chance(
    seed: Int,
    i: Int,
) = sineHash(seed.toDouble(), i, 91.7, 47.31)

/** How far [t] is into the pool around [peak]: 1 at its middle. */
private fun pool(
    t: Double,
    peak: Double,
): Double {
    val d = (t - peak) / 0.17
    return StrictMath.exp(-(d * d))
}

/** Kept free above the upper lip. */
private const val GAP = 0.085

/** On this stone a sign below this scale looks lost: it gets a better seat, and at most the size of its neighbours. */
private const val SMALL_SIGN = 0.35
private const val ROOMY_SIGN = 0.4

private const val MAX_PLANS = 64

/** A point of the crack. The crack goes down when the sign lacks room, and the fork starts on a point of the course. */
private class Knot(
    val x: Double,
    var y: Double,
)

/** Where the crack passes at some x. */
private class Passage(
    val y: Double,
    /** Position along the course, 0 to 1. */
    val at: Double,
    val heading: Double,
)

/** The crack's course and its fork. */
private class Crack(
    val size: StoneIntensity,
    val course: List<Knot>,
    /** Empty, or four points. The first one is the course's own. */
    val fork: List<Knot>,
    var y0: Double,
    val slope: Double,
    /** Where the wound swells (large) and which side it leans to. */
    val peak: Double,
    val side: Int,
) {
    fun along(x: Double): Passage? {
        for (i in 0 until course.size - 1) {
            val a = course[i]
            val b = course[i + 1]
            if ((x - a.x) * (x - b.x) <= 0) {
                return Passage(
                    y = a.y + ((b.y - a.y) * (x - a.x)) / (b.x - a.x),
                    at = (i + (x - a.x) / (b.x - a.x)) / (course.size - 1),
                    heading = StrictMath.atan2(b.y - a.y, b.x - a.x),
                )
            }
        }
        return null
    }

    /** The half-width factor along the crack. Mirrored in the shader (fisW). */
    fun profile(t: Double): Double =
        when (size) {
            StoneIntensity.SMALL -> 1.3 * StrictMath.pow(maxOf(0.0, StrictMath.sin(PI * t)), 0.65)
            StoneIntensity.MEDIUM -> 0.12 + smoothstep(0.0, 0.55, if (side < 0) 1 - t else t)
            StoneIntensity.LARGE -> 0.62 + 1.05 * pool(t, peak)
        }

    fun sink(by: Double) {
        for (knot in course + fork.drop(1)) knot.y -= by
        y0 -= by
    }
}

private class CrackPlan(
    val options: PlacementOptions,
    /** None without a sign. */
    val placement: Placement?,
    val crack: Crack,
    val width: Double,
)

private data class CrackKey(
    val size: StoneIntensity,
    val polarity: StonePolarity,
    val sign: String?,
    val seed: Int,
    /** Small enough for a list, where the crack is drawn wider. */
    val list: Boolean,
)

/** Where a crystal may stand. */
private class CrackSeat(
    val x: Double,
    val y: Double,
    val heading: Double,
    val at: Double,
    val score: Double,
)

/**
 * Hot crack, for a very strong hard moment with anger: a crack lit from inside, and a sign in the calm field above it.
 * The layout of `packages/stones/src/concepts/hot-crack.ts`. The small and medium cracks are the engine's own: the rule
 * gives this matter to large stones only.
 */
internal class HotCrack : MaterialLayout {
    private val plans = Memory<CrackKey, CrackPlan>(MAX_PLANS)

    override val stroke = 0.028

    override fun placement(input: LayoutInput): PlacementOptions = planOf(input).options

    private fun planOf(input: LayoutInput): CrackPlan {
        val list = input.px < 70
        val key = input.spec.run { CrackKey(size, polarity, sign?.key, seed, list) }
        return plans.remember(key) { makePlan(input, list) }
    }

    /**
     * Rows: 0 number of free ends, 1 to 15 the ends, 16 header, 17 to 22 the crack, 23 and 24 the fork, 25 crust root,
     * 26 crystal root, 27 the crack's line, 28 the pool.
     */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val plan = planOf(input)
        val crack = plan.crack
        val course = crack.course
        val fork = crack.fork
        val field = input.field
        val sign = input.spec.sign
        val placement = plan.placement
        val ends =
            if (sign != null && placement != null) sign.ends.take(28).map { placedPoint(placement, it) } else emptyList()
        val far = Pt(9.0, 9.0)
        val out = mutableListOf(doubleArrayOf(0.0, 0.0, ends.size.toDouble(), 0.0))
        out += pairRows(List(30) { ends.getOrElse(it) { far } })
        out += doubleArrayOf(course.size.toDouble(), plan.width, fork.size.toDouble(), 0.0)
        for (i in 0 until 11 step 2) out += knotRow(course, i)
        for (i in 0 until 4 step 2) out += knotRow(fork, i)

        // The third feeling grows out of the lower wall, the second crusts the lips beside it.
        val seats = crackSeats(plan, field)
        val root = seats.firstOrNull() ?: CrackSeat(field.centre.x, crack.y0 - plan.width, 0.0, 0.5, 0.0)
        val crust = seats.find { abs(it.x - root.x) > 0.3 } ?: root
        val reach =
            when (input.spec.size) {
                StoneIntensity.SMALL -> 0.25
                StoneIntensity.MEDIUM -> 0.33
                StoneIntensity.LARGE -> 0.39
            }
        out += doubleArrayOf(crust.x, crust.y, crust.at, 0.0)
        out += doubleArrayOf(root.x, root.y, reach, root.heading)
        out += doubleArrayOf(field.centre.x, crack.y0, crack.slope, 0.0)
        out += doubleArrayOf(crack.peak, crack.side.toDouble(), 0.0, 0.0)
        return out
    }
}

/** Two points of a line in a row, the last one twice when it is alone. */
private fun knotRow(
    knots: List<Knot>,
    i: Int,
): DoubleArray {
    val a = knots.getOrNull(i) ?: return doubleArrayOf(9.0, 9.0, 9.0, 9.0)
    val b = knots.getOrElse(i + 1) { a }
    return doubleArrayOf(a.x, a.y, b.x, b.y)
}

/** The seats on the lower wall, the best first. */
private fun crackSeats(
    plan: CrackPlan,
    field: StoneField,
): List<CrackSeat> {
    val crack = plan.crack
    val first = crack.course.first().x
    val last = crack.course.last().x
    val out = mutableListOf<CrackSeat>()
    for (k in 0..30) {
        val x = first + (last - first) * (0.1 + (0.8 * k) / 30)
        val passage = crack.along(x) ?: continue
        val half = plan.width * crack.profile(passage.at)
        val y = passage.y - half * 0.78
        val depth = field.at(x, y)
        if (depth < 0.07) continue
        // Wide enough, inside the stone, not on the hottest of the pool nor on the fork.
        val score =
            minOf(half, 0.14) * 3 +
                minOf(depth, 0.2) -
                (if (crack.size == StoneIntensity.LARGE) maxOf(0.0, 0.28 - abs(passage.at - crack.peak)) * 1.4 else 0.0) -
                (if (crack.fork.isNotEmpty()) maxOf(0.0, 0.2 - abs(x - crack.fork[0].x)) * 1.5 else 0.0)
        out += CrackSeat(x, y, passage.heading, passage.at, score)
    }
    return out.sortedByDescending { it.score }
}

/** The crack first (its course depends on the size and the seed), then the drawing in the calm field above it. */
private fun makePlan(
    input: LayoutInput,
    list: Boolean,
): CrackPlan {
    val field = input.field
    val sign = input.spec.sign
    val x = field.centre.x
    var bottom = 0.0
    while (bottom > -1.4 && field.at(x, bottom) > 0) bottom -= 0.02
    var top = 0.0
    while (top < 1.4 && field.at(x, top) > 0) top += 0.02
    val seed = if (input.spec.seed == 0) 1 else input.spec.seed
    val crack =
        when (input.spec.size) {
            StoneIntensity.SMALL -> smallCrack(field, seed, bottom, top - bottom)
            StoneIntensity.MEDIUM -> mediumCrack(field, seed, bottom, top - bottom)
            StoneIntensity.LARGE -> largeCrack(field, seed, bottom, top - bottom)
        }
    val width =
        when (input.spec.size) {
            StoneIntensity.SMALL -> if (list) 0.118 else 0.095
            StoneIntensity.MEDIUM -> if (list) 0.125 else 0.112
            StoneIntensity.LARGE -> if (list) 0.135 else 0.125
        }
    if (sign == null) return CrackPlan(PlacementOptions(margin = 0.2, max = 0.56), null, crack, width)
    val (options, placement) = seatSign(input, crack, top)
    return CrackPlan(options, placement, crack, width)
}

private fun sideOf(seed: Int) = if (chance(seed, 7) < 0.5) -1 else 1

/** Whether the crack climbs or falls to the right. */
private fun climbOf(seed: Int) = if (chance(seed, 11) < 0.5) -1 else 1

/** The jag of the course's point [i]. */
private fun kink(
    seed: Int,
    i: Int,
    most: Double,
) = (if (i % 2 == 1) 1 else -1) * (0.01 + most * chance(seed, i + 3))

/** One short hot slit, closed at both ends, off to one side and leaning. */
private fun smallCrack(
    field: StoneField,
    seed: Int,
    bottom: Double,
    height: Double,
): Crack {
    val c0 = field.centre.x
    val side = sideOf(seed)
    var y0 = bottom + height * (0.23 + 0.07 * (chance(seed, 13) - 0.5))
    val slope = climbOf(seed) * (0.22 + 0.34 * chance(seed, 1))
    var cx = c0 + side * (0.16 + 0.26 * chance(seed, 2))
    var length = 0.95 + 0.14 * chance(seed, 4)
    var tries = 0
    while (tries < 20) {
        val rise = (slope * length) / 2
        if (field.at(cx - length / 2, y0 - rise) > 0.09 && field.at(cx + length / 2, y0 + rise) > 0.09) break
        length *= 0.965
        cx += (c0 - cx) * 0.08
        y0 += 0.006
        tries++
    }
    val course =
        List(9) { i ->
            val x = cx - length / 2 + length * (i / 8.0)
            Knot(x, y0 + slope * (x - cx) + kink(seed, i, 0.04))
        }
    y0 -= slope * (cx - c0)
    return Crack(StoneIntensity.SMALL, course, emptyList(), y0, slope, peak = 0.5, side)
}

/** Open at one rim, dying inside the stone, forking on the way. */
private fun mediumCrack(
    field: StoneField,
    seed: Int,
    bottom: Double,
    height: Double,
): Crack {
    val c0 = field.centre.x
    val side = sideOf(seed)
    val climb = climbOf(seed)
    val y0 = bottom + height * (0.3 + 0.11 * (chance(seed, 13) - 0.5))
    val slope = climb * (0.08 + 0.34 * chance(seed, 1))

    fun at(x: Double) = y0 + slope * (x - c0)

    var rim = side * 1.4
    while (rim * side > 0 && field.at(rim, at(rim)) < 0) rim -= side * 0.02
    val x0 = if (side < 0) rim - 0.08 else rim - 1.22
    val x1 = if (side < 0) rim + 1.22 else rim + 0.08
    val course =
        List(10) { i ->
            val t = i / 9.0
            val x = x0 + (x1 - x0) * t
            Knot(x, at(x) + kink(seed, i, 0.035) + climb * 0.045 * StrictMath.sin(PI * t))
        }
    // The fork opens away from the rim, downward: the stem and its two arms make a Y.
    val from = course[if (side < 0) 4 else 5]
    val fork =
        listOf(
            from,
            Knot(from.x - side * 0.19, from.y - 0.15),
            Knot(from.x - side * 0.31, from.y - 0.34),
            Knot(from.x - side * 0.5, from.y - 0.47),
        )
    return Crack(StoneIntensity.MEDIUM, course, fork, y0, slope, peak = 0.5, side)
}

/** The deep one: rim to rim, sagging or arched, swelling into a pool. */
private fun largeCrack(
    field: StoneField,
    seed: Int,
    bottom: Double,
    height: Double,
): Crack {
    val c0 = field.centre.x
    val side = sideOf(seed)
    val y0 = bottom + height * (0.245 + 0.11 * (chance(seed, 13) - 0.5))
    val slope = climbOf(seed) * (0.17 + 0.3 * chance(seed, 1))
    val peak = (if (side < 0) 0.3 else 0.66) + 0.06 * chance(seed, 5)
    val bend = (if (chance(seed, 9) < 0.5) -1 else 1) * (0.05 + 0.1 * chance(seed, 15))
    val course =
        List(11) { i ->
            val t = i / 10.0
            val x = -1.25 + 2.5 * t
            Knot(
                x,
                y0 +
                    slope * (x - c0) +
                    kink(seed, i, 0.045) +
                    (chance(seed, i + 20) - 0.5) * 0.07 -
                    bend * StrictMath.sin(PI * (t * 1.6 - 0.3)) -
                    0.055 * pool(t, peak),
            )
        }
    val from = course[if (side < 0) 7 else 3]
    val fork =
        listOf(
            from,
            Knot(from.x - side * 0.1, from.y - 0.13),
            Knot(from.x - side * 0.07, from.y - 0.27),
            Knot(from.x - side * 0.2, from.y - 0.5),
        )
    return Crack(StoneIntensity.LARGE, course, fork, y0, slope, peak, side)
}

/** The drawing: as large as it can be while staying clear of the upper lip. It may push the crack down. */
private fun seatSign(
    input: LayoutInput,
    crack: Crack,
    top: Double,
): Pair<PlacementOptions, Placement> {
    val field = input.field
    val c0 = field.centre.x
    val large = crack.size == StoneIntensity.LARGE
    // Placed against the large view's crack, so it has one place and one size at every size.
    val width =
        when (crack.size) {
            StoneIntensity.SMALL -> 0.095
            StoneIntensity.MEDIUM -> 0.112
            StoneIntensity.LARGE -> 0.125
        }

    /** The highest point of the wound under a span. */
    fun ceiling(
        a: Double,
        b: Double,
    ): Double {
        var highest = -9.0
        for (k in 0..24) {
            val x = a + ((b - a) * k) / 24
            val passage = crack.along(x) ?: continue
            if (field.at(x, passage.y) > -0.05) highest = maxOf(highest, passage.y + width * crack.profile(passage.at))
        }
        return highest
    }

    fun clearOfLip(placed: Placement) = placed.c.y - placed.ey > ceiling(placed.c.x - placed.ex, placed.c.x + placed.ex) + GAP * 0.5

    val clear = maxOf(ceiling(c0 - 0.45, c0 + 0.45), crack.y0) + GAP
    val room = top - clear
    val cy = clear + room * 0.46
    var max = minOf(if (large) 0.46 else 0.48, room * 0.66)
    var options = PlacementOptions(margin = 0.15, max, centre = Pt(c0, cy))
    var placement = input.place(options)
    for (k in 1 until 16) {
        if (clearOfLip(placement)) break
        max *= 0.955
        options = PlacementOptions(margin = 0.15, max, centre = Pt(c0, cy + k * 0.012))
        placement = input.place(options)
    }

    // That seat is high, where the stone is narrow: a square drawing ends up tiny in a wide empty field.
    // It then comes down toward the crack, and if that is not enough the crack goes down too.
    var sunk = 0
    while (large && placement.s < SMALL_SIGN) {
        var y = cy + 0.04
        while (y > crack.y0) {
            for (wanted in doubleArrayOf(ROOMY_SIGN, SMALL_SIGN)) {
                val tried = PlacementOptions(margin = 0.15, max = wanted, centre = Pt(c0, y))
                val there = input.place(tried)
                if (there.s > placement.s && clearOfLip(there)) {
                    placement = there
                    options = tried
                }
            }
            y -= 0.04
        }
        // Four steps for comfort, more only for a sign that is still under the floor.
        if (sunk >= 4 && placement.s >= SIGN_FLOOR * 0.99) break
        if (sunk == 12) break
        if (placement.s < SMALL_SIGN) crack.sink(0.03)
        sunk++
    }
    return options to placement
}
