package app.pbbls.android.features.path.card.block.logic

import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.EmotionPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seven seeded categories' `shaded` / `secondary` hexes, copied from
 * `20260912120000_seed_emotion_reference_data.sql` (the ink starts from them).
 */
private data class Category(
    val slug: String,
    val secondary: String,
    val shaded: String,
) {
    val palette: EmotionPalette = blockPalette(secondary, shaded)
}

private fun blockPalette(
    secondary: String,
    shaded: String,
): EmotionPalette =
    checkNotNull(
        EmotionPalette.fromHex(
            primaryHex = "#808080FF",
            secondaryHex = secondary,
            lightHex = "#F0F0F0FF",
            surfaceHex = "#8080801A",
            darkHex = "#101010FF",
            shadedHex = shaded,
        ),
    )

private val ANGER = Category("anger", "#C17575FF", "#632E2EFF")
private val JOY = Category("joy", "#CF8C39FF", "#714006FF")
private val SHAME = Category("shame", "#B9B9B9FF", "#5E5E5EFF")

private val CATEGORIES =
    listOf(
        ANGER,
        Category("fear", "#AE91CCFF", "#56426BFF"),
        JOY,
        Category("peace", "#80BF96FF", "#32573FFF"),
        Category("pride", "#EA91CEFF", "#763261FF"),
        Category("sadness", "#8C98BDFF", "#3E4761FF"),
        SHAME,
    )

/** iOS `BlockInkTests`. */
class BlockInkTest {
    @Test
    fun everyEmotionReads() {
        for (category in CATEGORIES) {
            for (night in listOf(false, true)) {
                val ink = BlockInk.emotion(category.palette, night)
                val contrast = BlockInk.contrast(ink, PulpPalette.of(night))
                assertTrue("${category.slug}, night=$night: $contrast", contrast >= 4.5f)
            }
        }
    }

    @Test
    fun joyKeepsItsShade() {
        assertEquals(BlockRGB(0x714006), BlockInk.emotion(JOY.palette, night = false))
    }

    /** Shaded #5E5E5E is 4.0:1 on the hollow. */
    @Test
    fun shameIsDarkened() {
        assertNotEquals(BlockRGB(0x5E5E5E), BlockInk.emotion(SHAME.palette, night = false))
    }

    @Test
    fun angerIsLightenedAtNight() {
        assertNotEquals(BlockRGB(0xC17575), BlockInk.emotion(ANGER.palette, night = true))
    }

    @Test
    fun nilPaletteInksPlain() {
        assertEquals(BlockRGB(PulpPalette.LIGHT.ink), BlockInk.emotion(null, night = false))
        assertEquals(BlockRGB(PulpPalette.DARK.ink), BlockInk.emotion(null, night = true))
    }

    /** `EmotionPalette.fromHex` accepts a sign ("+1234F"), which is not a colour: the ink still falls back to plain. */
    @Test
    fun malformedHexInksPlain() {
        val broken = blockPalette("#+1234F", "#+1234F")
        assertNull(BlockRGB.parse("#XYZ"))
        assertNull(BlockRGB.parse("#+1234F"))
        assertEquals(BlockRGB(PulpPalette.DARK.ink), BlockInk.emotion(broken, night = true))
        assertEquals(BlockRGB(PulpPalette.LIGHT.ink), BlockInk.emotion(broken, night = false))
    }

    @Test
    fun plainAndMutedInkRead() {
        for (night in listOf(false, true)) {
            val pulp = PulpPalette.of(night)
            assertTrue(BlockInk.contrast(BlockRGB(pulp.ink), pulp) >= 4.5f)
            // The empty block's questions are values too.
            assertTrue(BlockInk.contrast(BlockRGB(pulp.muted), pulp) >= 4.5f)
        }
    }

    @Test
    fun eightDigitHex() {
        assertEquals(BlockRGB(0x714006), BlockRGB.parse("#714006FF"))
    }

    @Test
    fun parsingToleratesSpaceAndAMissingHash() {
        assertEquals(BlockRGB(0x714006), BlockRGB.parse(" 714006 "))
    }

    @Test
    fun parsingRefusesOtherLengthsAndASecondHash() {
        assertNull(BlockRGB.parse("#71400"))
        assertNull(BlockRGB.parse("#7140060"))
        assertNull(BlockRGB.parse("##714006"))
        assertNull(BlockRGB.parse(""))
    }

    @Test
    fun mixingMovesTowardTheOtherColour() {
        val black = BlockRGB(0x000000)
        val white = BlockRGB(0xFFFFFF)
        assertEquals(white, white.mixed(toward = black, k = 0f))
        assertEquals(black, white.mixed(toward = black, k = 1f))
        assertTrue(white.mixed(toward = black, k = 0.5f).luminance < white.luminance)
    }

    @Test
    fun groundsAreFaceAndHollow() {
        assertEquals(
            listOf(BlockRGB(PulpPalette.LIGHT.face), BlockRGB(PulpPalette.LIGHT.hollow)),
            BlockInk.grounds(PulpPalette.LIGHT),
        )
    }

    @Test
    fun colourRoundTripsItsBytes() {
        assertEquals(ObjectMaterials.hex(0x714006), BlockRGB(0x714006).color)
    }
}
