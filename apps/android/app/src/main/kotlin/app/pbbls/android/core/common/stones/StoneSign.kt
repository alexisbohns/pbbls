package app.pbbls.android.core.common.stones

import java.util.PriorityQueue
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * Any drawing as an engraved sign: a person's glyph or a domain's, as the database keeps it, turned into short straight
 * segments. A port of `packages/stones/src/sign.ts`, function for function: read the two side by side.
 *
 * Every platform must cut the same segments. So: only + - * / and sqrt, whose bits are the same everywhere, and every
 * coordinate is rounded to 1/10000 at the end. Coordinates are compared one by one with `==` on `Double`, never as
 * [Pt]s, whose `equals` tells 0 from -0.
 */

private typealias Polyline = List<Pt>

/** A stroke as `glyphs.strokes` holds it: path data and the width of the pen. */
data class SignStroke(
    val d: String,
    /** Not known when it is 0, negative, NaN or above a million: read as 6. */
    val width: Double,
)

/** A drawing ready to be engraved, brought to one size whatever box it was drawn in. */
class StoneSign(
    /** The drawing's content: same strokes, same key. Kept pictures are filed under it. */
    val key: String,
    /** The points of each stroke, x then y. */
    val strokes: List<DoubleArray>,
    /** Centre, half of the longest side, and sides of the drawing's box. */
    val mx: Double,
    val my: Double,
    val half: Double,
    val width: Double,
    val height: Double,
    /** How long the drawing is compared to its size: 0 sparse, 1 dense. */
    val density: Double,
    /** The open ends of the strokes that meet no other end: where a tool starts and stops. */
    val ends: List<Pt>,
    /**
     * The drawing's longest side as it was drawn, before it was brought to [SIGN_SIDE]: 0 for a single point. A sign
     * made of points that are already its own has their longest side.
     */
    val drawn: Double = maxOf(width, height),
)

/** The distance shader reads this many segments at most. */
const val MAX_SEGMENTS = 700

/** A drawing's longest side once read, whatever box it was drawn in. */
internal const val SIGN_SIDE = 160.0

/** The width a stroke is drawn with when it does not say. */
private const val PEN = 6.0

/** How far a flattened curve may run from the true one, in sign units: a fifth of a pixel on the largest stone. */
private const val FLATNESS = 0.1

/** A mark shorter than this has no room to taper: it keeps its full width to the end. */
private const val SHORT = 16.0

/** Radius of an engraved dot. */
private const val DOT = 5.0

/** Letters and points read from one drawing at most, so that a broken one cannot freeze an app. The rest is left out. */
private const val MAX_LETTERS = 200000
private const val MAX_POINTS = 20000
private const val LARGEST = 1e6

/** Dots that keep their disc in a drawing that has to be thinned. */
private const val MAX_DISCS = 12

/** Segments kept for curves and corners when strokes have to go. */
private const val ROOM_FOR_SHAPES = 100

/** Above this, a drawing skips the first pass, whose time grows with the square of the points. */
private const val MAX_FIRST_PASS = 3000

private fun length2(
    x: Double,
    y: Double,
) = x * x + y * y

private fun distance(
    a: Pt,
    b: Pt,
) = sqrt(length2(a.x - b.x, a.y - b.y))

private fun lengthOf(stroke: Polyline): Double {
    var length = 0.0
    for (i in 1 until stroke.size) length += distance(stroke[i], stroke[i - 1])
    return length
}

// ── Reading path data ──

/** A stroke as it is read: [cut] when its end was left out. */
private class Written(
    val d: String,
    val width: Double,
    val cut: Boolean,
)

private sealed interface Piece {
    val to: Pt
}

private class Line(
    override val to: Pt,
) : Piece

private class Curve(
    val a: Pt,
    val b: Pt,
    override val to: Pt,
) : Piece

private class Arc(
    val rx: Double,
    val ry: Double,
    /** Cosine and sine of the ellipse's turn. */
    val cos: Double,
    val sin: Double,
    val large: Boolean,
    val sweep: Boolean,
    override val to: Pt,
) : Piece

