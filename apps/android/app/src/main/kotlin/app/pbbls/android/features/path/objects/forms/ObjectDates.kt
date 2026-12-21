package app.pbbls.android.features.path.objects.forms

import android.icu.text.DateFormat
import android.icu.util.GregorianCalendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/**
 * Where every moment object's dates come from: one locale and one zone for the printed dates (a film edge, a stamp,
 * a postmark) and the TalkBack sentence alike. Each is an ICU skeleton, the iOS one verbatim, so the locale's own
 * order, separators and hour cycle decide the look; a pinned pattern would be wrong in half the languages.
 *
 * In the app the locale is the configuration's first (`LocalConfiguration.current.locales[0]`: the app's language with
 * the device's region and hour cycle) and the zone `ZoneId.systemDefault()`. A region-less locale (`fr`, `en`, as the
 * per-app language picker sets it) formats like any other.
 *
 * The calendar is Gregorian whatever the locale's own (iOS pins it): a Buddhist or Hijri locale prints the same year the
 * moment was lived in. A formatter is made once per skeleton, locale and zone, and used under its own lock (ICU's are
 * not thread safe).
 */
object ObjectDates {
    private class Slot(
        val format: DateFormat,
    )

    private val slots = HashMap<String, Slot>()

    internal fun format(
        skeleton: String,
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String {
        val key = "$skeleton|${locale.toLanguageTag()}|${zone.id}"
        val slot =
            synchronized(slots) {
                slots.getOrPut(key) {
                    val ulocale = ULocale.forLocale(locale)
                    val icuZone = TimeZone.getTimeZone(zone.id)
                    val calendar = GregorianCalendar(icuZone, ulocale)
                    Slot(DateFormat.getInstanceForSkeleton(calendar, skeleton, ulocale))
                }
            }
        return synchronized(slot) { slot.format.format(Date.from(at)) }
    }

    /** "mon", "lun": the short weekday, lowercase, a trailing period dropped. */
    fun shortWeekday(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("EEE", at, zone, locale).lowercase(locale).removeSuffix(".")

    /** "Sunday, March 1, 2026", "dimanche 1 mars 2026". */
    fun fullDate(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("EEEEdMMMMy", at, zone, locale)

    /** "Sun, Jul 12, 2026", "dim. 12 juil. 2026": a stamp's date. */
    fun stampDate(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("EEEdMMMy", at, zone, locale)

    /** "Oct 8, 2026", "8 oct. 2026": a tag's struck date. */
    fun dayMonthYear(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("dMMMy", at, zone, locale)

    /** "08/03/2026", "03/08/2026": a film edge's numeric date, two-digit day and month. */
    fun numericDate(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("ddMMyyyy", at, zone, locale)

    /** "07/11/26", "11/07/26": a postmark's struck date, numerals only, in the locale's order. */
    fun shortNumericDate(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("ddMMyy", at, zone, locale)

    /** "10:15 AM", "10:15": the time on the locale's clock. */
    fun time(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String = format("jmm", at, zone, locale)
}
