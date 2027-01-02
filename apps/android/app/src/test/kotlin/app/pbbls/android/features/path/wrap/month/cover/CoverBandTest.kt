package app.pbbls.android.features.path.wrap.month.cover

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothStitch
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.data.cloth.ClothLetters
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.features.path.wrap.WrapLookups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Who is on the cover's band, and where (iOS `CoverBandTests`). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverBandTest {
    private val drawing = listOf(GlyphStroke("M10 10 L190 190", 6.0))
    private val sewnDrawing = listOf(SignStroke("M10 10 L190 190", 6.0))

    private fun cover(souls: List<String>) =
        MonthCover(
            days = emptyList(),
            soulsInOrder = souls.reversed(),
            soulsByPresence = souls,
            inks = emptyList(),
            papers = emptyList(),
        )

    /** People known by these names, in this order of presence. Each one's id is its place, "0" first. */
    private fun band(
        names: List<String>,
        card: Double = 369.0,
        textScale: Double = 1.0,
        unknown: Set<String> = emptySet(),
        undrawn: Set<String> = emptySet(),
        letters: ClothNames = AlphabetNames,
    ): CoverBand? {
        val soul = { id: String ->
            id.toIntOrNull()?.takeIf { id !in unknown }?.let {
                val glyph = Glyph(id = "g$id", strokes = if (id in undrawn) emptyList() else drawing, viewBox = "0 0 200 200")
                SoulWithGlyph(id, names[it], glyph.id, glyph)
            }
        }
        val lookups = WrapLookups({ null }, soul, { null }, { null }, { null }, { null })
        return CoverBand.of(cover(names.indices.map { it.toString() }), lookups, card, textScale, letters)
    }

    private val CoverBand.texts get() = piece.names!!.texts

    /** Each person's left and right edges: their name's measured width, or their 46 points. */
    private fun edges(
        band: CoverBand,
        letters: ClothNames = AlphabetNames,
    ): List<Pair<Double, Double>> =
        band.piece.marks.map { mark ->
            val name = band.texts.firstOrNull { it.x == mark.x }
            val room = maxOf(46.0, name?.let { letters.width(it.text, it.size) } ?: 0.0)
            mark.x - room / 2 to mark.x + room / 2
        }

    private fun gaps(
        band: CoverBand,
        letters: ClothNames = AlphabetNames,
    ): List<Double> = edges(band, letters).zipWithNext { a, b -> b.first - a.second }

    @Test
    fun `a month with nobody has no band`() {
        assertNull(band(emptyList()))
        assertNull(band(listOf("Mara"), unknown = setOf("0")))
    }

    @Test
    fun `a card without a width has no band`() {
        assertNull(band(listOf("Mara"), card = 0.0))
    }

    @Test
    fun `someone with nothing to sew and no drawing gives their place to the next`() {
        val band = band(listOf("Mara", "🌸", "Jules", "Inès"), undrawn = setOf("1"))!!
        assertEquals(listOf("0", "2", "3"), band.people)
    }

    @Test
    fun `someone without a name here gives their place to the next`() {
        val band = band(listOf("Mara", "Elio", "Jules"), unknown = setOf("1"))!!
        assertEquals(listOf("0", "2"), band.people)
        assertEquals(listOf("Mara", "Jules"), band.texts.map { it.text })
    }

    @Test
    fun `five people at most, the most present, centred on the card`() {
        for (count in listOf(1, 2, 3, 5, 9)) {
            val band = band(List(count) { "P$it" })!!
            val shown = minOf(count, 5)
            assertEquals(List(shown) { it.toString() }, band.people)
            assertEquals(List(shown) { "P$it" }, band.texts.map { it.text })
            val edges = edges(band)
            // The band runs 3 points past each side of the card, so both have the same middle.
            assertEquals(edges.first().first, band.piece.width - edges.last().second, 0.001)
        }
    }

    @Test
    fun `a drawing is sewn with its name, and one not here yet leaves bare cloth`() {
        val band = band(listOf("Mara", "Elio"), undrawn = setOf("1"))!!
        assertEquals(listOf(sewnDrawing, null), band.piece.marks.map { it.strokes })
        assertEquals(listOf("Mara", "Elio"), band.texts.map { it.text })
    }

    @Test
    fun `the cover's band is low, so that the ring leads`() {
        val band = band(listOf("Mara", "Elio", "Jules"))!!
        val cloth = band.piece
        assertEquals(375.0, cloth.width, 0.0)
        assertTrue(cloth.height in 80.0..82.0)
        assertTrue(cloth.ends)
        assertEquals(listOf(36.0, 36.0, 36.0), cloth.marks.map { it.side })
        assertEquals(cloth.marks.map { it.x }, band.texts.map { it.x })
        assertEquals(listOf(13.0, 13.0, 13.0), band.texts.map { it.size })
        assertEquals(List(3) { ClothStitch.BACK }, cloth.marks.map { it.stitch })
        // As low as it was before names were sewn: its strip and its foot have not moved.
        assertEquals(81.125, cloth.height, 0.0)
        assertEquals(ClothStrip(51.0, 21.125, band.texts), cloth.names)
        gaps(band).forEach { assertEquals(38.0, it, 0.001) }
    }

    @Test
    fun `long names leave fewer people, whole, rather than five cut`() {
        val names = listOf("Maximilienne", "Grand-Maman", "Jean-Baptiste", "Bartholomé", "Alexandre")
        val band = band(names)!!
        assertEquals(4, band.people.size)
        assertEquals(names.take(4), band.texts.map { it.text })
        assertEquals(5, band(listOf("Mara", "Elio", "Jules", "Inès", "Zoé"))!!.people.size)
    }

    /** A sewn name is wider than the font's was: the row closes up rather than lose its last person. */
    @Test
    fun `five everyday names all keep their place on a card of 361`() {
        val names = listOf("Grand-Maman", "Alexandre", "Camille", "Benjamin", "Clémentine")
        val band = band(names, card = 361.0)!!
        assertEquals(names, band.texts.map { it.text })
        gaps(band).forEach { assertTrue(it >= 6 - 0.001) }
    }

    @Test
    fun `whatever the names and the text, people keep apart and inside the card`() {
        val cases =
            listOf(
                listOf("Marie-Antoinette de la Bartholomé", "Maximilienne de la Grand-Fontaine", "Jean-Baptiste de la Rochefoucauld") to
                    369.0,
                listOf("👨‍👩‍👧 Ana", "محمد", "Marie-Antoinette de la Bartholomé", "Mara", "Elio") to 351.0,
                listOf("👨‍👩‍👧 Ana Marie-Antoinette Bartholomé", "محمد عبد الرحمن بن عبد العزيز آل سعود", "Joséphine 🌸") to 288.0,
            )
        for ((names, card) in cases) {
            for (textScale in listOf(1.0, 1.5)) {
                val band = band(names, card = card, textScale = textScale)!!
                assertEquals(band.people.size, band.texts.size)
                gaps(band).forEach { assertTrue(it >= 6 - 0.001) }
                val edges = edges(band)
                // 16 inside the card, which starts 3 inside the band.
                assertTrue(edges.first().first >= 3 + 16 - 0.001)
                assertTrue(edges.last().second <= band.piece.width - 3 - 16 + 0.001)
            }
        }
    }

    /** The phone's own measures: the double above only guesses at what the alphabet cannot sew. */
    @Test
    fun `Arabic, Chinese and emoji names stay whole and apart as the phone measures them`() {
        val letters = ClothLetters(ApplicationProvider.getApplicationContext())
        val cases =
            listOf(
                listOf("محمد", "李明", "Mara 🌸", "👨‍👩‍👧 Ana", "王小明"),
                listOf("محمد عبد الرحمن بن عبد العزيز آل سعود", "欧阳欧阳欧阳欧阳欧阳欧阳欧阳欧阳", "🌸 Joséphine 👨‍👩‍👧"),
            )
        for (names in cases) {
            for ((card, textScale) in listOf(369.0, 288.0).flatMap { listOf(it to 1.0, it to 1.5) }) {
                val band = band(names, card = card, textScale = textScale, letters = letters)!!
                assertEquals(band.people.size, band.texts.size)
                gaps(band, letters).forEach { assertTrue(it >= 6 - 0.001) }
                val edges = edges(band, letters)
                assertTrue(edges.first().first >= 3 + 16 - 0.001)
                assertTrue(edges.last().second <= band.piece.width - 3 - 16 + 0.001)
                // A name is what was asked without its emoji, or the start of it and an ellipsis.
                band.people.zip(band.texts).forEach { (id, text) ->
                    val asked = names[id.toInt()].replace("🌸", "").replace("👨‍👩‍👧", "").trim()
                    assertTrue(text.text, text.text == asked || asked.startsWith(text.text.removeSuffix("…")))
                }
            }
        }
        val usual = band(cases.first(), letters = letters)!!
        assertEquals(listOf("محمد", "李明", "Mara", "Ana", "王小明"), usual.texts.map { it.text })
    }

    @Test
    fun `only a very long name is cut, and more of it shows with larger text`() {
        val name = "Marie-Antoinette de la Bartholomé"
        val plain = band(listOf(name))!!.texts.first()
        val large = band(listOf(name), textScale = 1.5)!!.texts.first()
        assertTrue(plain.text.endsWith("…"))
        assertTrue(AlphabetNames.width(plain.text, 13.0) <= 97.5)
        assertTrue(AlphabetNames.width(large.text, 19.5) <= 146.25)
    }

    @Test
    fun `a name of emoji alone is not written, and its person keeps their place`() {
        val band = band(listOf("Mara", "🌸", "Jules"))!!
        val marks = band.piece.marks
        assertEquals(listOf("0", "1", "2"), band.people)
        assertEquals(3, marks.size)
        assertEquals(listOf(marks[0].x, marks[2].x), band.texts.map { it.x })
    }

    @Test
    fun `larger text grows the names and the band, up to one and a half, and smaller changes nothing`() {
        val names = listOf("Mara", "Elio", "Jules")
        val usual = band(names)!!
        val large = band(names, textScale = 1.5)!!
        assertEquals(listOf(19.5, 19.5, 19.5), large.texts.map { it.size })
        assertTrue(large.piece.height > usual.piece.height && large.piece.height < 95)
        assertEquals(large, band(names, textScale = 3.0))
        assertEquals(usual, band(names, textScale = 0.8))
    }
}
