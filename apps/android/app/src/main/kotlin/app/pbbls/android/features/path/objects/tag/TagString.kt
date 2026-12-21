package app.pbbls.android.features.path.objects.tag

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import kotlin.math.cos
import kotlin.math.sin

/** One turn round a side of the print, in the print's own units (its top-leading corner at the origin, before its tilt). */
@Immutable
data class TagTurn(
    val start: Offset,
    val end: Offset,
    val reach: Offset,
)

/** A band across the print, in the print's own units. */
@Immutable
data class TagBand(
    val start: Offset,
    val end: Offset,
)

/**
 * The tag's string, computed from the assembly's layout (port of iOS `TagString.Geometry`): every path is in object units
 * (`size.width == 100`); the caller scales them once to the frame it draws in.
 *
 * - With a photo: the string goes twice round the print at 40 % of its height. Its two bands cross the print's face
 *   ([over]); where it turns round the sides ([under]) it is drawn below the print, so a turn shows only past the print's
 *   edge, coming from behind. It knots on the face ([knot]: a bow, two tails) and its lead runs to the tag's eyelet and
 *   through it ([lead]).
 * - Without a photo: it leaves the eyelet in a loop ([over]) and knots at the eyelet ([knot]), two short tails over the tag.
 *
 * [turns], [bands] and [knotOnPrint] are in the print's own frame; [lead], [leadPoints], [leadEnd] and the loop's points are
 * in the object's. [core] is the knot's core (an ellipse to fill, not stroke).
 */
class TagStringGeometry(
    val turns: List<TagTurn>,
    val bands: List<TagBand>,
    val knotOnPrint: Offset,
    val leadEnd: Offset,
    val lead: Path,
    val under: Path,
    val over: Path,
    val knot: Path,
    val core: Path,
    /** The lead's on-curve points as drawn, object units: from the knot, through the eyelet, round its rim. */
    val leadPoints: List<Offset>,
    val loopStart: Offset,
    val loopEnd: Offset,
    val loopApex: Offset,
)

object TagString {
    /**
     * The string for [layout]. A mirrored layout (right-to-left) is drawn with mirrored tilts, and the knot's shapes are
     * mirrored with it ([mirrored] must say so).
     */
    fun geometry(
        layout: TagAssembly.Layout,
        mirrored: Boolean,
    ): TagStringGeometry {
        val sign = if (mirrored) -1f else 1f
        val tagTilt = if (layout.print == null) 0f else sign * TagAssembly.TAG_TILT
        val eyelet = TagAssembly.eyeletCentre(layout, tagTilt)
        // Board px to object units: the board's tag is 176 px wide.
        val px = layout.tag.width / 100f / 1.76f
        val print = layout.print
        return if (print != null) {
            wrapped(print, eyelet, px, sign * TagAssembly.PRINT_TILT, sign)
        } else {
            loop(layout, eyelet, px, sign)
        }
    }

    /** A path that records the on-curve points it passes through. */
    private class Pen(
        private val into: MutableList<Offset>? = null,
    ) {
        val path = Path()

        fun move(to: Offset) {
            path.moveTo(to.x, to.y)
            into?.add(to)
        }

        fun line(to: Offset) {
            path.lineTo(to.x, to.y)
            into?.add(to)
        }

        fun curve(
            to: Offset,
            control1: Offset,
            control2: Offset,
        ) {
            path.cubicTo(control1.x, control1.y, control2.x, control2.y, to.x, to.y)
            into?.add(to)
        }

        fun quad(
            to: Offset,
            control: Offset,
        ) {
            path.quadraticTo(control.x, control.y, to.x, to.y)
            into?.add(to)
        }
    }

    private fun ellipse(
        centre: Offset,
        radius: Float,
    ): Path = Path().apply { addOval(Rect(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius)) }

