package app.pbbls.android.features.path.spine.logic

import app.pbbls.android.features.path.objects.forms.ObjectDates
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/**
 * The Path's day words (iOS `SpineDates.weekdayDay` and `longDay`), from ICU skeletons through [ObjectDates]'s one
 * cached formatter. A day is a calendar date, not an instant: it is formatted at noon UTC with the formatter's zone UTC,
 * so no zone moves it across midnight.
 */
internal object DayDates {
    /** "EEEEd": "Thursday 5", "jeudi 5": a calendar cell's name and a tag's words. */
    fun weekdayDay(
        date: LocalDate,
        locale: Locale,
    ): String = ObjectDates.format("EEEEd", date.atNoonUtc(), UTC, locale)

    /** "EEEEMMMMd": "Monday, October 5", "lundi 5 octobre": a day's heading. */
    fun longDay(
        date: LocalDate,
        locale: Locale,
    ): String = ObjectDates.format("EEEEMMMMd", date.atNoonUtc(), UTC, locale)

    /** "Monday, October 5, 2026", "lundi 5 octobre 2026": the same, of another year. */
    fun longDayAndYear(
        date: LocalDate,
        locale: Locale,
    ): String = ObjectDates.fullDate(date.atNoonUtc(), UTC, locale)

    /** ICU knows `UTC`, not the offset `Z`. */
    private val UTC: ZoneId = ZoneId.of("UTC")

    private fun LocalDate.atNoonUtc() = atTime(12, 0).toInstant(ZoneOffset.UTC)
}