private class Path(
    val from: Pt,
    val width: Double,
) {
    val pieces = mutableListOf<Piece>()
}

/** `[0-9]`, not `\d`: Android's `\d` also takes the digits of other scripts. */
private val TOKEN = Pattern.compile("[A-Za-z]|[-+]?(?:[0-9]+\\.?[0-9]*|\\.[0-9]+)(?:[eE][-+]?[0-9]+)?")

/** Numbers each command takes. */
private val TAKES = mapOf("M" to 2, "L" to 2, "H" to 1, "V" to 1, "Q" to 4, "T" to 2, "C" to 6, "S" to 4, "A" to 7, "Z" to 0)

private fun isLetter(token: String) = token.length == 1 && (token[0] in 'A'..'Z' || token[0] in 'a'..'z')

/** Splits path data; an arc's two flags may be glued to what follows them (`a5 5 0 0110 0`). */
private fun tokens(d: String): MutableList<String> {
    val out = mutableListOf<String>()
    var command = ""
    var index = 0
    // Not `Regex.findAll`: it makes a new matcher over the whole text for every match.
    val matcher = TOKEN.matcher(d)
    while (matcher.find()) {
        val token = matcher.group()
        if (isLetter(token)) {
            command = token
            index = 0
            out += token
            continue
        }
        var rest = token
        while (command == "a" || command == "A") {
            val place = index % 7
            if ((place != 3 && place != 4) || rest.length < 2) break
            out += rest.substring(0, 1)
            rest = rest.substring(1)
            index++
        }
        out += rest
        index++
    }
    return out
}

/** The strokes of one path. What follows a mistake is left out, as a browser does. */
private fun readPath(written: Written): List<Path> {
    val list = tokens(written.d)
    // The last number may have been cut in two.
    if (written.cut) list.removeLastOrNull()
    val paths = mutableListOf<Path>()
    var path: Path? = null
    var at = Pt(0.0, 0.0)
    var start = at
    var command = ""
    // The last control point and the kind of curve it belongs to, for S and T.
    var control = at
    var kind = ""
    var i = 0
    while (i < list.size) {
        if (isLetter(list[i])) {
            command = list[i++]
        } else if (command == "" || command == "Z" || command == "z") {
            return paths
        }
        val upper = command.uppercase()
        val takes = TAKES[upper]
        if (takes == null || i + takes > list.size) return paths
        // What a split flag leaves may be no number.
        val n = DoubleArray(takes) { k -> list[i + k].toDoubleOrNull() ?: Double.NaN }
        if (!n.all { abs(it) <= LARGEST }) return paths
        i += takes
        val relative = command != upper
        val ox = if (relative) at.x else 0.0
        val oy = if (relative) at.y else 0.0

        fun pair(k: Int) = Pt(ox + n[k], oy + n[k + 1])

        if (upper == "M") {
            at = pair(0)
            start = at
            path = null
            kind = ""
            // Pairs that follow a move are lines.
            command = if (relative) "l" else "L"
            continue
        }
        val open = path ?: Path(at, written.width).also { paths += it }
        path = open
        var next = ""
        if (upper == "Z") {
            open.pieces += Line(start)
            at = start
            path = null
        } else if (upper == "L" || upper == "H" || upper == "V") {
            at =
                when (upper) {
                    "L" -> pair(0)
                    "H" -> Pt(ox + n[0], at.y)
                    else -> Pt(at.x, oy + n[0])
                }
            open.pieces += Line(at)
        } else if (upper == "A") {
            val turn = n[2] % 180
            // A turned ellipse is the one case that needs a sine; no editor of ours draws one.
            val angle = turn * Math.PI / 180
            val to = pair(5)
            open.pieces +=
                Arc(
                    rx = abs(n[0]),
                    ry = abs(n[1]),
                    cos = if (turn == 0.0) 1.0 else StrictMath.cos(angle),
                    sin = if (turn == 0.0) 0.0 else StrictMath.sin(angle),
                    large = n[3] != 0.0,
                    sweep = n[4] != 0.0,
                    to = to,
                )
            at = to
        } else {
            val smooth = (kind == "C" && upper == "S") || (kind == "Q" && upper == "T")
            val mirrored = if (smooth) Pt(2 * at.x - control.x, 2 * at.y - control.y) else at
            if (upper == "Q" || upper == "T") {
                val c = if (upper == "Q") pair(0) else mirrored
                val to = pair(if (upper == "Q") 2 else 0)
                // A quadratic is a cubic whose handles lie two thirds of the way.
                open.pieces +=
                    Curve(
                        Pt(at.x + (c.x - at.x) * 2 / 3, at.y + (c.y - at.y) * 2 / 3),
                        Pt(to.x + (c.x - to.x) * 2 / 3, to.y + (c.y - to.y) * 2 / 3),
                        to,
                    )
                control = c
                at = to
                next = "Q"
            } else {
                val first = if (upper == "C") pair(0) else mirrored
                val second = pair(if (upper == "C") 2 else 0)
                val to = pair(if (upper == "C") 4 else 2)
                open.pieces += Curve(first, second, to)
                control = second
                at = to
                next = "C"
            }
        }
        kind = next
    }
    return paths
}

