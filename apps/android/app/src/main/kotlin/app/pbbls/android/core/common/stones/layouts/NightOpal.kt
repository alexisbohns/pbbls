package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.hash
import app.pbbls.android.core.common.stones.hypot

/** Signed distance to the outline, positive inside. */
private fun insideDistance(
    points: List<Pt>,
    x: Double,
    y: Double,
): Double {
    var nearest = 9.0
    var inside = false
    var b = points.last()
    for (a in points) {
        val vx = b.x - a.x
        val vy = b.y - a.y
        val t = (((x - a.x) * vx + (y - a.y) * vy) / (vx * vx + vy * vy + 1e-12)).coerceIn(0.0, 1.0)
        nearest = minOf(nearest, hypot(x - a.x - t * vx, y - a.y - t * vy))
        if ((a.y > y) != (b.y > y) && x < a.x + ((y - a.y) * vx) / vy) inside = !inside
        b = a
    }
    return if (inside) nearest else -nearest
}

/**
 * Night opal, for a hard moment that held only bright feelings. The layout of
 * `packages/stones/src/concepts/night-opal.ts`.
 */
internal object NightOpal : MaterialLayout {
    override val stroke = 0.028

    override fun placement(input: LayoutInput): PlacementOptions {
        val centre = input.field.centre
        return PlacementOptions(margin = 0.23, max = 0.48, centre = Pt(centre.x - 0.05, centre.y + 0.07))
    }

    /**
     * Rows 0 to 16: the drawing's density and free ends. 17 and 18: the trail of fire. 20 to 27: the planes the nodule
     * broke along.
     */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val out = MutableList(28) { doubleArrayOf(9.0, 9.0, 9.0, 9.0) }
        leafCutData(input, ::placement).take(17).forEachIndexed { i, row -> out[i] = row }

        var state = (input.spec.seed * 613L + 29) % 2147483647

        fun random(): Double {
            state = (state * 16807) % 2147483647
            return state / 2147483647.0
        }
        random()
        random()
        val points = input.field.points
        val size = input.spec.size.ordinal
        val planes = 5 + size
        val start = random() * 6.283
        for (i in 0 until 8) {
            if (i >= planes) {
                out[20 + i] = doubleArrayOf(1.0, 0.0, 9.0, 0.0)
                continue
            }
            val angle = start + (i.toDouble() / planes) * 6.283 + (random() - 0.5) * 0.6
            val x = StrictMath.cos(angle)
            val y = StrictMath.sin(angle)
            val reach = points.maxOf { it.x * x + it.y * y }
            out[20 + i] = doubleArrayOf(x, y, reach - (0.025 + random() * 0.075), 0.0)
        }

        val seed = (input.spec.seed * 7.31) % 1000
        val angle = 0.6 + (hash(seed) - 0.5) * 0.24
        val cos = StrictMath.cos(angle)
        val sin = StrictMath.sin(angle)
        val reach = points.maxOf { it.x * sin - it.y * cos }
        out[17] = doubleArrayOf(reach, 0.0, 0.0, 0.0)

        // The stretch of the trail that lies on the polish: the second feeling takes its upper third.
        val low = doubleArrayOf(-0.46, -0.72, -1.3)[size] + 0.18
        val high = doubleArrayOf(0.62, 0.84, 1.3)[size] - 0.12
        val offset = minOf(0.46, maxOf(0.22, reach - doubleArrayOf(0.34, 0.37, 0.43)[size]))
        var from = 9.0
        var to = -9.0
        var u = low
        while (u <= high) {
            val v = offset + 0.085 * StrictMath.sin(u * 3.1 + seed)
            if (insideDistance(points, u * cos + v * sin, u * sin - v * cos) > 0.14) {
                from = minOf(from, u)
                to = maxOf(to, u)
            }
            u += 0.02
        }
        if (to < from) {
            from = -0.2
            to = 0.5
        }
        out[18] = doubleArrayOf(from, to, 0.0, 0.0)
        return out
    }
}
