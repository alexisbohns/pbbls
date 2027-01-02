package app.pbbls.android.core.common.cloth

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

// The edge of a patch, direction by direction, ready for the shader to read. A port of `outline.ts`.

private const val STEPS = ClothData.OUTLINE_STEPS

/** The table has one entry every quarter of a degree. Angles grow clockwise from the right. */
private const val TOP = (STEPS * 3) / 4

/** A flat side: the direction it faces and its distance from the centre. */
private class Side(
    val facing: Double,
    val distance: Double,
)

private fun regular(
    count: Int,
    first: Double,
) = List(count) { Side(first + (it * 2 * PI) / count, 0.88) }

private val PENTAGON = regular(5, PI / 2)
private val HEXAGON = regular(6, PI / 6)
private val SHIELD =
    listOf(
        Side(-PI / 2, 0.84),
        Side(0.0, 0.86),
        Side(PI, 0.86),
        Side(0.92, 0.84),
        Side(PI - 0.92, 0.84),
    )

/** The higher, the sharper the corners between flat sides. */
private const val CORNERS = 11.0

/** The distance from the centre to the edge towards [angle], as a share of the patch's radius. */
private fun edge(
    shape: PatchShape,
    angle: Double,
): Double {
    val sides =
        when (shape) {
            PatchShape.ROUND -> return 0.97
            PatchShape.PEBBLE -> {
                val squircle = abs(StrictMath.cos(angle)).pow(2.3) + abs(StrictMath.sin(angle) / 0.93).pow(2.3)
                return 0.98 * squircle.pow(-1 / 2.3)
            }
            PatchShape.PENTAGON -> PENTAGON
            PatchShape.HEXAGON -> HEXAGON
            PatchShape.SHIELD -> SHIELD
        }
    var pull = 0.0
    for (side in sides) {
        val towards = StrictMath.cos(angle - side.facing) / side.distance
        if (towards > 0) pull += towards.pow(CORNERS)
    }
    return 1.02 * pull.pow(-1 / CORNERS)
}

/** How squarely the edge faces the centre: what turns a distance along a ray into a distance to the edge. */
private fun slopeAt(
    shape: PatchShape,
    angle: Double,
    distance: Double,
): Double {
    val change = (edge(shape, angle + 0.004) - edge(shape, angle - 0.004)) / 0.008
    return 1 / scriptHypot(1.0, maxOf(-1.2, minOf(1.2, change / distance)))
}

/** Lobes along a scalloped edge [round] points long: an even number, so that one can stand at the top. */
internal fun lobesOf(
    round: Double,
    radius: Double,
): Int = 2 * floor(round / (radius * 0.4) / 2 + 0.5).toInt()

/**
 * Four floats a step: the edge's distance from the centre as a share of [radius], its slope, the way round so far in
 * points, and the distance without the scallop. With [scalloped], the first of them carries the lobes.
 */
fun outlineTable(
    shape: PatchShape,
    radius: Double,
    scalloped: Boolean,
): FloatArray {
    val angles = DoubleArray(STEPS + 1) { (it.toDouble() / STEPS) * 2 * PI }
    val core = DoubleArray(STEPS + 1) { edge(shape, angles[it]) }
    val arc = DoubleArray(STEPS + 1)
    for (i in 1..STEPS) {
        arc[i] = arc[i - 1] + scriptHypot(core[i] * ((2 * PI) / STEPS), core[i] - core[i - 1]) * radius
    }
    val lobes = lobesOf(arc[STEPS], radius)

    val table = FloatArray((STEPS + 1) * 4)
    for (i in 0..STEPS) {
        val lobe = ((arc[i] - arc[TOP]) / arc[STEPS]) * lobes + 0.5
        val rim = if (scalloped) core[i] * (0.93 + 0.085 * sqrt(abs(StrictMath.sin(PI * lobe)))) else core[i]
        table[i * 4] = rim.toFloat()
        table[i * 4 + 1] = slopeAt(shape, angles[i], core[i]).toFloat()
        table[i * 4 + 2] = arc[i].toFloat()
        table[i * 4 + 3] = core[i].toFloat()
    }
    return table
}
