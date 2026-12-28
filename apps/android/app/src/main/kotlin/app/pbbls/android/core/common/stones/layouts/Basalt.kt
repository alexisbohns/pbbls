package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.Memory
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.PlanKey
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.SIGN_FLOOR
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.hypot
import app.pbbls.android.core.common.stones.pairRows
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.planKey
import app.pbbls.android.core.common.stones.samplesOf
import kotlin.math.floor

/** Park-Miller: the stone's own sequence of chance. */
private class Chance(
    private var state: Long,
) {
    fun next(): Double {
        state = (state * 16807) % 2147483647
        return state / 2147483647.0
    }
}

private class Wound(
    val options: PlacementOptions,
    /** Direction from the centre to the broken side. */
    val n: Pt,
    /** Distance of the break from the centre along n. */
    val off: Double,
    /** How far the outline reaches along n. */
    val reach: Double,
    /** Along the break. */
    val t: Pt,
    /** A point of the break. */
    val c: Pt,
    val lo: Double,
    val hi: Double,
    val flip: Boolean,
)

/** A side the stone may break on, and the sign that fits beside it. */
private class Candidate(
    val quality: Double,
    /** The sign's. */
    val scale: Double,
    val options: PlacementOptions,
    val n: Pt,
    val off: Double,
    val reach: Double,
)

private class Pick(
    val options: PlacementOptions,
    val quality: Double,
    val scale: Double,
)

/** A crystal's seat: where it stands, where it points, and how far along the break. */
private class CrystalSeat(
    val x: Double,
    val y: Double,
    val heading: Double,
    val k: Double,
)

private val ANGLES = doubleArrayOf(0.62, 2.45, -0.75, 1.05, 2.15, -2.35)

private const val MAX_WOUNDS = 64

/** The bigger of the two crystals, stone units. */
private const val CRYSTAL = 0.34

private fun square(value: Double) = value * value

/**
 * The rock that the mended basalt and the labradorite share: a broken basalt nodule whose wound and writing are laid
 * out together. The break takes one side, the drawing takes the other. The layout is the large view's at every size. A
 * port of `packages/stones/src/concepts/shared/basalt.ts`. The third emotion is the engine's own: no pebble has one.
 */
internal class Basalt {
    private val wounds = Memory<PlanKey, Wound>(MAX_WOUNDS)

    fun placement(input: LayoutInput): PlacementOptions = woundOf(input).options

    private fun woundOf(input: LayoutInput) = wounds.remember(planKey(input)) { findWound(input) }

