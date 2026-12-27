package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.Memory
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.PlanKey
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.SIGN_FLOOR
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.pairRows
import app.pbbls.android.core.common.stones.placedPoint
import app.pbbls.android.core.common.stones.planKey

private const val MAX_SEATS = 64

/**
 * Labradorite, for a hard moment with only heavy feelings: a dark feldspar where the engraving finds the light. The
 * layout of `packages/stones/src/concepts/labradorite.ts`.
 */
internal class Labradorite : MaterialLayout {
    private val basalt = Basalt()
    private val seats = Memory<PlanKey, PlacementOptions>(MAX_SEATS)

    override val stroke = 0.029

    /** On a large stone the sign gives up a little room and steps back from the break. */
    override fun placement(input: LayoutInput): PlacementOptions {
        val rock = basalt.placement(input)
        if (input.spec.size != StoneIntensity.LARGE) return rock
        return seats.remember(planKey(input)) {
            val placement = input.place(rock)
            val (nx, ny) = basalt.data(input)[9]
            PlacementOptions(
                margin = rock.margin,
                max = maxOf(placement.s * 0.9, minOf(placement.s, SIGN_FLOOR)),
                centre = Pt(placement.c.x - nx * 0.1, placement.c.y - ny * 0.1),
            )
        }
    }

    /** The basalt's rows, with the break moved as far into the stone as the sign allows: the field of light is wider. */
    override fun data(input: LayoutInput): List<DoubleArray> {
        val out = basalt.data(input)
        if (input.spec.size == StoneIntensity.SMALL) return out
        val large = input.spec.size == StoneIntensity.LARGE
        // No notch at the ends of the break: the outline stays one stone.
        val stop = out[16][2]
        out[16] = doubleArrayOf(0.0, 0.0, stop, 0.0)
        val sign = input.spec.sign
        val field = input.field
        val centre = field.centre
        val (nx, ny, off, length) = out[9]
        val (ax, ay, ux, uy) = out[10]

        // How far the sign reaches toward the break.
        var furthest = -9.0
        if (sign != null) {
            val placement = input.place(placement(input))
            if (large) {
                val rows = pairRows(sign.ends.take(16).map { placedPoint(placement, it) })
                for (i in 0 until 8) out[1 + i] = rows.getOrNull(i) ?: doubleArrayOf(9.0, 9.0, 9.0, 9.0)
                out[0][1] = placement.s
            }
            for (stroke in sign.strokes) {
                for (i in stroke.indices step 2) {
                    val p = placedPoint(placement, Pt(stroke[i], stroke[i + 1]))
                    furthest = maxOf(furthest, (p.x - centre.x) * nx + (p.y - centre.y) * ny)
                }
            }
        }
        val room = if (large) 0.16 else 0.2
        val most = if (large) 0.3 else 0.09
        val delta = maxOf(0.0, off - maxOf(furthest + room, off - most))
        if (delta < 0.005) return out

        val cx = ax - nx * delta
        val cy = ay - ny * delta
        var first: Double? = null
        var hi = 0.0
        var s = -1.7
        while (s <= 1.7 + length) {
            if (field.at(cx + ux * s, cy + uy * s) > 0) {
                first = first ?: s
                hi = s
            }
            s += 0.01
        }
        val lo = first ?: return out

        // Move the fracture line with the break, keeping its jags.
        val a = Pt(cx + ux * lo, cy + uy * lo)
        val span = hi - lo
        for (i in 0 until 12) {
            val row = out[26 + i / 2]
            val j = (i % 2) * 2
            val k = (i / 11.0) * stop
            val w = (row[j] - (ax + ux * length * k)) * nx + (row[j + 1] - (ay + uy * length * k)) * ny
            row[j] = a.x + ux * span * k + nx * w
            row[j + 1] = a.y + uy * span * k + ny * w
        }
        out[9] = doubleArrayOf(nx, ny, off - delta, span)
        out[10] = doubleArrayOf(a.x, a.y, ux, uy)
        out[15] = doubleArrayOf(a.x, a.y, a.x + ux * span, a.y + uy * span)
        return out
    }
}
