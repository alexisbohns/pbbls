package app.pbbls.android.features.path.objects.tag

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.pbbls.android.features.path.objects.forms.ObjectInsets
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The tag's assembly (port of iOS `TagAssembly`, board f2 "la ficelle"), in units of the object's width (`u = width / 100`,
 * so `size.width == 100`).
 *
 * - Without a photo: the tag alone, 100u wide and 157u tall, under the loop of its string, which rises 22u above it.
 * - With a photo: a small white-bordered print at (6, 6), the photo fitted in a 71u x 66u box at its ratio (clamped to
 *   0.5..2), and the tag, 52u wide, at `x = 43`, hanging from the print's lower edge (`y = max(print.bottom - 16, 30)`).
 *   The object ends at the tag's foot.
 *
 * The print is drawn at -1.5 degrees and the tag at +4 degrees inside these upright rectangles ([PRINT_TILT], [TAG_TILT]):
 * the layout frame the hosts measure stays straight. The tag's own measures are in tag units, `t = tag.width / 100`.
 * Pure geometry: nothing here draws.
 */
object TagAssembly {
    /** The tag's height over its width (board f2: 276 / 176). */
    const val TAG_SHAPE = 1.57f

    /** The loop's rise above a lone tag. */
    const val LOOP_RISE = 22f

    /** The photo's box inside the print, and the print's white border. */
    const val PHOTO_BOX_WIDTH = 71f
    const val PHOTO_BOX_HEIGHT = 66f
    val PHOTO_BOX = Size(PHOTO_BOX_WIDTH, PHOTO_BOX_HEIGHT)
    const val BORDER = 2.4f
    val PRINT_ORIGIN = Offset(6f, 6f)

    /** The tag beside a print: its width, its leading edge, how far it rides up the print, and its highest top. */
    const val ASSEMBLED_TAG_WIDTH = 52f
    const val ASSEMBLED_TAG_X = 43f
    const val TAG_OVERLAP = 16f
    const val TAG_HIGHEST = 30f

    /** The print's and the tag's tilts in the assembly, in degrees (leading-to-trailing; mirrored for right-to-left). */
    const val PRINT_TILT = -1.5f
    const val TAG_TILT = 4f

    // The tag, in tag units.

    /** The shoulders: cut from 25 % and 75 % of the width at the top to 11 % of the height at the sides. */
    const val SHOULDER_INSET = 0.25f
    const val SHOULDER_DROP = 0.11f

    /** The eyelet's centre from the tag's top, the reinforcing ring's and the eyelet's diameters. */
    const val EYELET_TOP = 10f
    const val RING = 17f
    const val EYELET = 9f

    /** The stone: its width, its tallest (so it ends above the words) and its top. */
    const val STONE_WIDTH = 44f
    const val STONE_HEIGHT = 44f
    const val STONE_TOP = 20f

    /** The text block: its top, its sides and its foot. */
    const val TEXT_TOP = 68f
    const val TEXT_LEADING = 8.5f
    const val TEXT_TRAILING = 7.4f
    const val TEXT_BOTTOM = 6.8f

    /** Type, in tag units. */
    const val STAMP = 4.9f
    const val TITLE = 13f
    const val NAMES = 4.8f
    const val NAMES_TRACKING = 0.13f
    const val MARK = 6f
    const val EXCERPT = 6.8f
    const val EMOTION = 4.8f
    const val EMOTION_TRACKING = 0.3f

    /** The date stamp's tilt, in degrees. */
    const val STAMP_TILT = -2.2f

    /** The string's thickness, and its twist's dash and gap. */
    const val STRING = 1.5f
    const val TWIST = 0.7f
    const val TWIST_GAP = 1.3f

    /** Every model names a fixed count, so the Path and the opened page agree. */
    const val NAMED_IN_FULL = 3

    private const val WIDTH = 100f

    /**
     * Where everything sits, in object units. [print] is the print, border included (null without a photo); [loop] is true
     * when the string rises from the eyelet in a loop (no photo).
     */
    @Immutable
    data class Layout(
        val size: Size,
        val tag: Rect,
        val print: Rect?,
        val loop: Boolean,
    ) {
        /** The same assembly seen in a mirror, for right-to-left: rects flipped across the width. */
        val mirrored: Layout
            get() {
                fun flip(rect: Rect) = Rect(size.width - rect.right, rect.top, size.width - rect.left, rect.bottom)
                return Layout(size, flip(tag), print?.let(::flip), loop)
            }
    }

