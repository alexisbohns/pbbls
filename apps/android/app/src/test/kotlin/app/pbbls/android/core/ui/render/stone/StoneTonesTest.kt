package app.pbbls.android.core.ui.render.stone

import androidx.compose.ui.graphics.Color
import app.pbbls.android.core.model.BlankPalette
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.ValencePolarity.HIGHLIGHT
import app.pbbls.android.core.model.ValencePolarity.LOWLIGHT
import app.pbbls.android.core.model.ValencePolarity.NEUTRAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `stone-tones.ts` over the pride palette
 * (`apps/web/lib/seed/sandbox-palettes.ts`), plus the two colour mixes the web
 * leaves to the browser.
 */
class StoneTonesTest {
    private val pride: EmotionPalette =
        requireNotNull(
            EmotionPalette.fromHex(
                primaryHex = "#A9478AFF",
                secondaryHex = "#EA91CEFF",
                lightHex = "#F6EDF3FF",
                surfaceHex = "#A9478A1A",
                darkHex = "#220E1CFF",
                shadedHex = "#763261FF",
            ),
        )
    private val p = pride.toStonePalette()
    private val ground = Color.White

    private fun assertChannels(
        expected: Color,
        actual: Color,
        tolerance: Float,
    ) {
        assertEquals("red", expected.red, actual.red, tolerance)
        assertEquals("green", expected.green, actual.green, tolerance)
        assertEquals("blue", expected.blue, actual.blue, tolerance)
        assertEquals("alpha", 1f, actual.alpha, 0f)
    }

    @Test
    fun `toStonePalette maps the five slots`() {
        assertEquals(pride.primary, p.primary)
        assertEquals(pride.secondary, p.secondary)
        assertEquals(pride.light, p.light)
        assertEquals(pride.shaded, p.shaded)
        assertEquals(pride.dark, p.dark)
    }

    @Test
    fun `the blank palette is the shame greys`() {
        assertEquals(BlankPalette.primary, BLANK_STONE_PALETTE.primary)
        assertEquals(BlankPalette.secondary, BLANK_STONE_PALETTE.secondary)
        assertEquals(BlankPalette.light, BLANK_STONE_PALETTE.light)
        assertEquals(BlankPalette.shaded, BLANK_STONE_PALETTE.shaded)
        assertEquals(BlankPalette.dark, BLANK_STONE_PALETTE.dark)
    }

    @Test
    fun `glint strengths`() {
        assertEquals(1f, StoneTones.glintStrength(HIGHLIGHT), 0f)
        assertEquals(0.3f, StoneTones.glintStrength(NEUTRAL), 0f)
        assertEquals(0.34f, StoneTones.glintStrength(LOWLIGHT), 0f)
    }

    @Test
    fun `spot is primary on paper and secondary at night`() {
        assertEquals(p.primary, StoneTones.spot(p, night = false))
        assertEquals(p.secondary, StoneTones.spot(p, night = true))
    }

    @Test
    fun `deep is shaded on paper and secondary toward the ground at night`() {
        assertEquals(p.shaded, StoneTones.deep(p, ground, night = false))
        assertEquals(StoneTones.mixOklab(p.secondary, 0.8f, ground), StoneTones.deep(p, ground, night = true))
    }

    @Test
    fun `the card edge by valence and edition`() {
        assertEquals(p.primary, StoneTones.edge(p, HIGHLIGHT, night = false))
        assertEquals(p.secondary, StoneTones.edge(p, NEUTRAL, night = false))
        assertEquals(p.dark, StoneTones.edge(p, LOWLIGHT, night = false))
        assertEquals(p.secondary, StoneTones.edge(p, HIGHLIGHT, night = true))
        assertEquals(p.primary, StoneTones.edge(p, NEUTRAL, night = true))
        assertEquals(p.shaded, StoneTones.edge(p, LOWLIGHT, night = true))
    }

    @Test
    fun `mixSrgb is a per-channel lerp of the encoded values`() {
        val mid = StoneTones.mixSrgb(Color.White, 0.5f, Color.Black)
        assertChannels(Color(0x80 / 255f, 0x80 / 255f, 0x80 / 255f), mid, 1f / 255f)
        assertEquals(p.secondary, StoneTones.mixSrgb(p.secondary, 1f, p.light))
        assertEquals(p.light, StoneTones.mixSrgb(p.secondary, 0f, p.light))
    }

    @Test
    fun `mixOklab midpoint of white and black is OKLab L one half`() {
        // L = .5 is linear .125, which encodes to sRGB ≈ .389 (#636363): darker
        // than the sRGB midpoint, as the browser's color-mix(in oklab) draws it.
        val mid = StoneTones.mixOklab(Color.White, 0.5f, Color.Black)
        assertChannels(Color(0.389f, 0.389f, 0.389f), mid, 0.01f)
        assertTrue(mid.red < 0x80 / 255f)
    }

    @Test
    fun `mixOklab endpoints are exact`() {
        assertEquals(p.secondary, StoneTones.mixOklab(p.secondary, 1f, p.shaded))
        assertEquals(p.shaded, StoneTones.mixOklab(p.secondary, 0f, p.shaded))
    }

    @Test
    fun `mixOklab round-trips a colour through OKLab within a step`() {
        // A 50 % mix of a colour with itself exercises both conversions.
        assertChannels(p.primary, StoneTones.mixOklab(p.primary, 0.5f, p.primary), 1f / 255f)
    }
}
