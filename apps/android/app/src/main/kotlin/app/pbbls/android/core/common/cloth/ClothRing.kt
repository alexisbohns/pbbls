package app.pbbls.android.core.common.cloth

import kotlin.math.abs
import kotlin.math.sqrt

/*
 * Where the month's stones sit around the cover: day 1 at the foot, then clockwise. A port of `ring.ts`.
 *
 * The places are those of the package to the last digit: a crowded month turns any difference into points. So a sum
 * here is never written another way, sines and cosines are `StrictMath`'s, and lengths are [scriptHypot]'s.
 */

private const val CENTRE = 361.0 / 2
private const val RADIUS = 131.0
private const val INNER = 90.0
private const val OUTER = 168.0

/** How far past one turn of the ring the stones may add up to before they all shrink. */
private const val SLACK = 1.35

/** By intensity, from 1. */
private val WIDTHS = doubleArrayOf(22.0, 32.0, 46.0)
private const val SIZE = 0.87
private const val PLACES = 32

/** Between the pebbles of one day: along the ring in days, and in or out of it in points. */
private const val DAY_SPREAD = 0.5
private const val DAY_OFFSET = 9.0
private const val CLEARANCE = 5.0

private const val TURNS = 1500

/** How hard a stone is drawn back to its day at the first turn; it fades to nothing. */
private const val PULL = 0.03

/**
 * A pair is listed when it is at most this much farther apart than it needs to be. A narrow list is short, but soon out
 * of date while the stones still travel: one that lasts fewer than [SHORT_LIVED] turns is followed by one twice as
 * wide, and a wide one gives way to a narrow one once it has lasted [LONG_LIVED].
 */
private const val NARROW = 8.0
private const val WIDE = 128.0
private const val SHORT_LIVED = 20
private const val LONG_LIVED = 60

/**
 * `Math.hypot` as the engine's script works it out (V8's). Android's own may round the last digit otherwise, and not as
 * the JVM of the tests does.
 */
internal fun scriptHypot(
    x: Double,
    y: Double,
): Double {
    val a = abs(x)
    val b = abs(y)
    val most = maxOf(a, b)
    if (most == Double.POSITIVE_INFINITY || most == 0.0 || most.isNaN()) return most
    val n = a / most
    val first = n * n
    val m = b / most
    val summand = m * m - ((first - 0.0) - n * n)
    return sqrt(first + summand) * most
}

private class Stone(
    var x: Double,
    var y: Double,
    val width: Double,
    val half: Double,
    val seatX: Double,
    val seatY: Double,
    /** Its place among the stones. */
    val rank: Int,
) {
    /** Where it was when the pairs were last listed. */
    var listedX = x
    var listedY = y

    /** Where its own neighbours end in the list. They begin where those of the stone before it end. */
    var end = 0
}

/** The pairs that can touch before any stone has strayed, each a stone and one of the stones before it. */
private class Near(
    count: Int,
) {
    /** The earlier stone of each pair. */
    val others = IntArray(count * (count - 1) / 2)

    /** How far apart the centres of each pair must be. */
    val needs = DoubleArray(others.size)

    // As if a list had long been made, so that the first is a narrow one.
    var reach = NARROW

    /** The square of how far a stone may go before a pair left out could touch. */
    var astray = 0.0

    /** The turn it was made at. */
    var since = -SHORT_LIVED
}

/** The stones before they make room for one another, each on its day. */
private fun seated(pebbles: List<RingPebble>): List<Stone> {
    // An intensity is 1 to 3: any other is read as the nearest.
    val widths = pebbles.map { WIDTHS[it.intensity.coerceIn(1, 3) - 1] }
    val raw = widths.fold(0.0) { sum, width -> sum + width }
    val shrink = SIZE * minOf(1.0, sqrt((2 * Math.PI * RADIUS * SLACK) / raw))
    val ofDay = pebbles.groupingBy { it.day }.eachCount()
    val before = mutableMapOf<Int, Int>()
    return pebbles.mapIndexed { i, (day) ->
        val count = ofDay[day] ?: 1
        val rank = before[day] ?: 0
        before[day] = rank + 1
        val angle = Math.PI / 2 + ((day + (rank - (count - 1) / 2.0) * DAY_SPREAD) / PLACES) * 2 * Math.PI
        val offset =
            when {
                count <= 1 -> 0.0
                rank % 2 != 0 -> DAY_OFFSET
                else -> -DAY_OFFSET
            }
        val orbit = RADIUS + offset
        val x = CENTRE + orbit * StrictMath.cos(angle)
        val y = CENTRE + orbit * StrictMath.sin(angle)
        val width = widths[i] * shrink
        Stone(x = x, y = y, width = width, half = width / 2, seatX = x, seatY = y, rank = i)
    }
}

/**
 * Lists the pairs from where the stones now are. A pair left out is more than `need + reach` apart, and two stones that
 * have each moved less than `reach / 2` are still more than `need` apart: any reach gives the same places.
 */
