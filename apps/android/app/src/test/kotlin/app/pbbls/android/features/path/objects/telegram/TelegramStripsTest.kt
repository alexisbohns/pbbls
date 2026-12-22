package app.pbbls.android.features.path.objects.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.BreakIterator
import java.util.Locale

/**
 * `telegram`: the message pasted on the form as strips of tape, in capitals, "STOP" at each sentence's end. The strips are laid
 * out by a pure function over a measure, here one unit per grapheme (port of iOS `TelegramStripsTests`, cases verbatim).
 */
class TelegramStripsTest {
    private val fr: Locale = Locale.FRANCE
    private val en: Locale = Locale.US

    private fun graphemes(text: String): List<String> {
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT)
        breaks.setText(text)
        val out = mutableListOf<String>()
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            out += text.substring(start, end)
            start = end
            end = breaks.next()
        }
        return out
    }

    private val measure: (String) -> Float = { graphemes(it).size.toFloat() }
    private val family = "👨‍👩‍👧‍👦"

    // The message

    @Test
    fun `sentence ends become STOP, the word stop stays`() {
        assertEquals(
            "IL A DIT OUI STOP RENDEZ-VOUS DIMANCHE STOP ÇA STOP STOP",
            TelegramStrips.message("Il a dit oui", "Rendez-vous dimanche. Ça stop!", fr),
        )
    }

    @Test
    fun `french capitals keep their accents`() {
        assertEquals("ÉTÉ STOP GARÇON", TelegramStrips.message("été", "garçon", fr))
    }

    @Test
    fun `a name alone ends with STOP`() {
        assertEquals("UNE NUIT SANS SOMMEIL STOP", TelegramStrips.message("  Une nuit sans sommeil ", null, fr))
        assertEquals("UNE NUIT SANS SOMMEIL STOP", TelegramStrips.message("Une nuit sans sommeil.", "", fr))
    }

    @Test
    fun `an excerpt alone is the message`() {
        assertEquals("STILL AWAKE STOP COUNTED BREATHS", TelegramStrips.message(null, "Still awake. Counted   breaths", en))
        assertEquals("STILL AWAKE STOP", TelegramStrips.message(" ", "Still awake.", en))
    }

    @Test
    fun `a name that ends its sentence gets one STOP, not two`() {
        assertEquals(
            "SHE SAID YES STOP LUNCH ON SUNDAY STOP",
            TelegramStrips.message("She said yes!", "Lunch on Sunday.", en),
        )
    }

    @Test
    fun `an excerpt the database cut mid-sentence takes no trailing STOP`() {
        assertEquals(
            "NIGHT STOP THREE TWELVE AND STILL THE EYES",
            TelegramStrips.message("Night", "Three twelve and still the eyes", en),
        )
    }

    @Test
    fun `an ellipsis ends a sentence like a period, once`() {
        assertEquals("AND THEN STOP", TelegramStrips.message(null, "And then…", en))
        assertEquals("AND THEN STOP NOTHING", TelegramStrips.message(null, "And then... nothing", en))
        assertEquals("QUOI STOP NON", TelegramStrips.message(null, "Quoi ?! Non", fr))
    }

    @Test
    fun `apostrophes, hyphens, decimals and emoji are kept`() {
        assertEquals(
            "MUM’S PLACE STOP RENDEZ-VOUS AT 3.5 KM 🎉 STOP YES",
            TelegramStrips.message("Mum’s place", "Rendez-vous at 3.5 km 🎉. Yes", en),
        )
        assertEquals("L'ÉTÉ STOP", TelegramStrips.message("l'été", null, fr))
    }

    @Test
    fun `marks inside a sentence keep the closers and apostrophes after them`() {
        assertEquals("(ETC.), OK", TelegramStrips.message(null, "(etc.), ok", en))
        assertEquals("THE U.S.'S FLAG", TelegramStrips.message(null, "The U.S.'s flag", en))
        // At a sentence's end the closers stay and the mark becomes STOP.
        assertEquals("IL A DIT «OUI» STOP PUIS", TelegramStrips.message(null, "Il a dit «oui.» Puis", fr))
    }

    /** Today's behaviour, pinned: an abbreviation's period ends a sentence, ß uppercases to SS, a mark glued to an emoji stays. */
    @Test
    fun `abbreviations, sharp s and a mark before an emoji, as they are today`() {
        assertEquals("DR STOP MARTIN EST VENU STOP", TelegramStrips.message(null, "Dr. Martin est venu.", fr))
        assertEquals("STRASSE STOP", TelegramStrips.message("Straße", null, Locale.GERMANY))
        assertEquals("FINI.🎉 BRAVO", TelegramStrips.message(null, "Fini.🎉 Bravo", fr))
        assertEquals("FINI STOP 🎉 BRAVO", TelegramStrips.message(null, "Fini. 🎉 Bravo", fr))
    }

    @Test
    fun `right-to-left text is not uppercased, its sentence marks become STOP`() {
        assertEquals(
            "לילה בלי שינה STOP עדיין ער STOP ספרתי נשימות",
            TelegramStrips.message("לילה בלי שינה", "עדיין ער. ספרתי נשימות", en),
        )
        assertEquals("هل أنت مستيقظ STOP نعم", TelegramStrips.message(null, "هل أنت مستيقظ؟ نعم", en))
    }

    @Test
    fun `nothing to say is an empty message and no strips`() {
        assertEquals("", TelegramStrips.message(null, null, en))
        assertEquals("", TelegramStrips.message("  ", "\n", en))
        assertTrue(TelegramStrips.lines("", listOf(20f, 20f), measure).isEmpty())
        assertTrue(TelegramStrips.lines("A B", emptyList(), measure).isEmpty())
    }

    @Test
    fun `no-break and ideographic spaces count as spaces, as they do on ios`() {
        assertEquals("A B STOP", TelegramStrips.message("A B", " \u00A0\u3000", en))
        assertEquals("ONE TWO", TelegramStrips.message(null, "one\u00A0two\u3000", en))
    }

    // The strips

    @Test
    fun `greedy on words, one strip per width`() {
        val lines = TelegramStrips.lines("IL A DIT OUI STOP RENDEZ-VOUS", listOf(12f, 12f, 12f, 12f), measure)
        assertEquals(listOf("IL A DIT OUI", "STOP", "RENDEZ-VOUS"), lines)
    }

    @Test
    fun `a long message - four strips, each within its width, the last ends with an ellipsis`() {
        val words = (0 until 60).joinToString(" ") { "WORD${it % 10}" }
        assertTrue(words.length >= 300)
        val widths = listOf(20f, 20f, 14f, 14f)
        val lines = TelegramStrips.lines(words, widths, measure)
        assertEquals(4, lines.size)
        for ((line, width) in lines.zip(widths)) {
            assertTrue(line, measure(line) <= width)
        }
        assertTrue(lines.last().endsWith("…"))
    }

    @Test
    fun `a word wider than its strip breaks between characters, nothing is lost before the ellipsis`() {
        val word = (0 until 160).map { ('A'.code + it % 26).toChar() }.joinToString("")
        val widths = listOf(20f, 20f, 14f, 14f)
        val lines = TelegramStrips.lines(word, widths, measure)
        assertEquals(listOf(20, 20, 14, 14), lines.map { graphemes(it).size })
        assertTrue(lines.last().endsWith("…"))
        val kept = lines.joinToString("").replace("…", "")
        assertTrue(word.startsWith(kept))
        assertEquals(67, graphemes(kept).size)
    }

    @Test
    fun `a word that fits nowhere still fills a strip and the rest follows`() {
        assertEquals(
            listOf("AB", "CDEFGH", "IJKL M"),
            TelegramStrips.lines("AB CDEFGHIJKL M", listOf(6f, 6f, 6f), measure),
        )
    }

    @Test
    fun `an emoji is never split`() {
        val run = family.repeat(30)
        val lines = TelegramStrips.lines(run, listOf(8f, 8f, 5f, 5f), measure)
        assertEquals(4, lines.size)
        for (line in lines) {
            assertTrue(line, graphemes(line).all { it == family || it == "…" })
        }
        assertTrue(lines.last().endsWith("…"))
    }

    @Test
    fun `an emoji of every kind survives the cut`() {
        // A flag, a skin tone, a keycap, a ZWJ couple with a hair colour, and a combining accent: one grapheme each.
        val kinds = listOf("🇫🇷", "👍🏽", "1️⃣", "👩🏽‍🦰", "e\u0301")
        for (kind in kinds) {
            assertEquals(kind, 1, graphemes(kind).size)
            val lines = TelegramStrips.lines(kind.repeat(12), listOf(3f, 3f, 2f), measure)
            for (line in lines) {
                assertTrue("$kind in $line", graphemes(line).all { it == kind || it == "…" })
            }
        }
    }

    @Test
    fun `the ellipsis fits even on a strip one character wide`() {
        assertEquals(listOf("…"), TelegramStrips.lines("ABC DEF", listOf(1f), measure))
    }

    @Test
    fun `a message that fits exactly takes no ellipsis`() {
        assertEquals(listOf("ABCD", "EFGH"), TelegramStrips.lines("ABCD EFGH", listOf(4f, 4f), measure))
        // The next word exactly fills the rest of a strip after earlier words.
        assertEquals(listOf("AB CD EF", "GHIJ"), TelegramStrips.lines("AB CD EF GHIJ", listOf(8f, 4f), measure))
    }

    @Test
    fun `a grapheme wider than its strip takes the strip, and leaves no empty one`() {
        assertEquals(listOf(family), TelegramStrips.lines(family, listOf(0.5f, 5f), measure))
        assertEquals(listOf(family, "AB"), TelegramStrips.lines("$family AB", listOf(0.5f, 5f), measure))
    }

    @Test
    fun `the words box counts the excerpt's words`() {
        assertEquals(5, TelegramStrips.wordCount("Il a dit oui. Rendez-vous"))
        assertEquals(0, TelegramStrips.wordCount(null))
        assertEquals(3, TelegramStrips.wordCount("  one\ttwo\nthree  "))
    }
}
