package app.pbbls.android.core.ui.render.stone

import android.content.res.Resources
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb

/**
 * The painted stones, one bitmap per key: a still week does no drawing after
 * its first frame (spec §Performance). Sized in bytes, shadow margin
 * included. At a Pixel 8's density (2.625) the stone of a tag on the Path is
 * 210 to 236 px wide, 320 to 460 KB with its margin; on the opened page
 * (the held card's width, 379 dp) it is 362 to 436 px, 1.1 to 1.6 MB; the
 * picker's tag is the Path's, the same picture. The pebble block under a page
 * rests one more, about 0.8 MB at its largest, so a tag's page holds two. A
 * week and its neighbours is some forty stones (about thirteen a week), ~18 MB
 * at the Path's heaviest: the budget holds a week and a tag's page a little
 * over twice, and thirty-nine of the forty beside it (with all forty it is ~0.4 MB
 * short, and the one longest unused is painted again). The 8 MB the cache was
 * first given, for the rail's 34 to 54 dp stones, held nineteen.
 * `TagStoneWeightTest` computes the figures.
 *
 * Those are the figures at 2.625. A stone's weight grows with the density
 * squared: at 3.0 (a 480 dpi phone) a Path tag's stone is ~1.3 times heavier
 * (420-600 KB, a page's 1.5-2.0 MB, its block's ~1.1 MB), so the same 20 MB keeps about thirty
 * Path stones, not forty: the far neighbours are evicted sooner, and the
 * stand-in ([largest]) covers the repaint of a stone scrolled back into view.
 *
 * Besides the exact size, the cache can name the same stone painted at
 * another size ([largest]): what a stone draws while its own size is still
 * being painted, so a stone that grows (a tag opening from the Path to its
 * page) never falls back to a flat shape.
 */
internal object StoneBitmapCache {
    const val BUDGET_BYTES = 20 * 1024 * 1024
    private const val BYTES_PER_PIXEL = 4

    /**
     * The painted keys of each spec ([specKey]) with their weight, so [largest] needs no scan of the cache. Guarded
     * by itself; every change to the cache is made under it, and [LruCache.entryRemoved] keeps it to what the cache
     * holds, evictions included.
     */
    private val bySpec = HashMap<String, HashMap<String, Int>>()

    private val lru =
        object : LruCache<String, PaintedStone>(BUDGET_BYTES) {
            override fun sizeOf(
                key: String,
                value: PaintedStone,
            ): Int = value.image.width * value.image.height * BYTES_PER_PIXEL

            override fun entryRemoved(
                evicted: Boolean,
                key: String,
                oldValue: PaintedStone,
                newValue: PaintedStone?,
            ) {
                // A replacement is the same key painted twice at once: it stays indexed.
                if (newValue != null) return
                synchronized(bySpec) {
                    val spec = specOf(key)
                    bySpec[spec]?.let { keys ->
                        keys.remove(key)
                        if (keys.isEmpty()) bySpec.remove(spec)
                    }
                }
            }
        }

    /**
     * Everything that makes a stone this stone, but its pixel size. [density] is part of it: the painter reads it
     * for the glyph's constant-px line, so the same `w × h` draws differently on a 2× and a 3× screen. The shadow's
     * margin is no input of its own: it follows from the spec's size and polarity and from the width.
     */
    fun specKey(
        spec: StoneSpec,
        density: Float,
    ): String {
        val palette = spec.palette?.let { p -> listOf(p.primary, p.secondary, p.light, p.shaded, p.dark).map { it.toArgb() } }
        val glyph = spec.glyph?.let { "${it.id}:${it.strokes.hashCode()}" }
        return listOf(
            spec.size,
            spec.polarity,
            palette,
            glyph,
            spec.seed,
            spec.shadow.toArgb(),
            spec.shadowAlpha,
            spec.night,
            density,
        ).joinToString("|")
    }

    fun key(
        spec: StoneSpec,
        w: Int,
        h: Int,
        density: Float,
    ): String = keyOf(specKey(spec, density), w, h)

    private fun keyOf(
        specKey: String,
        w: Int,
        h: Int,
    ): String = "$specKey$SIZE_SEPARATOR${w}x$h"

    private fun specOf(key: String): String = key.substring(0, key.lastIndexOf(SIZE_SEPARATOR))

    /** The stone for [key] if it is already painted; nothing is drawn. */
    fun peek(key: String): PaintedStone? = lru.get(key)

    /**
     * The same stone ([spec] at [density], whatever its size) at the largest size painted, or null if no size of it
     * is: its [PaintedStone.margin] and bitmap say what box it was painted for, so it can be drawn scaled onto
     * another. Nothing is drawn.
     */
    fun largest(
        spec: StoneSpec,
        density: Float,
    ): PaintedStone? {
        // Under the index's lock, so an eviction cannot slip between naming a key and reading it; if one is gone
        // anyway the next largest answers.
        return synchronized(bySpec) {
            bySpec[specKey(spec, density)]
                ?.entries
                ?.sortedByDescending { it.value }
                ?.firstNotNullOfOrNull { lru.get(it.key) }
        }
    }

    fun get(
        spec: StoneSpec,
        w: Int,
        h: Int,
        density: Float,
        resources: Resources,
    ): PaintedStone {
        val specKey = specKey(spec, density)
        val key = keyOf(specKey, w, h)
        lru.get(key)?.let { return it }
        val painted = StonePainter.render(spec, w, h, resources)
        synchronized(bySpec) {
            // Indexed first: a put that evicts its own entry (or this one) takes it out again.
            bySpec.getOrPut(specKey) { HashMap() }[key] = painted.image.width * painted.image.height
            lru.put(key, painted)
        }
        return painted
    }

    /** The keys the index holds, and the keys the cache holds: they must be the same set. For tests. */
    internal fun indexedKeys(): Set<String> = synchronized(bySpec) { bySpec.values.flatMapTo(HashSet()) { it.keys } }

    internal fun cachedKeys(): Set<String> = lru.snapshot().keys

    fun clear() {
        lru.evictAll()
    }

    private const val SIZE_SEPARATOR = "\u0001"
}
