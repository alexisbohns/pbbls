package app.pbbls.android.features.path.spine.logic

import kotlin.math.max
import kotlin.math.min

/**
 * The open Path's measures, in dp (iOS `SpineLayout.Open`): the Path without its rail, every object centred in the
 * page. An object keeps its host's sizing (`ObjectSizes.pathWidth`, `CardSizes.size`) fed with [column], so it stays
 * under its intensity's height cap. [FEED_TOP] is the list's own top padding, once; every other pad sits under a row.
 */
internal object OpenLayout {
    /** The page's side margin; an entry leads here. */
    const val MARGIN = 20f
    const val MAX_COLUMN = 330f

    /** Under the calendar or the tiles, above the first day's line. */
    const val FEED_TOP = 12f

    /** From a day's last object (or a still day's line) to the next day's line. */
    const val DAY_TOP = 40f

    /** From a day's line to its first object. */
    const val LABEL_GAP = 14f

    /** Between the objects of a day. */
    const val OBJECT_GAP = 28f

    /** Under the week's last day. */
    const val DAY_BOTTOM = 34f

    /** The width less both margins, at most [MAX_COLUMN]: 330 at 393. */
    fun column(width: Float): Float = min(width - 2 * MARGIN, MAX_COLUMN)

    /** An object's leading x, centred in the page, never inside the margin. */
    fun objectX(
        width: Float,
        objectWidth: Float,
    ): Float = max((width - objectWidth) / 2, MARGIN)

    /** The pad under an object: [OBJECT_GAP] to the day's next one, else [DAY_TOP] to the next day's line, or [DAY_BOTTOM] under the week's last. */
    fun objectPadBottom(
        lastOfDay: Boolean,
        lastDay: Boolean,
    ): Float =
        when {
            !lastOfDay -> OBJECT_GAP
            lastDay -> DAY_BOTTOM
            else -> DAY_TOP
        }

    /** The pad under a day's line: [LABEL_GAP] to its first object; a still day is its line alone, then [DAY_TOP] to the next line, or [DAY_BOTTOM] when last. */
    fun linePadBottom(
        hasMoments: Boolean,
        lastDay: Boolean,
    ): Float =
        when {
            hasMoments -> LABEL_GAP
            lastDay -> DAY_BOTTOM
            else -> DAY_TOP
        }
}
