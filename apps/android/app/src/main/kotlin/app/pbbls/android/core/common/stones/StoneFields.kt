package app.pbbls.android.core.common.stones

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * The two fields every stone is built on, 256² cells each: the signed distance to its outline and an inflated membrane
 * (the dome). Both are slow to find, so they ship found, in one small file (`assets/stones/fields-v2.bin`). A shape is
 * unpacked the first time it is drawn. A port of `packages/stones/src/fields.ts`, which says how the file is written.
 */

const val FIELD_SIDE = 256

/** The square the fields cover, stone units. */
const val FIELD_SPAN = 3.2

private const val N = FIELD_SIDE
private const val SPAN = FIELD_SPAN
private const val CELL = SPAN / N
private const val CELLS = N * N

/** Order of the shapes inside the file. */
private val FIELD_SHAPES =
    listOf(StoneIntensity.SMALL, StoneIntensity.MEDIUM, StoneIntensity.LARGE).flatMap { size ->
        listOf(StonePolarity.LOWLIGHT, StonePolarity.NEUTRAL, StonePolarity.HIGHLIGHT).map { size to it }
    }
private const val HEADER_BYTES = 9 * 2 * 8

/** Per shape: two bytes of membrane and two of nearest side for each cell. */
private const val SHAPE_BYTES = 4 * CELLS
private const val FILE_BYTES = HEADER_BYTES + 9 * SHAPE_BYTES

/** The fields of one outline. `ShapeField` in `types.ts`. */
class StoneField(
    /** Signed distance to the outline, positive inside. */
    val distance: FloatArray,
    /** Inflated membrane: 0 at the rim, 1 at the summit. */
    val membrane: FloatArray,
    /** Optical centre. */
    val centre: Pt,
    val width: Double,
    val height: Double,
    val points: List<Pt>,
) {
    /** Signed distance at a point in stone units (nearest cell). */
    fun at(
        x: Double,
        y: Double,
    ): Double = distance[cellOf(y) * N + cellOf(x)].toDouble()
}

/** The column of an x, or the row of a y, held inside the grid. */
internal fun cellOf(value: Double): Int = floor((value + SPAN / 2) / CELL).toInt().coerceIn(0, N - 1)

/** The middle of a column, or of a row, in stone units. */
internal fun cellCentre(i: Int): Double = (i + 0.5) * CELL - SPAN / 2

/** Squared distance from a point to side [k] of the outline. */
internal fun squareTo(
    points: List<Pt>,
    k: Int,
    x: Double,
    y: Double,
): Double {
    val a = points[k]
    val b = points[if (k + 1 == points.size) 0 else k + 1]
    val vx = b.x - a.x
    val vy = b.y - a.y
    val wx = x - a.x
    val wy = y - a.y
    var t = (wx * vx + wy * vy) / (vx * vx + vy * vy + 1e-12)
    t = if (t < 0) 0.0 else minOf(t, 1.0)
    val ex = wx - t * vx
    val ey = wy - t * vy
    return ex * ex + ey * ey
}

/**
 * Finds the side of the outline nearest to every cell by walking along it from the side its neighbour found. The walk
 * stops in a local hollow, so it is wrong where the nearest side jumps to the far wall: there [jump] puts it right. It
 * gets the side the walk ended on and gives the true one.
 */
private fun walkOutline(
    points: List<Pt>,
    jump: (cell: Int, side: Int) -> Int,
    found: (cell: Int, square: Double) -> Unit,
) {
    val count = points.size
    val steps = intArrayOf(1, count - 1)
    var above = 0
    for (row in 0 until N) {
        val y = cellCentre(row)
        var side = above
        for (column in 0 until N) {
            val x = cellCentre(column)
            var best = squareTo(points, side, x, y)
            for (step in steps) {
                while (true) {
                    val next = (side + step) % count
                    val there = squareTo(points, next, x, y)
                    if (there >= best) break
                    best = there
                    side = next
                }
            }
            val cell = row * N + column
            val right = jump(cell, side)
            if (right != side) {
                side = right
                best = squareTo(points, side, x, y)
            }
            found(cell, best)
            if (column == 0) above = side
        }
    }
}