// ── Flattening ──

/** Cuts a curve into equal steps, just enough of them to stay within [flatness]. */
private fun pushCurve(
    out: MutableList<Pt>,
    from: Pt,
    curve: Curve,
    flatness: Double,
) {
    val a = curve.a
    val b = curve.b
    val to = curve.to
    val bend =
        maxOf(
            length2(from.x - 2 * a.x + b.x, from.y - 2 * a.y + b.y),
            length2(a.x - 2 * b.x + to.x, a.y - 2 * b.y + to.y),
        )
    val steps = minOf(64.0, maxOf(1.0, ceil(sqrt(0.75 * sqrt(bend) / flatness)))).toInt()
    for (k in 1 until steps) {
        val t = k.toDouble() / steps
        val u = 1 - t
        val w0 = u * u * u
        val w1 = 3 * u * u * t
        val w2 = 3 * u * t * t
        val w3 = t * t * t
        out += Pt(w0 * from.x + w1 * a.x + w2 * b.x + w3 * to.x, w0 * from.y + w1 * a.y + w2 * b.y + w3 * to.y)
    }
    out += to
}

/** Cuts an arc by halving it, which needs no angle: the middle of two unit vectors is their sum, brought back to length 1. */
private fun pushArc(
    out: MutableList<Pt>,
    from: Pt,
    arc: Arc,
    flatness: Double,
) {
    val rx = arc.rx
    val ry = arc.ry
    val cos = arc.cos
    val sin = arc.sin
    val sweep = arc.sweep
    val to = arc.to
    val hx = (from.x - to.x) / 2
    val hy = (from.y - to.y) / 2
    val chord = sqrt(length2(hx, hy))
    val widest = maxOf(rx, ry)
    // No arc to see, or one whose numbers would overflow: a line, as for a radius of 0.
    if (minOf(rx, ry) <= widest * 1e-6 || widest <= chord * 1e-6 || chord <= widest * 1e-9) {
        out += to
        return
    }
    // The chord in the frame where the ellipse is a unit circle.
    var ux = (cos * hx + sin * hy) / rx
    var uy = (cos * hy - sin * hx) / ry
    val reach = length2(ux, uy)
    // Radii too short to join the ends are widened.
    val grow = if (reach > 1) sqrt(reach) else 1.0
    ux /= grow
    uy /= grow
    val side = sqrt(maxOf(0.0, 1 / length2(ux, uy) - 1)) * (if (arc.large == sweep) -1 else 1)
    val cx = side * uy
    val cy = -side * ux
    val wide = rx * grow
    val tall = ry * grow
    val middleX = (from.x + to.x) / 2
    val middleY = (from.y + to.y) / 2

    fun place(
        x: Double,
        y: Double,
    ): Pt {
        val px = wide * (x + cx)
        val py = tall * (y + cy)
        return Pt(middleX + cos * px - sin * py, middleY + sin * px + cos * py)
    }

    fun halve(
        ax: Double,
        ay: Double,
        bx: Double,
        by: Double,
        far: Boolean,
        depth: Int,
    ) {
        var mx = ax + bx
        var my = ay + by
        val size = sqrt(length2(mx, my))
        if (!far && (depth == 0 || maxOf(wide, tall) * (1 - size / 2) <= flatness)) return
        if (size < 1e-6) {
            mx = if (sweep) -ay else ay
            my = if (sweep) ax else -ax
        } else {
            mx /= if (far) -size else size
            my /= if (far) -size else size
        }
        halve(ax, ay, mx, my, false, depth - 1)
        out += place(mx, my)
        halve(mx, my, bx, by, false, depth - 1)
    }
    halve(ux - cx, uy - cy, -ux - cx, -uy - cy, arc.large, 7)
    out += to
}