    /**
     * Rows: 0 drawing and centre, 1 to 8 free stroke ends, 9, 10, 15 and 16 the break, 11 and 12 crystals of the third
     * feeling, 14 size, 17 to 25 broken faces, 26 to 31 the fracture line.
     */
    fun data(input: LayoutInput): MutableList<DoubleArray> {
        val wound = woundOf(input)
        val spec = input.spec
        val size = spec.size.ordinal
        val field = input.field
        val centre = field.centre
        val chance = Chance(spec.seed * 523L + 41)
        val out = MutableList(32) { doubleArrayOf(9.0, 9.0, 9.0, 9.0) }

        val sign = spec.sign
        val placement = sign?.let { input.place(wound.options) }
        val drawing = if (sign != null && placement != null) samplesOf(sign, 3).map { placedPoint(placement, it) } else emptyList()
        if (sign != null && placement != null) {
            pairRows(sign.ends.take(16).map { placedPoint(placement, it) }).forEachIndexed { i, row -> out[1 + i] = row }
        }

        // The chord, A to B.
        val c = wound.c
        val t = wound.t
        val n = wound.n
        val lo = if (wound.flip) wound.hi else wound.lo
        val hi = if (wound.flip) wound.lo else wound.hi
        val a = Pt(c.x + t.x * lo, c.y + t.y * lo)
        val b = Pt(c.x + t.x * hi, c.y + t.y * hi)
        val length = hypot(b.x - a.x, b.y - a.y)
        val u = Pt((b.x - a.x) / length, (b.y - a.y) / length)
        val stop = if (size == 2) 1.0 else 0.8
        out[9] = doubleArrayOf(n.x, n.y, wound.off, length)
        out[10] = doubleArrayOf(a.x, a.y, u.x, u.y)
        out[15] = doubleArrayOf(a.x, a.y, b.x, b.y)
        out[16] = doubleArrayOf(if (size > 0) 0.075 else 0.0, if (size == 2) 0.065 else 0.0, stop, 0.0)

        if (size > 0) {
            fractureLine(chance, a, u, n, length, stop, whole = size == 2).chunked(2).forEachIndexed { i, (p, q) ->
                out[26 + i] = doubleArrayOf(p.x, p.y, q.x, q.y)
            }
        }

        // Third feeling: one crystal and a small companion rooted in the lining of the wound.
        if (spec.emotions.size > 2) {
            val seats = if (size == 0) rimSeats(centre, wound) else breakSeats(a, u, n, length, stop, medium = size == 1)

            fun score(seat: CrystalSeat): Double {
                val x = seat.x + StrictMath.cos(seat.heading) * CRYSTAL * 0.6
                val y = seat.y + StrictMath.sin(seat.heading) * CRYSTAL * 0.6
                var gap = 9.0
                for (q in drawing) gap = minOf(gap, hypot(q.x - x, q.y - y))
                return minOf(field.at(x, y), 0.24) * 2 +
                    minOf(gap, 0.3) * 1.6 +
                    (if (size == 1) -seat.k * 0.5 else 0.0) +
                    chance.next() * 0.03
            }
            // The first of the best, as after a stable sort. Every seat takes one draw.
            seats.map { it to score(it) }.maxByOrNull { (_, value) -> value }?.let { (seat, _) ->
                val heading = seat.heading
                out[11] = doubleArrayOf(seat.x, seat.y, CRYSTAL, heading)
                out[12] =
                    doubleArrayOf(
                        seat.x + StrictMath.cos(heading + 1.57) * CRYSTAL * 0.34,
                        seat.y + StrictMath.sin(heading + 1.57) * CRYSTAL * 0.34,
                        CRYSTAL * 0.56,
                        heading + 0.7,
                    )
            }
        }

        // Broken faces: planes that bite the rim.
        val faces = intArrayOf(5, 6, 8)[size]
        val start = chance.next() * 6.28
        for (i in 0 until 9) {
            if (i >= faces) {
                out[17 + i] = doubleArrayOf(1.0, 0.0, 9.0, 1.0)
                continue
            }
            val angle = start + (i.toDouble() / faces) * 6.283 + (chance.next() - 0.5) * 0.7
            val x = StrictMath.cos(angle)
            val y = StrictMath.sin(angle)
            val reach = field.points.maxOf { it.x * x + it.y * y } - (size * 0.015 + chance.next() * 0.05)
            out[17 + i] = doubleArrayOf(x, y, reach, 0.55 + chance.next() * 0.55)
        }

        out[0] = doubleArrayOf(sign?.density ?: 0.0, placement?.s ?: 0.4, centre.x, centre.y)
        out[14] = doubleArrayOf(wound.reach, size.toDouble(), 0.0, 0.0)
        return out
    }
}

private fun findWound(input: LayoutInput): Wound {
    val spec = input.spec
    val size = spec.size.ordinal
    val several = spec.emotions.size > 1
    val sign = spec.sign
    val field = input.field
    val centre = field.centre
    val chance = Chance(spec.seed * 977L + 13)
    val density = sign?.density ?: 0.0
    val wounded = size > 0 || several
    val clear =
        when (spec.size) {
            StoneIntensity.SMALL -> if (several) 0.16 else 0.0
            StoneIntensity.MEDIUM -> if (several) 0.17 else 0.09
            StoneIntensity.LARGE -> if (several) 0.21 else 0.15
        }
    val depth =
        when (spec.size) {
            StoneIntensity.SMALL -> 0.36
            StoneIntensity.MEDIUM -> if (several) 0.44 else 0.36
            StoneIntensity.LARGE -> if (several) 0.52 else 0.4
        }
    val margin = 0.17 - 0.04 * density
    val max = 0.5 + 0.15 * density
    val samples = sign?.let { samplesOf(it, 3) }.orEmpty()

    val start = floor(chance.next() * 3).toInt()
    val turns = List(if (wounded) ANGLES.size else 1) { (chance.next() - 0.5) * 0.22 }

    fun seat(
        k: Int,
        turn: Double,
        moved: Double,
    ): Candidate {
        val angle = ANGLES[(k + start) % ANGLES.size] + turn
        val n = Pt(StrictMath.cos(angle), StrictMath.sin(angle))

        fun along(p: Pt) = (p.x - centre.x) * n.x + (p.y - centre.y) * n.y

        val reach = field.points.maxOf(::along)
        val off = reach - depth + moved

        fun zoneAt(shift: Double): Pt {
            val step = if (wounded) shift else 0.0
            return Pt(centre.x - n.x * step, centre.y - n.y * step)
        }

        var pick: Pick? = null
        if (sign == null) {
            pick = Pick(PlacementOptions(margin, max), quality = 1.0, scale = 1.0)
        } else {
            // For each shift away from the break, the largest sign that stays clear of it.
            for (shift in doubleArrayOf(0.04, 0.12, 0.2)) {
                var largest = max
                while (largest > 0.24) {
                    val options = PlacementOptions(margin, largest, zoneAt(shift))
                    val placement = input.place(options)
                    if (!wounded || samples.maxOf { along(placedPoint(placement, it)) } < off - clear) {
                        val quality = placement.s - shift * 0.25 - (if (k > 2) 0.03 else 0.0)
                        if (pick == null || quality > pick.quality) pick = Pick(options, quality, placement.s)
                        break
                    }
                    largest -= 0.035
                }
            }
        }
        val found = pick ?: Pick(PlacementOptions(margin, 0.26, zoneAt(0.22)), quality = 0.0, scale = 0.0)
        return Candidate(found.quality, found.scale, found.options, n, off, reach)
    }

    /** The best side to break, with the break moved toward the rim by [moved]. */
    fun seatOf(moved: Double): Candidate =
        turns
            .mapIndexed { k, turn -> seat(k, turn, moved) }
            .reduce { best, seat -> if (seat.quality > best.quality + 0.012) seat else best }

    var best = seatOf(0.0)
    var k = 1
    while (k <= 8 && best.scale < SIGN_FLOOR * 0.99) {
        best = seatOf(k * 0.03)
        k++
    }

    // The extent of the break inside the outline.
    val n = best.n
    val t = Pt(-n.y, n.x)
    val c = Pt(centre.x + n.x * best.off, centre.y + n.y * best.off)
    var lo: Double? = null
    var hi = 0.0
    var s = -1.7
    while (s <= 1.7) {
        if (field.at(c.x + t.x * s, c.y + t.y * s) > 0) {
            lo = lo ?: s
            hi = s
        }
        s += 0.01
    }
    return Wound(best.options, n, best.off, best.reach, t, c, lo ?: 0.0, hi, flip = chance.next() < 0.5)
}

