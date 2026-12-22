package app.pbbls.android.features.path.card.logic

import android.app.Application
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/** The opened page's header date, as printed and as TalkBack reads it (iOS `CardDatelineTests`). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class CardHeaderDateTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val saturday = OffsetDateTime.parse("2026-12-12T19:30:00Z")
    private val dawn = OffsetDateTime.parse("2026-11-12T03:30:00Z")

    @Test
    fun headerFrench() {
        assertEquals("Sam. 12 déc. 2026 · 20:30", CardHeaderDate.header(saturday, paris, Locale.FRANCE))
    }

    @Test
    fun headerEnglish() {
        assertEquals("Sat, 12 Dec 2026 · 20:30", CardHeaderDate.header(saturday, paris, Locale.UK))
    }

    @Test
    fun headerTwoDigitHour() {
        assertEquals("Jeu. 12 nov. 2026 · 04:30", CardHeaderDate.header(dawn, paris, Locale.FRANCE))
        assertEquals("Thu, 12 Nov 2026 · 04:30", CardHeaderDate.header(dawn, paris, Locale.UK))
    }

    // A 12-hour clock's own pattern prints "8:30"; iOS pads it. U+202F stands before AM and PM.
    @Test
    fun headerTwoDigitHourOnATwelveHourClock() {
        assertEquals("Sat, Dec 12, 2026 · 08:30\u202FPM", CardHeaderDate.header(saturday, paris, Locale.US))
        assertEquals("Thu, Nov 12, 2026 · 04:30\u202FAM", CardHeaderDate.header(dawn, paris, Locale.US))
    }

    @Test
    fun headerMidnightAndNoonOnATwelveHourClock() {
        val midnight = OffsetDateTime.parse("2026-12-11T23:00:00Z")
        val noon = OffsetDateTime.parse("2026-12-12T11:00:00Z")
        assertEquals("Sat, Dec 12, 2026 · 12:00\u202FAM", CardHeaderDate.header(midnight, paris, Locale.US))
        assertEquals("Sat, Dec 12, 2026 · 12:00\u202FPM", CardHeaderDate.header(noon, paris, Locale.US))
    }

    // Japanese prints `H:mm` by default.
    @Test
    fun headerTwoDigitHourInJapanese() {
        assertEquals("2026年11月12日(木) · 04:30", CardHeaderDate.header(dawn, paris, Locale.JAPAN))
    }

    @Test
    fun headerZone() {
        val newYork = ZoneId.of("America/New_York")
        assertEquals("Sam. 12 déc. 2026 · 14:30", CardHeaderDate.header(saturday, newYork, Locale.FRANCE))
        assertEquals("samedi 12 décembre 2026 à 14:30", CardHeaderDate.spoken(saturday, newYork, Locale.FRANCE))
    }

    @Test
    fun spokenFrench() {
        assertEquals("samedi 12 décembre 2026 à 20:30", CardHeaderDate.spoken(saturday, paris, Locale.FRANCE))
    }

    @Test
    fun spokenEnglish() {
        assertEquals("Saturday, 12 December 2026 at 20:30", CardHeaderDate.spoken(saturday, paris, Locale.UK))
    }

    // The per-app language picker sets `fr` or `en` with no region.
    @Test
    fun regionlessLocales() {
        for (locale in listOf(Locale.forLanguageTag("fr"), Locale.forLanguageTag("en"))) {
            assertTrue(CardHeaderDate.header(saturday, paris, locale).isNotBlank())
            assertTrue(CardHeaderDate.spoken(saturday, paris, locale).isNotBlank())
        }
    }

    // Gregorian whatever the locale's own calendar, so the header agrees with the object under it. This ICU already
    // gives th-TH a Gregorian calendar, so the second tag asks for the Buddhist one (2569) outright.
    @Test
    fun thaiHeaderPrintsTheGregorianYear() {
        for (tag in listOf("th-TH", "th-TH-u-ca-buddhist")) {
            val thai = Locale.forLanguageTag(tag)
            val header = CardHeaderDate.header(saturday, paris, thai)
            val spoken = CardHeaderDate.spoken(saturday, paris, thai)
            assertTrue("$tag: $header", header.contains("2026"))
            assertTrue("$tag: $spoken", spoken.contains("2026"))
        }
    }
}
