package app.pbbls.android.core.common.cloth

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `packages/cloth/src/letters.test.ts`, and the widths the app measures without reading a file. */
class ClothLettersTest {
    private val lines = clothLines()

    private fun lines(text: String) = checkNotNull(lines.of(text, 0.0)) { "no lines for $text" }

    private fun dots(lettered: Lettered) = lettered.strokes.filter { it.size == 2 }

    @Test
    fun `names in the scripts of the font have their lines`() {
        val names =
            listOf(
                "Grand-Maman",
                "Zoé",
                "Øystein",
                "D'Arcy",
                "D’Arcy",
                "Łukasz",
                "Nguyễn Thị Ánh",
                "Straße",
                "Ελένη",
                "Юлія",
                "Marie…",
                "Ana & Bo",
                "Jean\u2011Luc",
            )
        for (name in names) {
            val lettered = lines(name)
            assertTrue(name, lettered.strokes.isNotEmpty())
            assertTrue(name, lettered.strokes.all { stroke -> stroke.all { it.isFinite() } })
            val xs = lettered.strokes.flatMap { stroke -> stroke.filterIndexed { i, _ -> i % 2 == 0 } }
            assertTrue(name, xs.min() > -60)
            assertTrue(name, xs.max() < lettered.width + 60)
        }
    }

    @Test
    fun `one missing sign is enough to give nothing`() {
        for (name in listOf("李", "محمد", "Ana 李", "Zoé 🌸", "q̂")) {
            assertNull(name, lines.of(name, 0.0))
            assertNull(name, ClothAlphabet.width(name, 17.0))
        }
        assertNotNull(lines.of("constructor", 0.0))
    }

    @Test
    fun `a dot is a knot`() {
        assertEquals(1, dots(lines("i")).size)
        assertEquals(2, dots(lines("ï")).size)
        assertEquals(0, dots(lines("ı")).size)
        assertTrue(dots(lines("i")).single()[1] < -550)
    }

    @Test
    fun `an accent apart from its letter is one sign with it`() {
        val apart = lines("Zoe\u0301")
        val composed = lines("Zoé")
        assertEquals(composed.width, apart.width, 0.0)
        assertEquals(composed.strokes.map { it.toList() }, apart.strokes.map { it.toList() })
        assertEquals(ClothAlphabet.width("Zoé", 17.0), ClothAlphabet.width("Zoe\u0301", 17.0))
    }

    @Test
    fun `an accented letter is sewn as its letter, and more`() {
        val plain = lines("e")
        val accented = lines("é")
        assertEquals(plain.strokes.map { it.toList() }, accented.strokes.take(plain.strokes.size).map { it.toList() })
        assertEquals(plain.strokes.size + 1, accented.strokes.size)
    }

    @Test
    fun `letters stand with their kerning, and what more is asked between them`() {
        val a = lines("A")
        val v = lines("V")
        val both = lines("AV")
        assertTrue(both.width < a.width + v.width - 20)
        assertEquals(v.strokes[0][0] + both.width - v.width, both.strokes[a.strokes.size][0], 0.0)
        assertEquals(lines("AVA").width + 40, lines.of("AVA", 20.0)!!.width, 0.0)
        val nothing = lines.of("", 20.0)!!
        assertEquals(0.0, nothing.width, 0.0)
        assertTrue(nothing.strokes.isEmpty())
    }

    @Test
    fun `every sign it holds has lines, but for the spaces`() {
        val signs = ClothAlphabetData.SIGNS.flatMap { (_, signs) -> signs.codePoints().toArray().map { String(Character.toChars(it)) } }
        assertTrue(signs.size > 800)
        for (sign in signs) {
            // A sign that composes into another is never read by its own name.
            val lettered = lines.of(sign, 0.0) ?: continue
            assertTrue(sign, lettered.width > 0)
            assertEquals(sign, sign.isNotBlank() && sign.any { !Character.isSpaceChar(it) }, lettered.strokes.isNotEmpty())
            for (stroke in lettered.strokes) {
                stroke.forEachIndexed { i, value ->
                    if (i % 2 == 0) {
                        assertTrue(sign, value > -200 && value < lettered.width + 200)
                    } else {
                        assertTrue(sign, kotlin.math.abs(value + 350) < 800)
                    }
                }
            }
        }
    }

    @Test
    fun `the widths measured without a file are those of the lines`() {
        val size = 13.0
        val names = listOf("Mara", "Grand-Maman", "Zoé", "Zoe\u0301", "Øystein", "D'Arcy", "Łukasz", "AVA", "Jean\u2011Luc", "A", "")
        for (name in names) {
            val lettered = lines.of(name, ClothData.Name.SPACING * 1000 / size)!!
            assertEquals(name, lettered.width * size / 1000, ClothAlphabet.width(name, size)!!, GoldenCloth.TOLERANCE)
        }
        assertNull(ClothAlphabet.width("李", size))
    }

    @Test
    fun `the lines of a name are the same at every reading`() {
        assertArrayEquals(lines("é").strokes.first(), lines("é").strokes.first(), 0.0)
    }
}