private fun flattenPath(
    path: Path,
    flatness: Double,
    most: Int,
): List<Pt> {
    val out = mutableListOf(path.from)
    for (piece in path.pieces) {
        val last = out[out.size - 1]
        when (piece) {
            is Curve -> pushCurve(out, last, piece, flatness)
            is Arc -> pushArc(out, last, piece, flatness)
            is Line -> out += piece.to
        }
        if (out.size >= most) break
    }
    return out.take(most)
}

private class Box(
    val x0: Double,
    val y0: Double,
    val x1: Double,
    val y1: Double,
) {
    val side get() = maxOf(x1 - x0, y1 - y0)
}

private fun boxOf(strokes: List<Polyline>): Box {
    var x0 = Double.POSITIVE_INFINITY
    var y0 = Double.POSITIVE_INFINITY
    var x1 = Double.NEGATIVE_INFINITY
    var y1 = Double.NEGATIVE_INFINITY
    for (stroke in strokes) {
        for ((x, y) in stroke) {
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            if (y > y1) y1 = y
        }
    }
    return Box(x0, y0, x1, y1)
}

// ── Making it fit ──

/** Ramer, Douglas and Peucker: drops the points that lie within [tolerance] of the line without them. */
private fun simplify(
    stroke: Polyline,
    tolerance: Double,
): Polyline {
    val keep = BooleanArray(stroke.size) { it == 0 || it == stroke.size - 1 }
    val spans = ArrayDeque(listOf(0 to stroke.size - 1))
    while (spans.isNotEmpty()) {
        val (first, last) = spans.removeLast()
        val (ax, ay) = stroke[first]
        val vx = stroke[last].x - ax
        val vy = stroke[last].y - ay
        val long = length2(vx, vy)
        var most = tolerance * tolerance
        var at = -1
        for (i in first + 1 until last) {
            val wx = stroke[i].x - ax
            val wy = stroke[i].y - ay
            val t = if (long == 0.0) 0.0 else maxOf(0.0, minOf(1.0, (wx * vx + wy * vy) / long))
            val off = length2(wx - t * vx, wy - t * vy)
            if (off > most) {
                most = off
                at = i
            }
        }
        if (at < 0) continue
        keep[at] = true
        spans += first to at
        spans += at to last
    }
    return stroke.filterIndexed { i, _ -> keep[i] }
}

private fun segmentsOf(strokes: List<Polyline>) = strokes.sumOf { it.size - 1 }

/** The segments a stroke keeps at least: a closed one stays a triangle, an open one keeps a bend. */
private fun leastOf(stroke: Polyline): Int {
    val first = stroke.first()
    val last = stroke.last()
    val closed = first.x == last.x && first.y == last.y
    return minOf(if (closed) 3 else 2, stroke.size - 1)
}

private class Measured(
    val i: Int,
    val long: Double,
    val least: Int,
)

/**
 * More strokes than there is room for, even at their simplest: those clearly longer than the rest stay, those clearly
 * shorter go, and the others are thinned evenly in the order they were drawn, so that they still cover the same place.
 * Gives the indices that stay.
 */
