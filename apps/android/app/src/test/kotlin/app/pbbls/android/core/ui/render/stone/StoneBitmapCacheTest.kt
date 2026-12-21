package app.pbbls.android.core.ui.render.stone

import android.app.Application
import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The cache can name the same stone painted at another size ([StoneBitmapCache.largest]): what a stone shows
 * while its own size is still being painted. Same spec means everything in the key but `w × h`: the density
 * included, the day's stone never the night's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoneBitmapCacheTest {
    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    private val pride =
        requireNotNull(
            EmotionPalette.fromHex(
                primaryHex = "#7B5E99FF",
                secondaryHex = "#AE91CCFF",
                lightHex = "#F2EFF5FF",
                surfaceHex = "#7B5E991A",
                darkHex = "#2A2138FF",
                shadedHex = "#4A3A5CFF",
            ),
        ).toStonePalette()

    private val glyph =
        PebbleGlyph(
            id = "glyph-wave",
            strokes = listOf(GlyphStroke(d = "M 40 100 L 160 100", width = 6.0)),
            viewBox = "0 0 200 200",
        )

    private fun spec(
        polarity: ValencePolarity = ValencePolarity.HIGHLIGHT,
        palette: StonePalette? = pride,
        glyph: PebbleGlyph? = this.glyph,
        seed: Long = 0x5EEDL,
        shadowAlpha: Float = 0.3f,
        night: Boolean = false,
    ) = StoneSpec(
        size = ValenceSizeGroup.MEDIUM,
        polarity = polarity,
        palette = palette,
        glyph = glyph,
        seed = seed,
        shadow = Color.Black,
        shadowAlpha = shadowAlpha,
        night = night,
    )

    private fun paint(
        spec: StoneSpec,
        w: Int,
        density: Float = DENSITY,
    ) = StoneBitmapCache.get(spec, w, w * 5 / 4, density, resources)

    @Before
    fun clearCache() = StoneBitmapCache.clear()

    @Test
    fun `a stone painted at one size is found for another size of the same spec`() {
        val small = paint(spec(), 40)

        assertSame(small, StoneBitmapCache.largest(spec(), DENSITY))
    }

    @Test
    fun `nothing painted, nothing found`() {
        assertNull(StoneBitmapCache.largest(spec(), DENSITY))
    }

    @Test
    fun `the largest painted size is the one found`() {
        paint(spec(), 40)
        val biggest = paint(spec(), 80)
        paint(spec(), 60)

        assertSame(biggest, StoneBitmapCache.largest(spec(), DENSITY))
    }

    @Test
    fun `the day's stone is never found for the night, nor the reverse`() {
        val day = paint(spec(night = false), 40)

        assertNull(StoneBitmapCache.largest(spec(night = true), DENSITY))
        val night = paint(spec(night = true), 40)
        assertSame(day, StoneBitmapCache.largest(spec(night = false), DENSITY))
        assertSame(night, StoneBitmapCache.largest(spec(night = true), DENSITY))
    }

    @Test
    fun `a stone with a near-equal spec is never found`() {
        paint(spec(), 40)

        assertNull("another seed", StoneBitmapCache.largest(spec(seed = 0x5EEEL), DENSITY))
        assertNull("another polarity", StoneBitmapCache.largest(spec(polarity = ValencePolarity.LOWLIGHT), DENSITY))
        assertNull("another shadow alpha", StoneBitmapCache.largest(spec(shadowAlpha = 0.30001f), DENSITY))
        assertNull("no palette", StoneBitmapCache.largest(spec(palette = null), DENSITY))
        assertNull("no glyph", StoneBitmapCache.largest(spec(glyph = null), DENSITY))
        val otherStroke = glyph.copy(strokes = listOf(GlyphStroke(d = "M 40 100 L 160 101", width = 6.0)))
        assertNull("another stroke", StoneBitmapCache.largest(spec(glyph = otherStroke), DENSITY))
        assertNull("another palette", StoneBitmapCache.largest(spec(palette = pride.copy(primary = Color(0xFF7B5E9A))), DENSITY))
    }

    @Test
    fun `another density is another stone`() {
        paint(spec(), 40)

        assertNull(StoneBitmapCache.largest(spec(), 2f))
    }

    @Test
    fun `after an eviction the index gives nothing stale`() {
        val big = paint(spec(), 80)
        val small = paint(spec(), 40)

        // Squeeze the budget until only the most recent stone fits, then put it back.
        val lru = lru()
        val budget = lru.maxSize()
        lru.resize(bytes(small) + 1)
        try {
            assertNull("the big one is gone from the cache", StoneBitmapCache.peek(StoneBitmapCache.key(spec(), 80, 100, DENSITY)))
            assertSame("the index follows the cache", small, StoneBitmapCache.largest(spec(), DENSITY))
            assertIndexIsCache("after an eviction")
            assertEquals(1, StoneBitmapCache.indexedKeys().size)
            lru.resize(1)
            assertNull("everything evicted, nothing found", StoneBitmapCache.largest(spec(), DENSITY))
            assertIndexIsCache("after everything is evicted")
            assertTrue(StoneBitmapCache.indexedKeys().isEmpty())
        } finally {
            lru.resize(budget)
        }
        assertEquals(0, lru.size())
        assertTrue(bytes(big) > bytes(small))
    }

    @Test
    fun `clearing the cache clears the index`() {
        paint(spec(), 40)
        StoneBitmapCache.clear()

        assertNull(StoneBitmapCache.largest(spec(), DENSITY))
        assertTrue(StoneBitmapCache.indexedKeys().isEmpty())
        assertTrue(StoneBitmapCache.cachedKeys().isEmpty())
    }

    @Test
    fun `a replacement of the same key stays indexed`() {
        paint(spec(), 40)
        val key = StoneBitmapCache.key(spec(), 40, 50, DENSITY)
        assertTrue(key in StoneBitmapCache.indexedKeys())

        // The same key painted twice at once: the second put replaces the first and is not an eviction.
        lru().put(key, StonePainter.render(spec(), 40, 50, resources))

        assertTrue("the replaced key is still indexed", key in StoneBitmapCache.indexedKeys())
        assertIndexIsCache("after a replacement")
        assertNotNull(StoneBitmapCache.largest(spec(), DENSITY))
    }

    @Test
    fun `painting in a tiny budget from several threads leaves the index equal to the cache once quiet`() {
        val one = bytes(paint(spec(), 40))
        StoneBitmapCache.clear()
        val lru = lru()
        val budget = lru.maxSize()
        lru.resize(one * 3)
        try {
            val pool = Executors.newFixedThreadPool(6)
            val done = CountDownLatch(6)
            repeat(6) { thread ->
                pool.execute {
                    try {
                        repeat(8) { round ->
                            paint(spec(seed = (thread % 2).toLong()), 32 + 4 * ((thread + round) % 5))
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }
            assertTrue(done.await(120, TimeUnit.SECONDS))
            pool.shutdown()

            assertTrue("something is cached", StoneBitmapCache.cachedKeys().isNotEmpty())
            assertIndexIsCache("once quiet")
        } finally {
            lru.resize(budget)
        }
    }

    /** `largest` ends in a cache read, which would hide a stale index: compare the two key sets themselves. */
    private fun assertIndexIsCache(message: String) = assertEquals(message, StoneBitmapCache.cachedKeys(), StoneBitmapCache.indexedKeys())

    @Test
    fun `paints from several threads leave an index that finds what the cache holds`() {
        val widths = listOf(32, 36, 40, 44, 48, 52)
        val pool = Executors.newFixedThreadPool(widths.size)
        val done = CountDownLatch(widths.size)
        widths.forEach { w ->
            pool.execute {
                try {
                    paint(spec(), w)
                } finally {
                    done.countDown()
                }
            }
        }
        assertTrue(done.await(60, TimeUnit.SECONDS))
        pool.shutdown()

        val found = StoneBitmapCache.largest(spec(), DENSITY)
        assertNotNull(found)
        assertSame(StoneBitmapCache.peek(StoneBitmapCache.key(spec(), 52, 52 * 5 / 4, DENSITY)), found)
    }

    private fun bytes(painted: PaintedStone) = painted.image.width * painted.image.height * 4

    @Suppress("UNCHECKED_CAST")
    private fun lru(): LruCache<String, PaintedStone> =
        StoneBitmapCache::class.java
            .getDeclaredField("lru")
            .apply { isAccessible = true }
            .get(null) as LruCache<String, PaintedStone>

    private companion object {
        const val DENSITY = 3f
    }
}
