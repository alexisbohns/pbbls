package app.pbbls.android.features.path.card.block

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.features.path.card.block.logic.WaxSealGeometry
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.concurrent.thread

private const val WORK = "33333333-3333-4333-8333-333333333301"
private const val FRIENDS = "33333333-3333-4333-8333-333333333302"
private const val VIEW_BOX = "0 0 200 200"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WaxSealTest {
    private val triangle = listOf(GlyphStroke("M 40,160 L 100,40 L 160,160 Z", 6.0))

    @Before
    fun forget() = WaxSealImages.forget()

    @Test
    fun seededEdge() {
        val radii = WaxSealGeometry.radii(7, 16.5f)
        assertEquals(radii, WaxSealGeometry.radii(7, 16.5f))
        assertNotEquals(radii, WaxSealGeometry.radii(8, 16.5f))
        assertTrue(radii.all { it >= 0.9f * 16.5f && it <= 16.5f })
        assertEquals(WaxSealGeometry.LOBES, radii.size)
    }

    /** iOS's SplitMix64: each domain pours the same seal on both phones. */
    @Test
    fun sameEdgeAsIos() {
        val ios =
            listOf(
                15.493219f,
                14.877701f,
                16.336255f,
                15.811835f,
                15.596529f,
                15.261562f,
                15.622122f,
                15.391327f,
                15.071526f,
                15.531683f,
                15.020874f,
            )
        WaxSealGeometry.radii(7, 16.5f).forEachIndexed { i, radius -> assertEquals(ios[i], radius, 1e-4f) }
    }

    @Test
    fun seedIsTheStableHash() = assertEquals(3295716450L, UuidHash.fnv1a(WORK))

    @Test
    fun outlineStaysInItsRect() {
        val outline = WaxSealGeometry.outline(7, Rect(0f, 0f, 33f, 33f))
        assertTrue(!outline.isEmpty)
        val bounds = outline.getBounds()
        assertTrue("$bounds", bounds.left >= -0.01f && bounds.top >= -0.01f)
        assertTrue("$bounds", bounds.right <= 33.01f && bounds.bottom <= 33.01f)
        assertTrue("$bounds", bounds.width > 26f && bounds.height > 26f)
    }

    @Test
    fun rendersOncePerDomainAndSize() {
        val before = WaxSealImages.renders
        val first = WaxSealImages.image(WORK, null, null, 99)
        assertSame(first, WaxSealImages.image(WORK, null, null, 99))
        assertEquals(before + 1, WaxSealImages.renders)
        WaxSealImages.image(FRIENDS, null, null, 99)
        assertEquals(before + 2, WaxSealImages.renders)
        assertEquals(99, first?.width)
        assertEquals(99, first?.height)
    }

    /** A seal drawn before the reference domains load has no glyph, and must not stand in for the one drawn after. */
    @Test
    fun glyphArrivingLaterRendersAfresh() {
        val before = WaxSealImages.renders
        val bare = WaxSealImages.image(WORK, null, null, 99)
        val pressed = WaxSealImages.image(WORK, triangle, VIEW_BOX, 99)
        assertEquals(before + 2, WaxSealImages.renders)
        WaxSealImages.image(WORK, triangle, VIEW_BOX, 99)
        assertEquals(before + 2, WaxSealImages.renders)
        assertNotEquals(pixels(bare), pixels(pressed))
    }

    @Test
    fun aStrokeThatWillNotParseLeavesTheRestOfTheSeal() {
        val bad = GlyphStroke("M 40,160 L nonsense", 6.0)

        val withBoth = WaxSealImages.image(WORK, triangle + bad, VIEW_BOX, 99)
        val withGood = WaxSealImages.image(WORK, triangle, VIEW_BOX, 99)

        assertEquals(pixels(withGood), pixels(withBoth))
    }

    @Test
    fun aRenderThatFailsIsRememberedAsNoSeal() {
        val before = WaxSealImages.renders
        assertNull(WaxSealImages.image(WORK, null, null, 0))
        assertNull(WaxSealImages.image(WORK, null, null, 0))
        assertEquals(before + 1, WaxSealImages.renders)
    }

    @Test
    fun keepsAtMostFortyEight() {
        for (side in 10..58) WaxSealImages.image(WORK, null, null, side) // 49 seals
        val before = WaxSealImages.renders
        WaxSealImages.image(WORK, null, null, 58)
        assertEquals(before, WaxSealImages.renders)
        WaxSealImages.image(WORK, null, null, 10)
        assertEquals(before + 1, WaxSealImages.renders)
    }

    @Test
    fun asksFromAnyThreadRenderEachSealOnce() {
        val before = WaxSealImages.renders
        val threads = List(8) { thread { for (side in 20..39) WaxSealImages.image(WORK, triangle, VIEW_BOX, side) } }
        threads.forEach { it.join() }
        assertEquals(before + 20, WaxSealImages.renders)
    }

    private fun pixels(image: ImageBitmap?): List<Int> {
        val map = requireNotNull(image).toPixelMap()
        return (0 until map.height).flatMap { y -> (0 until map.width).map { x -> map[x, y].hashCode() } }
    }
}