/** The fracture: twelve points of a jagged line along the chord. */
private fun fractureLine(
    chance: Chance,
    a: Pt,
    u: Pt,
    n: Pt,
    length: Double,
    stop: Double,
    /** From rim to rim; else it dies inside the stone. */
    whole: Boolean,
): List<Pt> {
    var jag = 0.0
    val line =
        MutableList(12) { i ->
            val k = (i / 11.0) * stop
            jag = jag * 0.3 + (chance.next() - 0.5) * (if (i % 2 == 1) 0.15 else 0.06)
            val w = if (i == 0 || (i == 11 && whole)) 0.0 else jag
            Pt(a.x + u.x * length * k + n.x * w, a.y + u.y * length * k + n.y * w)
        }
    // Run it past the rim at the ends that are open.
    line[0] = Pt(line[0].x - u.x * 0.08, line[0].y - u.y * 0.08)
    if (whole) line[11] = Pt(line[11].x + u.x * 0.08, line[11].y + u.y * 0.08)
    return line
}

/** On a small stone the crystals stand on the broken side's rim. */
private fun rimSeats(
    centre: Pt,
    wound: Wound,
): List<CrystalSeat> {
    val n = wound.n
    val t = wound.t
    val base = Pt(centre.x + n.x * (wound.reach - 0.1), centre.y + n.y * (wound.reach - 0.1))
    val out = mutableListOf<CrystalSeat>()
    var k = -0.5
    while (k <= 0.5) {
        val x = base.x - n.x * 0.4 * StrictMath.cos(k * 1.6) + t.x * k * 0.9
        val y = base.y - n.y * 0.4 * StrictMath.cos(k * 1.6) + t.y * k * 0.9
        out += CrystalSeat(x, y, StrictMath.atan2(n.y, n.x) - k * 0.6, k)
        k += 0.1
    }
    return out
}

/** On the others, on both walls of the break. */
private fun breakSeats(
    a: Pt,
    u: Pt,
    n: Pt,
    length: Double,
    stop: Double,
    medium: Boolean,
): List<CrystalSeat> {
    val out = mutableListOf<CrystalSeat>()
    var k = 0.14
    while (k <= 0.84) {
        val along = k / stop
        val w =
            if (medium) 0.31 - 0.28 * StrictMath.pow(minOf(1.0, along / stop), 1.4) else 0.135 + 0.045 * square(2 * k - 1)
        for (side in intArrayOf(1, -1)) {
            val x = a.x + u.x * length * k + n.x * side * w * 0.9
            val y = a.y + u.y * length * k + n.y * side * w * 0.9
            out += CrystalSeat(x, y, StrictMath.atan2(-n.y * side + u.y * 0.55, -n.x * side + u.x * 0.55), k)
        }
        k += 0.05
    }
    return out
}
