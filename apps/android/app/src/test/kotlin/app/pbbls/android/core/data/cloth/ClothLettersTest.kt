package app.pbbls.android.core.data.cloth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.common.cloth.ClothAlphabet
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.cloth.LetterSlice
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

private const val PER_POINT = 6.0
private const val PAD = 12.0

/** The names' place in a band 393 points wide, 108 points down. */
private val STRIP = ClothStrip(top = 108.0, height = 26.0, texts = emptyList())

/** The whole strip, in pixels. */
private val WHOLE = LetterSlice(x = 0, y = 720, width = 417 * 6, height = 156)

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClothLettersTest {
    private val letters = ClothLetters(ApplicationProvider.getApplicationContext())

    private fun mask(
        text: String,
        slice: LetterSlice = WHOLE,
    ) = letters.mask(listOf(ClothName(text, 196.5, 16.0)), STRIP, PAD, slice, PER_POINT)

    private fun sewn(
        name: String,
        size: Double = 16.0,
    ) = letters.sewn(name, size, ClothData.Lettering.WIDEST)

    @Test
    fun `an emoji cannot be sewn`() {
        assertEquals("Ana", sewn("👨‍👩‍👧 Ana"))
        assertEquals("Léa", sewn("Léa 🌸"))
        assertEquals("Ana Bo", sewn("👩‍👧 Ana 🇫🇷 2️⃣ Bo ❤️"))
        assertEquals("Zoé 2", sewn("Zoé 2"))
    }

    @Test
    fun `a name of emoji alone becomes empty`() {
        assertEquals("", sewn("🌸👨‍👩‍👧 🇫🇷"))
    }

    @Test
    fun `spaces collapse`() {
        assertEquals("Ana Maria", sewn("  Ana \t\u00A0 Maria \n"))
    }

    @Test
    fun `a cut name ends in an ellipsis and is no wider than asked`() {
        val long = sewn("Marie-Antoinette Bartholomé")
        assertTrue(long, long.startsWith("Marie-Anto") && long.endsWith("…"))
        assertTrue(letters.width(long, 16.0) <= ClothData.Lettering.WIDEST)
        // Written as it is, it is not cut again.
        assertEquals(long, sewn(long))
    }

    @Test
    fun `a sign that shows nothing does not send a name to the font`() {
        for (name in listOf("Zoé\u200B", "Zoé\uFE0F", "\u200FZoé", "Zoé \u200B", "Zo\u200Dé", "Zo\u00ADé")) {
            assertEquals(name, "Zoé", sewn(name, 17.0))
        }
        assertEquals("", sewn("\u200B\u200F", 17.0))
    }

    /** Persian and Hindi: the joiner changes the letters beside it. */
    @Test
    fun `a name left to the font keeps its joiners`() {
        for (name in listOf("می\u200Cشود", "क्\u200Dष")) assertEquals(name, sewn(name, 17.0))
    }

    @Test
    fun `a name in Arabic keeps its letters`() {
        assertEquals("محمد", sewn("محمد"))
        assertTrue(mask("محمد").any { it == 255.toByte() })
    }

    @Test
    fun `a name the alphabet knows is as wide as its thread, another as the font writes it`() {
        assertEquals(ClothAlphabet.width("Grand-Maman", 17.0)!!, letters.width("Grand-Maman", 17.0), 0.0)
        assertTrue(letters.width("李娜", 17.0) > 20)
    }

    @Test
    fun `a name left to the font is spaced by points, whatever its size, as on the iPhone`() {
        // The font's own advances double with the size; the spacing after each sign does not. Four more signs, four
        // more spacings, however the platform counts those at the ends.
        fun spacingOf(text: String) = 2 * letters.width(text, 17.0) - letters.width(text, 34.0)

        assertEquals(4 * ClothData.Lettering.SPACING, spacingOf("李明李明李明") - spacingOf("李明"), 0.01)
    }

    @Test
    fun `difficult names are whole, and clear at the edges of their strip`() {
        for (name in listOf("Grand-Maman", "Nguyễn Thị Ánh", "محمد", "李娜", "Åsa", "Ẫj", "Z̤͔̀́̂̃̄̅̆̇oé", "W".repeat(40))) {
            val text = sewn(name)
            assertTrue(name, letters.width(text, 16.0) <= ClothData.Lettering.WIDEST)
            val mask = mask(text)
            assertEquals(WHOLE.width * WHOLE.height, mask.size)
            assertTrue(name, mask.any { it == 255.toByte() })
            // A point clear all around: the shader looks that far for the edge of a letter.
            mask.forEachIndexed { i, cover ->
                val x = i % WHOLE.width
                val y = i / WHOLE.width
                if (minOf(x, y, minOf(WHOLE.width - 1 - x, WHOLE.height - 1 - y)) < 6) {
                    assertEquals("$name at $x, $y", 0, cover.toInt())
                }
            }
        }
    }

    @Test
    fun `two slices of one name agree where they overlap`() {
        val name = "Nguyễn Thị Ánh"
        val whole = mask(name)
        for (x in listOf(1101, 1250)) {
            val part = mask(name, LetterSlice(x, 720, 301, 156))
            assertTrue(part.any { it != 0.toByte() })
            for (row in 0 until 156) {
                val from = row * WHOLE.width + x
                assertArrayEquals(
                    whole.copyOfRange(from, from + 301),
                    part.copyOfRange(row * 301, (row + 1) * 301),
                )
            }
        }
    }

    /** The ink of an L is at its left and at its foot. Row 0 is the top. */
    @Test
    fun `letters stand upright, around their middle, on the line`() {
        val mask = mask("L")
        val ink = mask.indices.filter { (mask[it].toInt() and 0xFF) > 127 }
        val columns = ink.map { it % WHOLE.width }
        val rows = ink.map { it / WHOLE.width }
        val column = (columns.min() + columns.max()) / 2
        val row = (rows.min() + rows.max()) / 2
        assertTrue(columns.count { it < column } > ink.size * 6 / 10)
        assertTrue(rows.count { it > row } > ink.size * 6 / 10)
        assertTrue(abs(column / 6.0 - 208.5) < 2)
        // 18 points under the strip's top.
        assertTrue("${rows.max()}", abs(rows.max() - 18 * 6) <= 2)
    }

    @Test
    fun `no name leaves an empty mask`() {
        assertTrue(mask("").all { it == 0.toByte() })
    }
}