private fun thinStrokes(
    strokes: List<Polyline>,
    room: Int,
): List<Int> {
    val all = strokes.mapIndexed { i, stroke -> Measured(i, lengthOf(stroke), leastOf(stroke)) }
    var sum = 0
    val first =
        all.sortedWith(compareByDescending<Measured> { it.long }.thenBy { it.i }).find {
            sum += it.least
            sum > room
        } ?: return all.map { it.i }
    var left = room
    var total = 0
    for (one in all) {
        if (one.long > first.long * 2) {
            left -= one.least
        } else if (one.long * 2 >= first.long) {
            total += one.least
        }
    }
    var offered = 0
    var taken = 0
    return all
        .filter { one ->
            if (one.long > first.long * 2) return@filter true
            if (one.long * 2 < first.long) return@filter false
            offered += one.least
            if ((taken + one.least) * total > left * offered) return@filter false
            taken += one.least
            true
        }.map { it.i }
}

/** A point and the size of its triangle when it was put in the heap. */
private class Corner(
    val area: Double,
    val i: Int,
)

/**
 * Visvalingam and Whyatt: takes out, one at a time over the whole drawing, the point that changes it least, the one
 * whose triangle with its two neighbours is the smallest. So a dense patch gives its points up, and a simple stroke
 * keeps its corners. The first drawn goes first when two are equal.
 */
private fun thinPoints(
    strokes: List<Polyline>,
    limit: Int,
): List<Polyline> {
    var extra = segmentsOf(strokes) - limit
    if (extra <= 0) return strokes
    val points = strokes.flatten()
    val before = IntArray(points.size) { it - 1 }
    val after = IntArray(points.size) { it + 1 }
    val area = DoubleArray(points.size) { Double.POSITIVE_INFINITY }
    val gone = BooleanArray(points.size)
    val owner = strokes.flatMapIndexed { k, stroke -> List(stroke.size) { k } }.toIntArray()
    val spare = IntArray(strokes.size) { strokes[it].size - 1 - leastOf(strokes[it]) }

    fun inside(i: Int) = owner.getOrNull(before[i]) == owner[i] && owner.getOrNull(after[i]) == owner[i]

    fun areaOf(i: Int): Double {
        val (ax, ay) = points[before[i]]
        val (bx, by) = points[i]
        val (cx, cy) = points[after[i]]
        return abs((bx - ax) * (cy - ay) - (cx - ax) * (by - ay))
    }

    // A point whose area changed is put in again; its old entry is then passed over.
    val heap = PriorityQueue(compareBy<Corner> { it.area }.thenBy { it.i })

    fun put(i: Int) {
        area[i] = areaOf(i)
        heap += Corner(area[i], i)
    }

    for (i in points.indices) if (inside(i)) put(i)
    while (extra > 0) {
        val corner = heap.poll() ?: break
        val i = corner.i
        if (gone[i] || corner.area != area[i] || spare[owner[i]] == 0) continue
        gone[i] = true
        spare[owner[i]]--
        extra--
        val a = before[i]
        val b = after[i]
        after[a] = b
        before[b] = a
        if (inside(a)) put(a)
        if (inside(b)) put(b)
    }
    var at = 0
    return strokes.map { stroke -> stroke.filter { !gone[at++] } }
}

/** A dot is a small filled disc: its middle and its rim, one stroke. */
private fun disc(middle: Pt): Polyline {
    val near = DOT * 0.5
    val far = DOT * 0.8660254
    val rim =
        listOf(
            Pt(DOT, 0.0),
            Pt(far, near),
            Pt(near, far),
            Pt(0.0, DOT),
            Pt(-near, far),
            Pt(-far, near),
            Pt(-DOT, 0.0),
            Pt(-far, -near),
            Pt(-near, -far),
            Pt(0.0, -DOT),
            Pt(near, -far),
            Pt(far, -near),
            Pt(DOT, 0.0),
        )
    return listOf(middle) + rim.map { Pt(middle.x + it.x, middle.y + it.y) }
}

// ── The sign ──

/** JavaScript's `Math.floor(value + 0.5) | 0`: through Long, so that it wraps instead of saturating. */
private fun roundToWord(value: Double) = floor(value + 0.5).toLong().toInt()