private fun list(
    stones: List<Stone>,
    near: Near,
    turn: Int,
) {
    val reach = if (turn - near.since < SHORT_LIVED) minOf(near.reach * 2, WIDE) else NARROW
    near.reach = reach
    near.astray = (reach / 2) * (reach / 2)
    near.since = turn
    var count = 0
    for (stone in stones) {
        val x = stone.x
        val y = stone.y
        stone.listedX = x
        stone.listedY = y
        for (i in 0 until stone.rank) {
            val other = stones[i]
            val dx = x - other.x
            val dy = y - other.y
            val need = stone.half + other.half + CLEARANCE
            if (dx * dx + dy * dy > (need + reach) * (need + reach)) continue
            near.others[count] = i
            near.needs[count] = need
            count++
        }
        stone.end = count
    }
}

/** The place in the list of the last pair of [stone] that comes no later than its pair with the stone of rank [other]. */
private fun lastOf(
    stones: List<Stone>,
    near: Near,
    stone: Stone,
    other: Int,
): Int {
    var next = if (stone.rank > 0) stones[stone.rank - 1].end else 0
    while (next < stone.end && near.others[next] <= other) next++
    return next - 1
}

/**
 * Pushes apart every pair closer than it needs to be, in order: the places depend on it. When a stone strays halfway,
 * the pairs still to come are listed again.
 */
private fun pushAll(
    stones: List<Stone>,
    near: Near,
    turn: Int,
) {
    var astray = near.astray
    var at = 0
    for (stone in stones) {
        var x = stone.x
        var y = stone.y
        var listedX = stone.listedX
        var listedY = stone.listedY
        var end = stone.end
        if (at == end) continue
        while (at < end) {
            val rank = near.others[at]
            val other = stones[rank]
            val need = near.needs[at]
            val otherX = other.x
            val otherY = other.y
            val dx = x - otherX
            val dy = y - otherY
            // A pair listed is often not touching, and this is cheaper than a hypot.
            if (dx * dx + dy * dy > need * need * 1.000001) {
                at++
                continue
            }
            var distance = scriptHypot(dx, dy)
            if (distance == 0.0 || distance.isNaN()) distance = 1.0
            if (distance >= need) {
                at++
                continue
            }
            val share = (need - distance) / 2 / distance
            val pushX = dx * share
            val pushY = dy * share
            x += pushX
            y += pushY
            val pushedX = otherX - pushX
            val pushedY = otherY - pushY
            other.x = pushedX
            other.y = pushedY

            val strayX = x - listedX
            val strayY = y - listedY
            val otherStrayX = pushedX - other.listedX
            val otherStrayY = pushedY - other.listedY
            if (strayX * strayX + strayY * strayY >= astray || otherStrayX * otherStrayX + otherStrayY * otherStrayY >= astray) {
                stone.x = x
                stone.y = y
                list(stones, near, turn)
                astray = near.astray
                listedX = stone.listedX
                listedY = stone.listedY
                end = stone.end
                at = lastOf(stones, near, stone, rank)
            }
            at++
        }
        stone.x = x
        stone.y = y
    }
}

/** Brings every stone back between the two edges of the ring, then draws it towards its day. Says whether one has strayed. */
private fun settle(
    stones: List<Stone>,
    pull: Double,
    astray: Double,
): Boolean {
    var strayed = false
    for (stone in stones) {
        val dx = stone.x - CENTRE
        val dy = stone.y - CENTRE
        val distance = scriptHypot(dx, dy)
        val nearest = INNER + stone.half
        val farthest = OUTER - stone.half
        val kept =
            if (distance < nearest) {
                nearest
            } else if (distance > farthest) {
                farthest
            } else {
                distance
            }
        var x = CENTRE + (dx / distance) * kept
        var y = CENTRE + (dy / distance) * kept
        // Not `PULL * pull` worked out once: that rounds otherwise.
        x += (stone.seatX - x) * PULL * pull
        y += (stone.seatY - y) * PULL * pull
        stone.x = x
        stone.y = y
        val strayX = x - stone.listedX
        val strayY = y - stone.listedY
        if (strayX * strayX + strayY * strayY >= astray) strayed = true
    }
    return strayed
}

/**
 * The centre and width of each pebble's stone, in points in a square of [ClothSand.MONTH_SIDE], in the order given.
 * It takes a while on a crowded month: off the main thread.
 */
fun ringOf(pebbles: List<RingPebble>): List<ClothSeat> {
    val stones = seated(pebbles)
    val near = Near(stones.size)
    list(stones, near, 0)
    for (turn in 0 until TURNS) {
        pushAll(stones, near, turn)
        // The pull is the next turn's: every stone starts on its seat, and after the last turn nothing is left of it.
        val strayed = settle(stones, 1 - (turn + 1) / TURNS.toDouble(), near.astray)
        if (strayed || (near.reach > NARROW && turn - near.since >= LONG_LIVED)) list(stones, near, turn)
    }
    return stones.map { ClothSeat(it.x, it.y, it.width) }
}