/** Marks the cells inside the outline (even-odd). */
internal fun insideOutline(points: List<Pt>): BooleanArray {
    val count = points.size
    val inside = BooleanArray(CELLS)
    val crossings = DoubleArray(count)
    for (row in 0 until N) {
        val y = cellCentre(row)
        var crossed = 0
        for (k in 0 until count) {
            val a = points[k]
            val b = points[(k + 1) % count]
            if ((a.y > y) != (b.y > y)) crossings[crossed++] = a.x + ((y - a.y) * (b.x - a.x)) / (b.y - a.y)
        }
        for (column in 0 until N) {
            val x = cellCentre(column)
            var left = 0
            for (i in 0 until crossed) if (crossings[i] < x) left++
            inside[row * N + column] = left and 1 == 1
        }
    }
    return inside
}

/** Both fields hold multiples of 1/10000. JavaScript's `Math.round`. */
internal fun toTenThousandths(value: Double): Double = floor(value * 1e4 + 0.5)

private fun unzigzag(code: Int): Int = (code ushr 1) xor -(code and 1)

@Serializable
private class Shape(
    val w: Double,
    val h: Double,
    val pts: List<List<Double>>,
)

private fun unpack(
    packed: ByteArray,
    index: Int,
    shape: Shape,
): StoneField {
    val header = ByteBuffer.wrap(packed, 0, HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    val body = HEADER_BYTES + index * SHAPE_BYTES

    fun code(
        plane: Int,
        i: Int,
    ) = (packed[body + plane * CELLS + i].toInt() and 0xff) or ((packed[body + (plane + 1) * CELLS + i].toInt() and 0xff) shl 8)

    val points = shape.pts.map { (x, y) -> Pt(x, y) }
    val values = ShortArray(CELLS)
    val membrane = FloatArray(CELLS)
    for (i in 0 until CELLS) {
        val x = i % N
        val left = if (x > 0) values[i - 1].toInt() else 0
        val up = if (i >= N) values[i - N].toInt() else 0
        val upLeft = if (x > 0 && i >= N) values[i - N - 1].toInt() else 0
        // Wraps to 16 bits, as the engine's `Int16Array` does.
        values[i] = (left + up - upLeft + unzigzag(code(0, i))).toShort()
        membrane[i] = (values[i] / 1e4).toFloat()
    }

    val inside = insideOutline(points)
    val distance = FloatArray(CELLS)
    walkOutline(
        points,
        jump = { cell, side -> side + unzigzag(code(2, cell)) },
        found = { cell, best ->
            val signed = (if (inside[cell]) 1 else -1) * sqrt(best)
            distance[cell] = (toTenThousandths(signed.toFloat().toDouble()) / 1e4).toFloat()
        },
    )
    val centre = Pt(header.getDouble(index * 16), header.getDouble(index * 16 + 8))
    return StoneField(distance, membrane, centre, shape.w, shape.h, points)
}

/**
 * The fields of the nine outlines. [open] reads a file of `assets/stones/` by its name. The files are read once and each
 * shape is unpacked once; two threads may ask at the same time.
 */
class StoneFields(
    private val open: (String) -> InputStream,
) {
    private val shapes: Map<String, Map<String, Shape>> by lazy {
        open("shapes.json").use { Json.decodeFromString<Map<String, Map<String, Shape>>>(it.readBytes().decodeToString()) }
    }

    /**
     * The file, inflated. Little endian: nine optical centres (pairs of doubles), then four planes of 65536 bytes per
     * shape.
     */
    private val packed: ByteArray by lazy {
        val out = ByteArrayOutputStream(FILE_BYTES)
        try {
            open("fields-v2.bin").use { file -> GZIPInputStream(file).use { it.copyTo(out) } }
        } catch (e: EOFException) {
            throw IllegalStateException("stone fields: cut short at ${out.size()} bytes, expected $FILE_BYTES", e)
        }
        check(out.size() == FILE_BYTES) { "stone fields: ${out.size()} bytes, expected $FILE_BYTES" }
        out.toByteArray()
    }

    private val fields = mutableMapOf<Pair<StoneIntensity, StonePolarity>, StoneField>()

    /** The fields of an outline. */
    @Synchronized
    fun of(
        size: StoneIntensity,
        polarity: StonePolarity,
    ): StoneField =
        fields.getOrPut(size to polarity) {
            val shape = shapes.getValue(size.name.lowercase()).getValue(polarity.name.lowercase())
            unpack(packed, FIELD_SHAPES.indexOf(size to polarity), shape)
        }
}
