package app.pbbls.android.core.ui.render.stone

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * An ink stamp's glyph is iOS's (`PebbleMarkGeometry.glyph`): 56 % of the outline box's shorter side, centred in the
 * box, every stroke at the carve whatever its stored width. The seal's own glyph (default placement and weights) keeps
 * the lit stone's slot and its stroke weights.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SealBoxGlyphTest {
    @get:Rule
    val compose = createComposeRule()

    private fun glyph(width: Double) =
        PebbleGlyph(
            id = "g$width",
            strokes = listOf(GlyphStroke("M 40 100 L 160 100", width), GlyphStroke("M 100 40 L 100 160", width)),
            viewBox = "0 0 200 200",
        )

    @Test
    fun `the glyph is placed as iOS's formula gives it, for every valence`() {
        // 0.56 x the shorter side of the outline box (337 x 270, 350 x 350, 335 x 400), centred.
        val expected =
            mapOf(
                ValenceSizeGroup.SMALL to Triple(151.2f, 92.9f, 59.4f),
                ValenceSizeGroup.MEDIUM to Triple(196f, 77f, 77f),
                ValenceSizeGroup.LARGE to Triple(187.6f, 73.7f, 106.2f),
            )
        Valence.entries.forEach { valence ->
            val (side, x, y) = expected.getValue(valence.sizeGroup)
            val place = sealBoxGlyphPlacement(valence.sizeGroup, viewBoxSide = 200f)
            assertEquals("$valence side", side, place.a * 200f, 0.01f)
            assertEquals("$valence x", x, place.e, 0.01f)
            assertEquals("$valence y", y, place.f, 0.01f)
        }
    }

    @Test
    fun `the strokes land inside that square`() {
        val lines = sealBoxGlyphLines(glyph(6.0), ValenceSizeGroup.SMALL)
        assertEquals(2, lines.size)
        val bounds = lines.map { it.path.getBounds() }
        // The horizontal stroke spans 40..160 of the 200 box: 60 % of the glyph square, centred on the box.
        assertEquals(92.9f + 151.2f * 0.2f, bounds[0].left, 0.01f)
        assertEquals(92.9f + 151.2f * 0.8f, bounds[0].right, 0.01f)
        assertEquals(59.4f + 151.2f * 0.5f, bounds[0].top, 0.01f)
    }

    @Test
    fun `an ink stamp's strokes ignore their stored width and the seal's keep it`() {
        assertTrue(sealBoxGlyphLines(glyph(4.0), ValenceSizeGroup.MEDIUM).all { it.weightScale == 1f })
        assertTrue(sealBoxGlyphLines(glyph(6.0), ValenceSizeGroup.MEDIUM).all { it.weightScale == 1f })
        // The default seal's glyph is unchanged: the stone's slot, at the stroke's width over the engine's 6.
        val narrow = sealGlyphLines(glyph(4.0), ValenceSizeGroup.MEDIUM, Valence.NEUTRAL_MEDIUM.polarity)
        assertTrue(narrow.all { it.weightScale == 4f / 6f })
        val sealed = sealGlyphLines(glyph(6.0), ValenceSizeGroup.MEDIUM, Valence.NEUTRAL_MEDIUM.polarity)
        assertTrue(sealed.all { it.weightScale == 1f })
        assertTrue(narrow.zip(sealed).all { (a, b) -> a.path.getBounds() == b.path.getBounds() })
    }

    /** One ink for every role: the dark pixels are then the print's own. */
    private val black =
        EmotionPalette(
            primary = Color.Black,
            secondary = Color.Black,
            light = Color.Black,
            surface = Color.Black,
            dark = Color.Black,
            shaded = Color.Black,
            primaryHex = "#000000",
            secondaryHex = "#000000",
            lightHex = "#000000",
            surfaceHex = "#000000",
            darkHex = "#000000",
            shadedHex = "#000000",
        )

    @Composable
    private fun Stamp(
        tag: String,
        glyph: PebbleGlyph,
        placement: SealGlyphPlacement,
    ) {
        val seal =
            rememberSealPrint(Valence.NEUTRAL_MEDIUM, black, glyph, Color.White, SealVariant.PRINT, glyphPlacement = placement)
        Canvas(Modifier.size(120.dp).background(Color.White).testTag(tag)) {
            drawSeal(seal, size.width, SealInkWeights.forWidth(size.width, minCarve = 1.dp.toPx()))
        }
    }

    private fun pixels(tag: String): PixelMap = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    private fun PixelMap.inked(): Int {
        var n = 0
        for (y in 0 until height) for (x in 0 until width) if (this[x, y].red < 0.5f) n++
        return n
    }

    @Test
    fun `weighted, a width-4 glyph and a width-6 one of the same path ink the same amount`() {
        compose.setContent {
            PebblesTheme {
                Row {
                    Stamp("four", glyph(4.0), SealGlyphPlacement.OUTLINE_BOX)
                    Stamp("six", glyph(6.0), SealGlyphPlacement.OUTLINE_BOX)
                }
            }
        }
        val four = pixels("four").inked()
        val six = pixels("six").inked()
        assertTrue("some ink", six > 0)
        assertEquals("four $four six $six", six.toFloat(), four.toFloat(), 0.01f * six)
    }
}