    /**
     * The assembly for no photo ([hasPhoto] false: the lone tag under its loop) or for a photo of ratio [ratio] (clamped to
     * 0.5..2). A photo of unknown ratio is the pending square print.
     */
    fun layout(
        hasPhoto: Boolean,
        ratio: Float?,
    ): Layout {
        if (!hasPhoto) {
            val tag = Rect(0f, LOOP_RISE, WIDTH, LOOP_RISE + WIDTH * TAG_SHAPE)
            return Layout(Size(WIDTH, tag.bottom), tag, null, loop = true)
        }
        val r = ObjectSizes.clampedRatio(ratio)
        val photo =
            if (r >= PHOTO_BOX_WIDTH / PHOTO_BOX_HEIGHT) {
                Size(PHOTO_BOX_WIDTH, PHOTO_BOX_WIDTH / r)
            } else {
                Size(PHOTO_BOX_HEIGHT * r, PHOTO_BOX_HEIGHT)
            }
        val print =
            Rect(
                PRINT_ORIGIN.x,
                PRINT_ORIGIN.y,
                PRINT_ORIGIN.x + photo.width + 2 * BORDER,
                PRINT_ORIGIN.y + photo.height + 2 * BORDER,
            )
        val top = max(print.bottom - TAG_OVERLAP, TAG_HIGHEST)
        val tag = Rect(ASSEMBLED_TAG_X, top, ASSEMBLED_TAG_X + ASSEMBLED_TAG_WIDTH, top + ASSEMBLED_TAG_WIDTH * TAG_SHAPE)
        return Layout(Size(WIDTH, tag.bottom), tag, print, loop = false)
    }

    /**
     * Width over height: a lone tag for no photo, the assembly at the (clamped) ratio otherwise; a photo still probing is the
     * pending square.
     */
    fun aspect(
        ratio: Float?,
        hasPhoto: Boolean,
    ): Float {
        val size = layout(hasPhoto, ratio).size
        return size.width / size.height
    }

    /** The eyelet's centre in object units, the tag's tilt applied ([tilt] in degrees, about the tag's centre). */
    fun eyeletCentre(
        layout: Layout,
        tilt: Float,
    ): Offset {
        val tag = layout.tag
        val t = tag.width / 100f
        val local = Offset(tag.center.x, tag.top + EYELET_TOP * t)
        return rotate(local, tag.center, tilt)
    }

    /**
     * How far the tilted print's and tag's corners pass the upright frame, in object units, either way round (left to right and
     * mirrored, so leading and trailing are equal); zero where they stay inside. The raster's room takes it.
     */
    fun overhang(layout: Layout): ObjectInsets {
        var top = 0f
        var side = 0f
        var bottom = 0f
        for ((placed, sign) in listOf(layout to 1f, layout.mirrored to -1f)) {
            val tilted = mutableListOf(placed.tag to (if (placed.print == null) 0f else sign * TAG_TILT))
            placed.print?.let { tilted += it to sign * PRINT_TILT }
            for ((rect, tilt) in tilted) {
                for (corner in corners(rect)) {
                    val turned = rotate(corner, rect.center, tilt)
                    top = max(top, -turned.y)
                    bottom = max(bottom, turned.y - layout.size.height)
                    side = max(side, max(-turned.x, turned.x - layout.size.width))
                }
            }
        }
        return ObjectInsets(top = top, leading = side, bottom = bottom, trailing = side)
    }

    /** The four corners of [rect]: top-left, top-right, bottom-right, bottom-left. */
    fun corners(rect: Rect): List<Offset> =
        listOf(
            Offset(rect.left, rect.top),
            Offset(rect.right, rect.top),
            Offset(rect.right, rect.bottom),
            Offset(rect.left, rect.bottom),
        )

    /** [point] turned by [degrees] (clockwise on screen) about [about]. */
    fun rotate(
        point: Offset,
        about: Offset,
        degrees: Float,
    ): Offset {
        if (degrees == 0f) return point
        val angle = Math.toRadians(degrees.toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        val dx = point.x - about.x
        val dy = point.y - about.y
        return Offset(about.x + dx * c - dy * s, about.y + dx * s + dy * c)
    }
}