/** Two 32-bit FNV-1a sums over the coordinates in 1/10000. */
private fun keyOf(strokes: List<Polyline>): String {
    var a = 0x811c9dc5.toInt()
    var b = 0x9747b28c.toInt()

    fun mixPart(part: Int) {
        a = (a xor part) * 16777619
        b = ((b xor part) * 16777619) xor (b ushr 15)
    }

    fun mix(word: Int) {
        mixPart(word and 0xffff)
        mixPart(word ushr 16)
    }
    for (stroke in strokes) {
        mix(0x7fffffff)
        for ((x, y) in stroke) {
            mix(roundToWord(x * 10000))
            mix(roundToWord(y * 10000))
        }
    }

    fun hex(word: Int) = word.toUInt().toString(16).padStart(8, '0')
    return hex(a) + hex(b)
}

private fun freeEnds(strokes: List<Polyline>): List<Pt> {
    val ends = mutableListOf<Pt>()
    for (stroke in strokes) {
        if (stroke.size < 2) continue
        val first = stroke.first()
        val last = stroke.last()
        // A closed stroke has no end.
        if (distance(first, last) < 4 || lengthOf(stroke) < SHORT) continue
        ends += first
        ends += last
    }
    return ends.filterIndexed { i, end ->
        ends.withIndex().all { (j, other) -> i == j || distance(end, other) > 4 }
    }
}

/** The measures of a drawing already made of points. [lines] leaves the dots' discs out: no tool lifts there. */
private fun measure(
    strokes: List<Polyline>,
    lines: List<Polyline>,
    drawn: Double = boxOf(strokes).side,
): StoneSign {
    val box = boxOf(strokes)
    val half = (box.side / 2).let { if (it == 0.0) 1.0 else it }
    var length = 0.0
    for (stroke in strokes) {
        for (i in 1 until stroke.size) length += distance(stroke[i], stroke[i - 1])
    }
    return StoneSign(
        key = keyOf(strokes),
        strokes = strokes.map { stroke -> DoubleArray(stroke.size * 2) { if (it % 2 == 0) stroke[it / 2].x else stroke[it / 2].y } },
        mx = (box.x0 + box.x1) / 2,
        my = (box.y0 + box.y1) / 2,
        half = half,
        width = box.x1 - box.x0,
        height = box.y1 - box.y0,
        density = minOf(1.0, maxOf(0.0, (length / half - 3) / 10)),
        ends = freeEnds(lines),
        drawn = drawn,
    )
}

/** What is read of a drawing. */
private fun written(strokes: List<SignStroke>): List<Written> {
    val out = mutableListOf<Written>()
    var left = MAX_LETTERS
    for (stroke in strokes) {
        if (left <= 0) break
        // Each stroke counts for one more, so that a list of empty ones ends too.
        left--
        val d = stroke.d
        val known = stroke.width > 0 && stroke.width <= LARGEST
        out += Written(d.take(left), if (known) stroke.width else PEN, cut = d.length > left)
        left -= d.length
    }
    return out
}

private class Drawn(
    val stroke: List<Pt>,
    val width: Double,
)

