package app.pbbls.android.features.path.spine.daytag

import android.app.Application
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

/** Each material writes the day its own way (iOS `DayTagTests`). ICU's English data orders the day first. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class DayTagWordsTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private val wednesday = LocalDate.of(2026, 12, 16)
    private val fr = Locale.FRANCE
    private val en = Locale.US

    private fun words(
        style: DayTagStyle,
        date: LocalDate,
        locale: Locale,
    ) = DayTagWords.words(style, date, locale)

    @Test
    fun `embossed tape is written in capitals`() {
        assertEquals("LUNDI 14", words(DayTagStyle.EMBOSSED, monday, fr))
        // iOS: "WEDNESDAY 16"
        assertEquals("16 WEDNESDAY", words(DayTagStyle.EMBOSSED, wednesday, en))
    }

    @Test
    fun `the typed strip and the card take a capital first letter`() {
        assertEquals("Lundi 14", words(DayTagStyle.TYPED, monday, fr))
        // iOS: "Monday 14"
        assertEquals("14 Monday", words(DayTagStyle.TYPED, monday, en))
        assertEquals("Mercredi 16", words(DayTagStyle.CORNERS, wednesday, fr))
    }

    @Test
    fun `masking tape is written as the locale writes it`() {
        assertEquals("lundi 14", words(DayTagStyle.MASKING, monday, fr))
        // iOS: "Monday 14"
        assertEquals("14 Monday", words(DayTagStyle.MASKING, monday, en))
    }

    @Test
    fun `only the first character is raised to a capital`() {
        assertEquals("Élan vital", DayTagWords.capitalizedFirst("élan vital", fr))
        assertEquals("", DayTagWords.capitalizedFirst("", fr))
    }

    @Test
    fun `a first letter written in two code units is raised whole`() {
        // Deseret "long i", a surrogate pair: neither half has a capital of its own.
        assertEquals("\uD801\uDC00x", DayTagWords.capitalizedFirst("\uD801\uDC28x", fr))
    }

    @Test
    fun `letters are whole graphemes, as iOS splits them`() {
        assertEquals(listOf("é", "t", "e\u0301", " ", "1"), DayTagWords.letters("éte\u0301 1"))
        assertEquals(listOf("👩‍👩‍👧"), DayTagWords.letters("👩‍👩‍👧"))
        assertEquals(emptyList<String>(), DayTagWords.letters(""))
    }

    @Test
    fun `an Arabic word is one run, its letters joined`() {
        // "الاثنين ١٤": set letter by letter, it would come out unjoined and back to front.
        val day = "\u0627\u0644\u0627\u062B\u0646\u064A\u0646 \u0661\u0664"
        assertEquals(listOf(day), DayTagWords.letters(day))
        assertEquals(day, DayTagWords.capitalizedFirst(day, Locale.forLanguageTag("ar")))
    }

    @Test
    fun `a Hebrew word is one run`() {
        // "יום שני, 14"
        val day = "\u05D9\u05D5\u05DD \u05E9\u05E0\u05D9, 14"
        assertEquals(listOf(day), DayTagWords.letters(day))
    }
}
