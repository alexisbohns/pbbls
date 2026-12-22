package app.pbbls.android.features.path.objects.instant

import app.pbbls.android.features.path.objects.forms.ObjectDates
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * The instant print's measures (port of iOS `InstantLayout`, board l1 prise 1), in units of the print's width
 * (`u = width / 100`): the photo window 6u from the left, the right and the top, 88u wide and `88u / r` tall, over a
 * 27u bottom margin. The print's height is therefore `33u + 88u / r`.
 */
object InstantLayout {
    /** The paper around the photo, left, right and top. */
    const val BORDER = 6f
    const val WINDOW = 88f
    const val MARGIN = 27f

    /** The text's first line, under the photo. */
    const val TEXT_TOP = 2.6f

    /** The text column stops this far short of the trailing edge, for the stamp. */
    const val TEXT_TRAILING = 20f
    const val STAMP_WIDTH = 14f

    /** The stamp's distance from the trailing and bottom edges. */
    const val STAMP_INSET = 2f

    const val TITLE = 8.5f
    const val DATE = 3.7f
    const val NAMES = 3.1f
    const val NAMES_TRACKING = 0.13f
    const val MARK = 5f

    /** Every model names a fixed count, so the Path and the opened page agree. */
    const val NAMED_IN_FULL = 4

    /** Width over height for a photo of ratio [ratio] (clamped to 0.5…2; null is the pending square). */
    fun aspect(ratio: Float?): Float = 100f / (BORDER + WINDOW / ObjectSizes.clampedRatio(ratio) + MARGIN)

    /** The photo window's height in units. */
    fun windowHeight(ratio: Float?): Float = WINDOW / ObjectSizes.clampedRatio(ratio)

    /**
     * "sam. 11 juil. 2026 · 22:40", "Sat, Jul 11, 2026 · 10:40 PM": the date stamp's abbreviated weekday, day, month and
     * year, then the time, on the locale's own patterns.
     */
    fun dateLine(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = ObjectDates.stampDate(at, zone, locale) + " · " + ObjectDates.time(at, zone, locale)
}
