package app.pbbls.android.core.ui.render.wobble

import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.PebbleSvgModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Mirrors iOS `WobbleRendererTests.swift`. The backdrop-assets case reads the
 * nine `res/raw` files straight from disk (the Gradle test task's working
 * directory is the module root, same trick as `LocalizationParityTest` — JVM
 * tests can't reach Android resources), which doubles as an asset regression
 * test.
 */
class WobbleRendererTest {
    @Test
    fun `space rule scales amplitude, frequency and step`() {
        val params = WobbleParams.scaled(260.0, 310.0)
        val normalization = 200.0 / 310.0
        assertEquals(18 / normalization, params.amplitude, 1e-12)
        assertEquals(0.024 * normalization, params.frequency, 1e-12)
        assertEquals(2 / normalization, params.flattenStep, 1e-12)
        assertEquals(5, params.octaves)
    }

    @Test
    fun `degenerate space falls back to canonical params`() {
        val params = WobbleParams.scaled(0.0, 0.0)
        assertEquals(WobbleParams.CANONICAL.amplitude, params.amplitude, 0.0)
        assertEquals(WobbleParams.CANONICAL.frequency, params.frequency, 0.0)
    }

    @Test
    fun `all nine backdrop assets parse and wobble`() {
        for (size in ValenceSizeGroup.entries) {
            for (polarity in ValencePolarity.entries) {
                val name = "${size.key}-${polarity.key}"
                val art =
                    requireNotNull(WobbleRenderer.backdropArt(name, backdropAsset(size, polarity))) {
                        "backdrop art failed for $name"
                    }
                assertTrue(art.contours.isNotEmpty())
                assertTrue(art.viewBox.width > 0)
                assertTrue(art.viewBox.height > 0)
            }
        }
        // The only evenodd asset is large-lowlight (it carves a hole).
        val lowlight = WobbleRenderer.backdropArt(backdropAsset(ValenceSizeGroup.LARGE, ValencePolarity.LOWLIGHT))
        assertEquals(true, lowlight?.usesEvenOddFill)
        val neutral = WobbleRenderer.backdropArt(backdropAsset(ValenceSizeGroup.MEDIUM, ValencePolarity.NEUTRAL))
        assertEquals(false, neutral?.usesEvenOddFill)
    }

    @Test
    fun `asset parsing survives on synthetic markup and rejects garbage`() {
        val asset =
            """
            <svg width="200" height="100" viewBox="0 0 200 100" fill="none" xmlns="http://www.w3.org/2000/svg">
            <path d="M10 50 C 10 10, 190 10, 190 50 C 190 90, 10 90, 10 50 Z" fill="#FF00FF"/>
            </svg>
            """.trimIndent()
        val art = WobbleRenderer.backdropArt(asset)
        assertNotNull(art)
        assertEquals(PebbleSvgModel.ViewBox(0f, 0f, 200f, 100f), art?.viewBox)
        assertEquals(false, art?.usesEvenOddFill)
        assertNull(WobbleRenderer.backdropArt("<svg></svg>"))
    }

    @Test
    fun `glyph ink parses carve strokes and caches by content`() {
        val d = "M30,30 Q60,80 100,100 L170,170"
        val first = WobbleRenderer.glyphInk(d, width = 6.0)
        val second = WobbleRenderer.glyphInk(d, width = 6.0)
        assertNotNull(first)
        assertSame(first, second)
        // A different width is different ink.
        val wider = WobbleRenderer.glyphInk(d, width = 10.0)
        assertNotSame(wider, first)
        // Unparseable input falls back to null (caller strokes plainly).
        assertNull(WobbleRenderer.glyphInk("not a path", width = 6.0))
    }

    private fun backdropAsset(
        size: ValenceSizeGroup,
        polarity: ValencePolarity,
    ): String {
        val file = File("src/main/res/raw/outline_${size.key}_${polarity.key}.svg")
        check(file.exists()) { "Missing outline asset: ${file.absolutePath}" }
        return file.readText()
    }
}