private fun read(strokes: List<Written>): StoneSign? {
    val paths = strokes.flatMap(::readPath)
    if (paths.isEmpty()) return null

    // The drawing's own size first, handles included: how fine to cut depends on it.
    val rough =
        boxOf(
            paths.map { path ->
                listOf(path.from) + path.pieces.flatMap { if (it is Curve) listOf(it.a, it.b, it.to) else listOf(it.to) }
            },
        ).side
    val flatness = maxOf(rough, 1e-3) * (FLATNESS / SIGN_SIDE)
    var left = MAX_POINTS
    var pen = 0.0
    val drawn = mutableListOf<Drawn>()
    for (path in paths) {
        if (left < 2) break
        val stroke = flattenPath(path, flatness, left)
        left -= stroke.size
        pen = maxOf(pen, path.width)
        drawn += Drawn(stroke, path.width)
    }

    // Every sign is brought to one size, so that nothing depends on the box it was drawn in.
    val whole = boxOf(drawn.map { it.stroke })
    // No larger than the pen that drew it: the whole drawing is one dot.
    if (whole.side <= maxOf(pen, 1e-6)) return lonelyDot(whole.side)
    val scale = SIGN_SIDE / whole.side

    fun round(value: Double) = floor(value * 10000 + 0.5) / 10000

    fun place(
        x: Double,
        y: Double,
    ) = Pt(round((x - whole.x0) * scale), round((y - whole.y0) * scale))

    var lines = mutableListOf<Polyline>()
    // Index in `lines` of the strokes that are only a touch of the pen.
    val dots = mutableSetOf<Int>()
    for (one in drawn) {
        val box = boxOf(listOf(one.stroke))
        if (box.side <= one.width / 2) {
            val middle = place((box.x0 + box.x1) / 2, (box.y0 + box.y1) / 2)
            dots += lines.size
            lines += listOf(middle, middle)
            continue
        }
        val placed = mutableListOf<Pt>()
        for (point in one.stroke) {
            val next = place(point.x, point.y)
            val last = placed.lastOrNull()
            if (last == null || last.x != next.x || last.y != next.y) placed += next
        }
        // Too short to see once placed: a touch of the pen too.
        if (placed.size < 2) {
            dots += lines.size
            placed += placed[0]
        }
        lines += placed
    }
    // A few dots keep their discs even in a dense drawing. With many of them in one, each stays a point: a dent as wide
    // as the groove.
    var count = segmentsOf(lines)
    // First, the points that nobody can see. Most drawings then fit.
    if (count > MAX_SEGMENTS && count <= MAX_FIRST_PASS) lines = lines.mapTo(mutableListOf()) { simplify(it, FLATNESS) }
    count = segmentsOf(lines)
    val discs = count + dots.size * 12 <= MAX_SEGMENTS || dots.size <= MAX_DISCS
    val limit = MAX_SEGMENTS - (if (discs) dots.size * 12 else 0)
    if (count <= limit) return finish(lines, if (discs) dots else emptySet(), whole.side)
    val stay = thinStrokes(lines, limit - ROOM_FOR_SHAPES)
    val kept = if (discs) stay.indices.filterTo(mutableSetOf()) { stay[it] in dots } else emptySet()
    return finish(thinPoints(stay.map { lines[it] }, limit), kept, whole.side)
}

/** As large as in a drawing, where its rim and its middle still meet: a larger one would be a ring. */
private fun lonelyDot(side: Double): StoneSign {
    val dot = measure(listOf(disc(Pt(0.0, 0.0))), emptyList())
    return StoneSign(dot.key, dot.strokes, dot.mx, dot.my, SIGN_SIDE / 2.2, dot.width, dot.height, 0.0, dot.ends, drawn = side)
}

/** The strokes at [dots] are engraved as discs. */
private fun finish(
    lines: List<Polyline>,
    dots: Set<Int>,
    drawn: Double,
): StoneSign = measure(lines.mapIndexed { i, line -> if (i in dots) disc(line[0]) else line }, lines, drawn)

/**
 * The sign of a drawing, or null when there is nothing in it to engrave. Never throws. It reads the drawing again at
 * every call, which can be slow on a dense one: call it off the main thread and keep the result.
 */
fun signFrom(strokes: List<SignStroke>): StoneSign? = read(written(strokes))

/** How far the tool's square entry and its long way out run into a stroke, in sign units. */
private const val ENTRY = 26.0
private const val EXIT = 70.0

/** A segment is cut again at this length, so that the width follows the stroke smoothly. */
private const val STEP = 9.0

/** Sine of half a turn times [t], [t] in 0..1, within 0.002 (Bhaskara): no engine's own sine. */
private fun halfSine(t: Double) = (16 * t * (1 - t)) / (5 - 4 * t * (1 - t))

private fun sideLength(
    stroke: DoubleArray,
    i: Int,
) = sqrt(length2(stroke[2 * i] - stroke[2 * i - 2], stroke[2 * i + 1] - stroke[2 * i - 1]))

