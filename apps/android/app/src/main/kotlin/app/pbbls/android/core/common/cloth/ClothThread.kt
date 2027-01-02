package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.stones.SIGN_SIDE
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.signFrom

// A drawing or a name as the thread that sews it: straight segments, in points. A port of `thread.ts`.

/** A drawing whose longest side is under this, in the units it was drawn in, is not blown up to fill its room. */
private const val SMALL = 90.0

class ClothThread(
    /** Four floats a segment: from, to, around the mark's centre, y down. */
    val ends: FloatArray,
    /** Four floats a segment: how far its start lies along its stroke, the stroke's length, 0, 0. */
    val along: FloatArray,
    val count: Int,
)

/** Lines as segments, each line its points, x then y. A line of one point is a knot: a segment without length. */
private fun laid(lines: List<DoubleArray>): ClothThread {
    val count = lines.sumOf { maxOf(1, it.size / 2 - 1) }
    val ends = FloatArray(count * 4)
    val along = FloatArray(count * 4)
    var at = 0
    for (line in lines) {
        val points = if (line.size == 2) doubleArrayOf(line[0], line[1], line[0], line[1]) else line
        val sides =
            DoubleArray(points.size / 2 - 1) {
                scriptHypot(points[it * 2 + 2] - points[it * 2], points[it * 2 + 3] - points[it * 2 + 1])
            }
        val long = sides.fold(0.0) { sum, side -> sum + side }
        var start = 0.0
        sides.forEachIndexed { i, side ->
            for (k in 0 until 4) ends[at + k] = points[i * 2 + k].toFloat()
            along[at] = start.toFloat()
            along[at + 1] = long.toFloat()
            at += 4
            start += side
        }
    }
    return ClothThread(ends, along, count)
}

/**
 * The drawing sewn in a room of [room] points, or null when there is nothing in it. At most `MAX_SEGMENTS` segments.
 * Some may have no length: a dot is a knot, and a drawing that is only a dot may shrink to a single point. It reads the
 * drawing at every call: off the main thread.
 */
fun threadOf(
    strokes: List<SignStroke>?,
    room: Double,
): ClothThread? {
    val sign = signFrom(strokes ?: return null) ?: return null
    val scale = (room * minOf(1.0, sign.drawn / SMALL)) / SIGN_SIDE
    return laid(
        sign.strokes.map { stroke ->
            DoubleArray(stroke.size) { (stroke[it] - if (it % 2 == 0) sign.mx else sign.my) * scale }
        },
    )
}

/** What is to be sewn of a name whose signs the engine knows. */
internal sealed interface NameThreading {
    /** It leaves nothing to sew. */
    data object Bare : NameThreading

    /** Around the middle of its own box, which lies at [x], [y] from the middle of its line. */
    class Sewn(
        val thread: ClothThread,
        val x: Double,
        val y: Double,
    ) : NameThreading
}

/** A name sewn in letters of [size] points. Null when the engine lacks one of its signs. */
internal fun threadOfName(
    lines: ClothLines,
    text: String,
    size: Double,
): NameThreading? {
    val scale = size / 1000
    val lettered = lines.of(text, ClothData.Name.SPACING / scale) ?: return null
    if (lettered.strokes.isEmpty()) return NameThreading.Bare

    fun middle(axis: Int): Double {
        var least = Double.POSITIVE_INFINITY
        var most = Double.NEGATIVE_INFINITY
        for (stroke in lettered.strokes) {
            for (i in axis until stroke.size step 2) {
                least = minOf(least, stroke[i])
                most = maxOf(most, stroke[i])
            }
        }
        return (least + most) / 2
    }
    val mx = middle(0)
    val my = middle(1)
    val thread =
        laid(lettered.strokes.map { line -> DoubleArray(line.size) { (line[it] - if (it % 2 == 0) mx else my) * scale } })
    return NameThreading.Sewn(thread, x = (mx - lettered.width / 2) * scale, y = my * scale)
}

/** How far the thread of a mark [side] points across reaches from its centre line: half its width. */
fun threadRadius(side: Double): Double = minOf(2.5, maxOf(1.05, 0.025 * side))
