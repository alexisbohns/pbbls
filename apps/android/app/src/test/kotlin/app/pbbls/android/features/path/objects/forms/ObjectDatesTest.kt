package app.pbbls.android.features.path.objects.forms

import android.app.Application
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/** Every date a moment object prints, from the iOS skeletons through ICU, in the app's date locale. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class ObjectDatesTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val fr = Locale.FRANCE
    private val us = Locale.US

    private fun at(iso: String): Instant = OffsetDateTime.parse(iso).toInstant()

    @Test
    fun `a stamp reads its date and time`() {
        val at = at("2026-07-11T22:40:00+02:00")
        assertEquals("sam. 11 juil. 2026 · 22:40", ObjectDates.stampDate(at, paris, fr) + " · " + ObjectDates.time(at, paris, fr))
    }

    @Test
    fun `a tag's struck date`() {
        val at = at("2026-10-08T21:00:00+02:00")
        assertEquals("8 OCT. 2026", ObjectDates.dayMonthYear(at, paris, fr).uppercase(fr))
        assertEquals("21:00", ObjectDates.time(at, paris, fr))
        assertEquals("OCT 8, 2026", ObjectDates.dayMonthYear(at, paris, us).uppercase(us))
        assertEquals("9:00\u202FPM", ObjectDates.time(at, paris, us))
    }

    @Test
    fun `a film edge's numeric date follows the locale's order`() {
        val at = at("2026-08-03T19:05:00+02:00")
        assertEquals("03/08/2026", ObjectDates.numericDate(at, paris, fr))
        assertEquals("08/03/2026", ObjectDates.numericDate(at, paris, us))
        assertEquals("7:05\u202FPM", ObjectDates.time(at, paris, us))
    }

    @Test
    fun `a postmark's two-digit year`() {
        val at = at("2026-07-11T22:40:00+02:00")
        assertEquals("11/07/26", ObjectDates.shortNumericDate(at, paris, fr))
        assertEquals("07/11/26", ObjectDates.shortNumericDate(at, paris, us))
    }

    @Test
    fun `the short weekday is lowercase, uncluttered by its period`() {
        val at = at("2026-11-22T16:05:00+01:00")
        assertEquals("DIM", ObjectDates.shortWeekday(at, paris, fr).uppercase(fr))
        assertEquals("SUN", ObjectDates.shortWeekday(at, paris, us).uppercase(us))
        assertEquals("dim", ObjectDates.shortWeekday(at, paris, fr))
    }

    @Test
    fun `the full date`() {
        val at = at("2026-07-12T22:40:00+02:00")
        assertEquals("dimanche 12 juillet 2026", ObjectDates.fullDate(at, paris, fr))
    }

    @Test
    fun `the zone moves the day`() {
        val at = at("2026-07-11T23:30:00+00:00")
        assertEquals("12/07/2026", ObjectDates.numericDate(at, paris, fr))
        assertEquals("11/07/2026", ObjectDates.numericDate(at, ZoneId.of("UTC"), fr))
    }

    // Review Focus 5: the per-app language picker sets `fr` or `en` with no region.
    @Test
    fun regionlessLocalesFormat() {
        val at = at("2026-07-12T22:40:00+02:00")
        for (locale in listOf(Locale("fr"), Locale("en"))) {
            val all =
                listOf(
                    ObjectDates.shortWeekday(at, paris, locale),
                    ObjectDates.fullDate(at, paris, locale),
                    ObjectDates.stampDate(at, paris, locale),
                    ObjectDates.dayMonthYear(at, paris, locale),
                    ObjectDates.numericDate(at, paris, locale),
                    ObjectDates.shortNumericDate(at, paris, locale),
                    ObjectDates.time(at, paris, locale),
                )
            all.forEach { assertTrue("$locale: blank date in $all", it.isNotBlank()) }
        }
    }

    @Test
    fun `a Buddhist calendar locale still prints the Gregorian year, as iOS pins it`() {
        val at = at("2026-07-12T22:40:00+02:00")
        assertTrue(ObjectDates.numericDate(at, paris, Locale.forLanguageTag("th-TH-u-ca-buddhist")).contains("2026"))
    }
}