    /** The print's own units into the object's: moved to its corner, turned about its centre. */
    private fun placement(
        rect: Rect,
        degrees: Float,
    ): (Offset) -> Offset {
        val centre = rect.center
        val angle = Math.toRadians(degrees.toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        return { p ->
            val dx = p.x + rect.left - centre.x
            val dy = p.y + rect.top - centre.y
            Offset(centre.x + dx * c - dy * s, centre.y + dx * s + dy * c)
        }
    }

    /** Twice round the print, knotted on its face, then to the eyelet. */
    private fun wrapped(
        print: Rect,
        eyelet: Offset,
        px: Float,
        printTilt: Float,
        flip: Float,
    ): TagStringGeometry {
        val width = print.width
        val height = print.height
        val top = 0.4f * height
        // Two strands of a 2.6 px string, 5 px apart (board f2).
        val gap = 5f * px
        val bottom = top + gap
        // The bands pass the edges by a hair, so the turn joins them with no seam.
        val overshoot = 0.4f * px
        // A turn starts and ends under the print and reaches past its side.
        val tuck = 2.2f * px
        val bulge = 8f * px
        val bands =
            listOf(
                TagBand(Offset(-overshoot, top), Offset(width + overshoot, top)),
                TagBand(Offset(-overshoot, bottom), Offset(width + overshoot, bottom)),
            )
        val middle = (top + bottom) / 2f
        val leading = TagTurn(Offset(tuck, top), Offset(tuck, bottom), Offset(0.5f * tuck - 0.5f * bulge, middle))
        val trailing =
            TagTurn(Offset(width - tuck, top), Offset(width - tuck, bottom), Offset(width - 0.5f * tuck + 0.5f * bulge, middle))

        // The knot two thirds across the face, between the bands (leading-to-trailing).
        val knotX = if (flip > 0f) 0.62f * width else 0.38f * width
        val knot = Offset(knotX, middle)

        val toObject = placement(print, printTilt)
        val under = Pen()
        for ((turn, control) in listOf(leading to -bulge, trailing to width + bulge)) {
            under.move(toObject(turn.start))
            under.quad(toObject(turn.end), toObject(Offset(control, middle)))
        }
        val over = Pen()
        for (band in bands) {
            over.move(toObject(band.start))
            over.line(toObject(band.end))
        }
        val knotInObject = toObject(knot)
        val points = mutableListOf<Offset>()
        return TagStringGeometry(
            turns = listOf(leading, trailing),
            bands = bands,
            knotOnPrint = knot,
            leadEnd = eyelet,
            lead = lead(knotInObject, eyelet, px, flip, Pen(points)),
            under = under.path,
            over = over.path,
            knot = bow(knot, px, flip, toObject),
            core = ellipse(knotInObject, 3.2f * px),
            leadPoints = points,
            loopStart = Offset.Zero,
            loopEnd = Offset.Zero,
            loopApex = Offset.Zero,
        )
    }

    /** The bow on the print's face (board f2): two loops either side of the knot, two tails. */
    private fun bow(
        knot: Offset,
        px: Float,
        flip: Float,
        toObject: (Offset) -> Offset,
    ): Path {
        fun at(
            x: Float,
            y: Float,
        ) = toObject(Offset(knot.x + flip * x * px, knot.y + y * px))
        val k = toObject(knot)
        val bow = Pen()
        bow.move(k)
        bow.curve(at(-18f, 1f), at(-14f, -12f), at(-26f, -6f))
        bow.curve(k, at(-13f, 5f), at(-6f, 2f))
        bow.curve(at(22f, -5f), at(8f, -12f), at(24f, -14f))
        bow.curve(k, at(20f, 1f), at(8f, 1f))
        bow.move(k)
        bow.curve(at(-22f, 14f), at(-6f, 6f), at(-14f, 12f))
        bow.move(k)
        bow.curve(at(-6f, 20f), at(3f, 7f), at(1f, 14f))
        return bow.path
    }

    /** The lead: from the knot, sagging a little, to the eyelet; then through it and round its rim. */
    private fun lead(
        knot: Offset,
        eyelet: Offset,
        px: Float,
        flip: Float,
        pen: Pen,
    ): Path {
        val dx = eyelet.x - knot.x
        val dy = eyelet.y - knot.y

        fun rim(
            x: Float,
            y: Float,
        ) = Offset(eyelet.x + flip * x * px, eyelet.y + y * px)
        pen.move(knot)
        pen.curve(
            eyelet,
            Offset(knot.x + 0.375f * dx, knot.y + 0.29f * dy),
            Offset(knot.x + 0.69f * dx, knot.y + 0.65f * dy),
        )
        pen.curve(rim(1f, -10f), rim(5f, -2f), rim(6f, -8f))
        pen.curve(rim(-5f, -2f), rim(-4f, -12f), rim(-8f, -6f))
        return pen.path
    }

    /** The lone tag's loop, rising from the eyelet and back, knotted there. */
    private fun loop(
        layout: TagAssembly.Layout,
        eyelet: Offset,
        px: Float,
        flip: Float,
    ): TagStringGeometry {
        val t = layout.tag.width / 100f

        fun at(
            x: Float,
            y: Float,
        ) = Offset(eyelet.x + flip * x * t, eyelet.y + y * t)
        // The apex sits a string's thickness under the object's top.
        val apexY = layout.tag.top - TagAssembly.LOOP_RISE + 1.6f * t
        val start = at(-1.3f, -0.6f)
        val end = at(1.4f, -0.9f)
        val apex = Offset(eyelet.x - flip * 1.5f * t, apexY)
        val over = Pen()
        over.move(start)
        over.curve(apex, at(-12f, -13f), Offset(eyelet.x - flip * 11f * t, apexY))
        over.curve(end, Offset(eyelet.x + flip * 8f * t, apexY), at(10f, -14f))

        // The knot at the eyelet: a turn round its rim, then two short tails over the tag.
        fun board(
            x: Float,
            y: Float,
        ) = Offset(eyelet.x + flip * x * px, eyelet.y + y * px)
        val knot = Pen()
        knot.move(board(-4f, 2f))
        knot.curve(board(4f, 8f), board(-6f, 8f), board(0f, 12f))
        knot.curve(board(2f, -2f), board(7f, 4f), board(4f, -1f))
        knot.move(eyelet)
        knot.curve(board(20f, 4f), board(7f, 2f), board(14f, 0f))
        knot.curve(board(30f, 14f), board(25f, 7f), board(25f, 12f))
        knot.move(eyelet)
        knot.curve(board(8f, 15f), board(4f, 6f), board(3f, 12f))
        return TagStringGeometry(
            turns = emptyList(),
            bands = emptyList(),
            knotOnPrint = Offset.Zero,
            leadEnd = Offset.Zero,
            lead = Path(),
            under = Path(),
            over = over.path,
            knot = knot.path,
            core = ellipse(eyelet, 3f * px),
            leadPoints = emptyList(),
            loopStart = start,
            loopEnd = end,
            loopApex = apex,
        )
    }
}
