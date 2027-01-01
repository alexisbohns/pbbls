package app.pbbls.android.features.path.sentence

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import app.pbbls.android.core.designsystem.DarkScheme
import app.pbbls.android.core.designsystem.LightScheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.testing.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The emotions' words read on the page, over the palettes the server really holds (seeded 2026-09-12). */
class EmotionInkTest {
    private val families =
        mapOf(
            "anger" to listOf("#8E4242FF", "#C17575FF", "#F4ECECFF", "#8E42421A", "#1C0D0DFF", "#632E2EFF"),
            "fear" to listOf("#7B5E99FF", "#AE91CCFF", "#F2EFF5FF", "#7B5E991A", "#19131FFF", "#56426BFF"),
            "joy" to listOf("#A15C08FF", "#CF8C39FF", "#FAF6EAFF", "#A15C081A", "#201202FF", "#714006FF"),
            "peace" to listOf("#487C5AFF", "#80BF96FF", "#EDF2EEFF", "#487C5A1A", "#0E1912FF", "#32573FFF"),
            "pride" to listOf("#A9478AFF", "#EA91CEFF", "#F6EDF3FF", "#A9478A1A", "#220E1CFF", "#763261FF"),
            "sadness" to listOf("#59658AFF", "#8C98BDFF", "#EEF0F3FF", "#59658A1A", "#12141CFF", "#3E4761FF"),
            "shame" to listOf("#868686FF", "#B9B9B9FF", "#F3F3F3FF", "#8686861A", "#1B1B1BFF", "#5E5E5EFF"),
        ).mapValues { (_, hex) -> EmotionPalette.fromHex(hex[0], hex[1], hex[2], hex[3], hex[4], hex[5])!! }

    private fun assertReads(
        what: String,
        ink: Color,
        ground: Color,
        least: Double,
    ) {
        val ratio = contrastRatio(ink, ground)
        assertTrue("$what: $ratio", ratio >= least)
    }

    @Test
    fun `every word reads on the page and on its cell, by day and by night`() {
        for (isNight in listOf(false, true)) {
            val page = if (isNight) DarkScheme.surface else LightScheme.surface
            families.forEach { (family, palette) ->
                val ink = EmotionInk(palette, isNight)
                val of = "$family, night $isNight"
                // 20 sp semibold is the smallest a word is written in: WCAG's large text.
                assertReads("word, $of", ink.word, page, LARGE)
                assertReads("shortcut, $of", ink.label, page, SMALL)
                assertReads("cell, $of", ink.label, ink.cell.compositeOver(page), SMALL)
                assertReads("picked cell, $of", ink.onPressedCell, ink.pressedCell, SMALL)
            }
        }
    }

    @Test
    fun `only a colour too light is darkened, in its own hue`() {
        val anger = families.getValue("anger")
        assertEquals("dark enough as it is", anger.primary, EmotionInk(anger, isNight = false).label)
        val grey = EmotionInk(families.getValue("shame"), isNight = false).label
        assertEquals(grey.red, grey.green, GREY)
        assertEquals(grey.red, grey.blue, GREY)
        assertTrue(grey.red < families.getValue("shame").primary.red)
    }

    private companion object {
        const val LARGE = 3.0
        const val SMALL = 4.5
        const val GREY = 0.01f
    }
}