private fun strokeLength(stroke: DoubleArray): Double {
    var length = 0.0
    for (i in 1 until stroke.size / 2) length += sideLength(stroke, i)
    return length
}

/** How wide the tool cuts along one stroke. */
private class Tool(
    stroke: DoubleArray,
    private val density: Double,
) {
    val long = strokeLength(stroke)

    /** A closed stroke has no end: it only swells a little. */
    val closed =
        stroke.size > 4 && sqrt(length2(stroke[0] - stroke[stroke.size - 2], stroke[1] - stroke[stroke.size - 1])) < 4
    private val entry = minOf(ENTRY, long * 0.5)
    private val exit = minOf(EXIT, long * 0.6)

    fun widthAt(s: Double): Double {
        // A touch of the pen: a dent as wide as the groove.
        if (long == 0.0) return 1.0
        if (closed) {
            val swell = halfSine(minOf(1.0, s / long))
            return 1.15 - 0.4 * swell * swell
        }
        val near = maxOf(0.0, 1 - s / entry)
        val far = maxOf(0.0, 1 - (long - s) / exit)
        return (0.98 - 0.12 * density + (0.85 - 0.5 * density) * near * near) * (1 - 0.66 * far * far)
    }
}

/**
 * The drawing as the distance shader reads it, four numbers a segment in each list. [SignSegments.segments] is from and
 * to, in half drawings, y up; [SignSegments.pens] is how far along the drawing its two ends lie, then how wide the tool
 * cuts at each.
 *
 * Every sign is cut by one tool: it goes in square and wide, and comes out in a long point. The first width of a stroke
 * is negative, which tells the shader to cut that end square.
 */
fun signSegments(sign: StoneSign): SignSegments {
    val strokes = sign.strokes
    val total = strokes.fold(0.0) { sum, stroke -> sum + strokeLength(stroke) }.let { if (it == 0.0) 1.0 else it }

    fun parts(
        long: Double,
        step: Double,
    ) = maxOf(1, ceil(long / step).toInt())

    fun countAt(step: Double) = strokes.sumOf { stroke -> (1 until stroke.size / 2).sumOf { parts(sideLength(stroke, it), step) } }
    // A drawing near the shader's limit is cut in longer steps: none of its strokes may be left out.
    var step = STEP
    while (countAt(step) > MAX_SEGMENTS && step < SIGN_SIDE * 2) step *= 1.5

    val count = countAt(step)
    val segments = FloatArray(count * 4)
    val pens = FloatArray(count * 4)
    var at = 0
    var drawn = 0.0
    for (stroke in strokes) {
        val tool = Tool(stroke, sign.density)
        var s = 0.0
        for (i in 1 until stroke.size / 2) {
            val ax = stroke[2 * i - 2]
            val ay = stroke[2 * i - 1]
            val side = sideLength(stroke, i)
            val pieces = parts(side, step)

            fun x(t: Double) = ((ax + (stroke[2 * i] - ax) * t - sign.mx) / sign.half).toFloat()

            fun y(t: Double) = (-(ay + (stroke[2 * i + 1] - ay) * t - sign.my) / sign.half).toFloat()
            for (k in 0 until pieces) {
                val from = s + side * k / pieces
                val to = s + side * (k + 1) / pieces
                val first = i == 1 && k == 0 && !tool.closed && tool.long > 0
                floatArrayOf(x(k.toDouble() / pieces), y(k.toDouble() / pieces), x((k + 1.0) / pieces), y((k + 1.0) / pieces))
                    .copyInto(segments, at)
                floatArrayOf(
                    ((drawn + from) / total).toFloat(),
                    ((drawn + to) / total).toFloat(),
                    ((if (first) -1 else 1) * tool.widthAt(from)).toFloat(),
                    tool.widthAt(to).toFloat(),
                ).copyInto(pens, at)
                at += 4
            }
            s += side
        }
        drawn += tool.long
    }
    return SignSegments(segments, pens)
}
