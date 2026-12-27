package app.pbbls.android.core.data.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.round

/** The whole-stone cases of `packages/stones/src/bake-window.test.ts`, then what the engine answers for real sizes. */
class BakeWindowTest {
    @Test
    fun `trimming the square to the stone keeps its texel grid`() {
        val window = bakeWindow(px = 250, dpr = 2.0, supersample = 1.5, halfWidth = 1.0, halfHeight = 0.8)
        val texel = 2.3 / 862
        assertEquals(texel, window.texel, 1e-12)
        assertWhole((window.x + 1.15) / texel)
        assertWhole((window.y + 1.15) / texel)
        assertTrue(window.y <= -0.8 - 0.2)
        assertTrue(window.height < window.width)
    }

    @Test
    fun `the windows are the engine's own`() {
        // Printed by `bakeWindow` of the engine, for a list, a page, a density with a fraction and both ends of the range.
        val halfOfSmall = 2.0 * 34 / 44
        assertWindow(-1.15, -1.0467948717948716, 156, 142, 0.014743589743589743, bakeWindow(44, halfOfSmall, 2.0, 1.0, 0.8))
        assertWindow(-1.15, -1.15, 338, 338, 0.006804733727810651, bakeWindow(96, 2.625 * 56 / 96, 2.0, 1.0, 1.0))
        assertWindow(-0.9583333333333333, -1.15, 80, 96, 0.02395833333333333, bakeWindow(44, 0.5, 2.0, 0.7, 1.0))
        assertWindow(-1.0709375, -1.15, 1192, 1280, 0.001796875, bakeWindow(240, 4.0, 1.5, 0.83, 1.0))
    }

    @Test
    fun `more than two samples a pixel ask for no finer bake`() {
        assertWindow(-1.15, -1.0475247524752473, 202, 184, 0.011386138613861386, bakeWindow(44, 2.0, 3.0, 1.0, 0.8))
    }

    @Test
    fun `a picture is one and a half times the stone`() {
        assertEquals(102, StonePictureSize(px = 44, displayed = 34, density = 2f).side)
        // 220.5 goes up, as in JavaScript.
        assertEquals(221, StonePictureSize(px = 96, displayed = 56, density = 2.625f).side)
    }

    @Test
    fun `a density over three is three`() {
        val size = StonePictureSize(px = 240, displayed = 240, density = 4f)
        assertEquals(3f, size.density, 0f)
        assertEquals(1080, size.side)
    }

    private fun assertWhole(value: Double) = assertEquals(round(value), value, 1e-8)

    private fun assertWindow(
        x: Double,
        y: Double,
        width: Int,
        height: Int,
        texel: Double,
        found: BakeWindow,
    ) {
        assertEquals(x, found.x, 1e-12)
        assertEquals(y, found.y, 1e-12)
        assertEquals(width, found.width)
        assertEquals(height, found.height)
        assertEquals(texel, found.texel, 1e-12)
    }
}
