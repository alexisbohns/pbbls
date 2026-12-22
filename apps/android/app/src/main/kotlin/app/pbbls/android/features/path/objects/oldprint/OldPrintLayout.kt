package app.pbbls.android.features.path.objects.oldprint

import app.pbbls.android.features.path.objects.forms.ObjectDates
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * The old print's measures (port of iOS `OldPrintLayout`, board g6), in units of the print's width (`u = width / 100`): a
 * white border 3.2u round a black frame (1.5u on three sides, 4.4u at its foot, where the film edge is printed), the
 * photo 90.6u wide inside it, and a 17u margin under the frame. The print's height is therefore `26.1u + 90.6u / r`.
 */
object OldPrintLayout {
    /** The white paper round the frame, left, right and top. */
    const val BORDER = 3.2f

    /** The black frame's sides and top. */
    const val FRAME = 1.5f

    /** The frame's foot, which carries the edge markings. */
    const val FOOT = 4.4f
    const val PHOTO = 100f - 2 * (BORDER + FRAME)
    const val MARGIN = 17f

    /** The paper's corners, the frame's and the photo's. */
    const val PAPER_CORNER = 0.35f
    const val FRAME_CORNER = 0.6f
    const val PHOTO_CORNER = 0.7f

    /** The edge markings: their size, and their inset from the frame's sides. */
    const val EDGE = 2.4f
    const val EDGE_INSET = 2.6f

    /** The margin's text and stamp, centred in it: their inset at the sides, and the gap between them. */
    const val TEXT_SIDE = 0.8f
    const val STAMP_GAP = 3f
    const val STAMP_WIDTH = 13f

    const val TITLE = 3.6f
    const val NAMES = 2.8f
    const val NAMES_TRACKING = 0.13f
    const val MARK = 3.6f
    const val EMOTION = 3f

    /** Every model names a fixed count, so the Path and the opened page agree. */
    const val NAMED_IN_FULL = 4

    /** Width over height for a photo of ratio [ratio] (clamped to 0.5…2; null is the pending square). */
    fun aspect(ratio: Float?): Float = 100f / (BORDER + FRAME + PHOTO / ObjectSizes.clampedRatio(ratio) + FOOT + MARGIN)

    /** The photo's height in units. */
    fun photoHeight(ratio: Float?): Float = PHOTO / ObjectSizes.clampedRatio(ratio)

    /** The film edge may be set down to this fraction of its size when its three runs do not fit the foot. */
    const val EDGE_MIN_SCALE = 0.7f

    /** The least blank between two runs of the film edge, in units. */
    const val EDGE_GAP = 1f

    /**
     * How much of its size the film edge is set at: 1 while its runs ([runWidths], px) and the [EDGE_GAP] each side of the
     * middle one fit [room] (px), else what fits, never under [EDGE_MIN_SCALE] (past it a run truncates), as iOS's
     * `minimumScaleFactor` shrinks them.
     */
    fun edgeScale(
        runWidths: List<Float>,
        gap: Float,
        room: Float,
    ): Float {
        val used = runWidths.sum() + gap * (runWidths.size - 1)
        if (used <= 0f || used <= room) return 1f
        return (room / used).coerceIn(EDGE_MIN_SCALE, 1f)
    }

    /** The film edge's three runs, leading to trailing. */
    data class Edge(
        val leading: String,
        val centre: String,
        val trailing: String,
    )

    /**
     * The film edge printed in the frame's foot: "▸ 3", then the date and the time on the date locale's own patterns
     * ("03/08/2026 · 19:05", "08/03/2026 · 7:05 PM"), then "3A". The day of the month either side is film decoration, not
     * a sentence.
     */
    fun edge(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): Edge {
        val day = at.atZone(zone).dayOfMonth
        val centre = ObjectDates.numericDate(at, zone, locale) + " · " + ObjectDates.time(at, zone, locale)
        return Edge("▸ $day", centre, "${day}A")
    }
}
