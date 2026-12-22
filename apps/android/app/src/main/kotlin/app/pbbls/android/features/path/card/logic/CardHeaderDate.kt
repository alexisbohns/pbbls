package app.pbbls.android.features.path.card.logic

import app.pbbls.android.features.path.objects.forms.ObjectDates
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/** The moment's date as the opened page's header prints it (iOS `CardDateline.header`). */
object CardHeaderDate {
    /** "Sam. 12 déc. 2026 · 20:30": the stamp's date, the time on a two-digit hour, the first letter capitalised. */
    fun header(
        at: OffsetDateTime,
        zone: ZoneId,
        locale: Locale,
    ): String {
        val instant = at.toInstant()
        val line = "${ObjectDates.stampDate(instant, zone, locale)} · ${ObjectDates.twoDigitTime(instant, zone, locale)}"
        return line.replaceFirstChar { it.titlecase(locale) }
    }

    /** What TalkBack reads for the header: the full weekday and month, the year, then the short time. */
    fun spoken(
        at: OffsetDateTime,
        zone: ZoneId,
        locale: Locale,
    ): String = ObjectDates.fullDateTime(at.toInstant(), zone, locale)
}
