package app.pbbls.android.features.path.objects.forms

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles.Key
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles.Pass
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The materials' grain (iOS `ObjectGrainTests`): five small tiles at most, one per kind and pass, made once, 8-bit
 * alpha only, at the designed scale, wrapping with no seam.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectGrainTilesTest {
    @Before
    fun forget() = ObjectGrainTiles.forgetTiles()

    @Test
    fun `a grain is made once and memoised`() {
        for (kind in ObjectGrain.entries) {
            val first = ObjectGrainTiles.tile(kind)
            assertNotNull("$kind", first)
            assertSame("$kind", first, ObjectGrainTiles.tile(kind))
            val light = ObjectGrainTiles.tile(kind, Pass.LIGHT)
            assertEquals("$kind light", kind == ObjectGrain.KRAFT, light != null)
            if (light != null) assertSame(light, ObjectGrainTiles.tile(kind, Pass.LIGHT))
        }
    }

    @Test
    fun `every tile is square, 512 px, alpha 8, wider than 150 dp at its design scale`() {
        for (key in ObjectGrainTiles.tiles) {
            val bitmap = ObjectGrainTiles.tile(key.kind, key.pass)!!.asAndroidBitmap()
            assertEquals("$key", 512, bitmap.width)
            assertEquals("$key", 512, bitmap.height)
            assertEquals("$key", Bitmap.Config.ALPHA_8, bitmap.config)
            assertEquals("$key", 262_144, bitmap.rowBytes * bitmap.height)
        }
        assertEquals(512, ObjectGrainTiles.TILE)
        assertTrue(ObjectGrainTiles.TILE / ObjectGrainTiles.SCALE >= 150f)
    }

    @Test
    fun `the memo holds the five tiles and no more`() {
        repeat(2) {
            for (kind in ObjectGrain.entries) {
                ObjectGrainTiles.tile(kind)
                ObjectGrainTiles.tile(kind, Pass.LIGHT)
            }
        }
        assertEquals(5, ObjectGrainTiles.memoCount)
        assertEquals(5, ObjectGrainTiles.tiles.size)
    }

    @Test
    fun `prewarm makes only what is missing`() {
        assertEquals(
            listOf(Key(ObjectGrain.KRAFT, Pass.DARK), Key(ObjectGrain.KRAFT, Pass.LIGHT)),
            ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT)),
        )
        assertEquals(
            4,
            ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT, ObjectGrain.FIBRE, ObjectGrain.PAPER)).size,
        )
        assertTrue(ObjectGrainTiles.tiles(emptySet()).isEmpty())
        assertTrue(ObjectGrainTiles.missing(emptySet()).isEmpty())

        ObjectGrainTiles.prewarm(setOf(ObjectGrain.KRAFT))
        assertTrue(ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT)).isEmpty())
        assertEquals("only kraft's two passes were made", 2, ObjectGrainTiles.memoCount)

        // A second call makes nothing, and hands back the tiles the first made.
        val kraft = ObjectGrainTiles.tile(ObjectGrain.KRAFT)
        ObjectGrainTiles.prewarm(setOf(ObjectGrain.KRAFT))
        assertSame(kraft, ObjectGrainTiles.tile(ObjectGrain.KRAFT))
        assertEquals(2, ObjectGrainTiles.memoCount)
    }

    @Test
    fun `a path of no kind makes no tile`() {
        ObjectGrainTiles.prewarm(emptySet())
        assertEquals(0, ObjectGrainTiles.memoCount)
    }

    @Test
    fun `kraft's specks are opaque in the mask, and rare`() {
        val alphas = alphas(ObjectGrainTiles.tile(ObjectGrain.KRAFT)!!.asAndroidBitmap())
        val specks = alphas.count { (it.toInt() and 0xFF) >= 0.45 * 255 }
        assertTrue(specks > 0)
        assertTrue(specks.toDouble() / alphas.size < 0.02)
        // The tooth alone stays faint: most of the tile is under a third.
        val faint = alphas.count { (it.toInt() and 0xFF) < 0.34 * 255 }
        assertTrue(faint.toDouble() / alphas.size > 0.9)
    }

    @Test
    fun `every kind has its own pattern`() {
        val all = ObjectGrain.entries.map { it to alphas(ObjectGrainTiles.tile(it)!!.asAndroidBitmap()) }
        for (i in all.indices) {
            for (j in i + 1 until all.size) {
                assertFalse("${all[i].first} and ${all[j].first}", all[i].second.contentEquals(all[j].second))
            }
        }
    }

    @Test
    fun `the same seed makes the same tile`() {
        for (key in ObjectGrainTiles.tiles) {
            assertArrayEquals("$key", alphas(ObjectGrainTiles.make(key)!!), alphas(ObjectGrainTiles.make(key)!!))
        }
    }

    @Test
    fun `every tile wraps without a seam`() {
        for (key in ObjectGrainTiles.tiles.filter { it.pass == Pass.DARK }) {
            val side = ObjectGrainTiles.TILE
            val a = alphas(ObjectGrainTiles.tile(key.kind)!!.asAndroidBitmap())

            fun at(
                x: Int,
                y: Int,
            ) = (a[y * side + x].toInt() and 0xFF).toDouble()

            fun columns(
                c1: Int,
                c2: Int,
            ) = (0 until side).sumOf { Math.abs(at(c1, it) - at(c2, it)) } / side

            fun rows(
                r1: Int,
                r2: Int,
            ) = (0 until side).sumOf { Math.abs(at(it, r1) - at(it, r2)) } / side
            val inner = (1 until side - 1).sumOf { columns(it - 1, it) } / (side - 2)
            val innerRows = (1 until side - 1).sumOf { rows(it - 1, it) } / (side - 2)
            val across = columns(side - 1, 0)
            val down = rows(side - 1, 0)
            assertTrue("${key.kind} left and right edges: $across vs $inner", across <= inner * 1.25 + 0.5)
            assertTrue("${key.kind} top and bottom edges: $down vs $innerRows", down <= innerRows * 1.25 + 0.5)
        }
    }

    @Test
    fun `the layer's numbers are iOS's`() {
        assertEquals(0.10f, ObjectGrainTiles.opacity(ObjectGrain.PAPER), 0f)
        assertEquals(0.11f, ObjectGrainTiles.opacity(ObjectGrain.FIBRE), 0f)
        assertEquals(0.5f, ObjectGrainTiles.opacity(ObjectGrain.KRAFT), 0f)
        assertEquals(0.05f, ObjectGrainTiles.opacity(ObjectGrain.PLASTIC), 0f)
        assertEquals(0.35f, ObjectGrainTiles.lightOpacity(ObjectGrain.KRAFT), 0f)
        for (kind in ObjectGrain.entries - ObjectGrain.KRAFT) assertEquals(0f, ObjectGrainTiles.lightOpacity(kind), 0f)
        assertEquals(setOf(ObjectGrain.KRAFT), ObjectGrain.entries.filter(ObjectGrainTiles::multiplies).toSet())
    }

    @Test
    fun `every kind is inked with its board's ink`() {
        assertEquals(ObjectMaterials.GRAIN_INK, grainInk(ObjectGrain.PAPER))
        assertEquals(ObjectMaterials.FIBRE_INK, grainInk(ObjectGrain.FIBRE))
        assertEquals(ObjectMaterials.KRAFT_INK, grainInk(ObjectGrain.KRAFT))
        assertEquals(ObjectMaterials.PLASTIC_INK, grainInk(ObjectGrain.PLASTIC))
    }

    @Test
    fun `asking for a light tile of a kind without light hairs makes nothing`() {
        assertNull(ObjectGrainTiles.tile(ObjectGrain.PAPER, Pass.LIGHT))
        assertEquals(0, ObjectGrainTiles.memoCount)
    }

    private fun alphas(bitmap: Bitmap): ByteArray {
        val buffer = ByteBuffer.allocate(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(buffer)
        return buffer.array()
    }

    @Test
    fun `two concurrent asks for one tile get the same instance, the first stored winning`() {
        // Native bitmaps are made on this thread: the pool's threads only wrap them (Robolectric's native graphics loads its JNI classes once).
        val bitmap = checkNotNull(ObjectGrainTiles.make(Key(ObjectGrain.PAPER, Pass.DARK)))
        val bothMaking = CountDownLatch(2)
        ObjectGrainTiles.makeTile = {
            bothMaking.countDown()
            // Both askers are inside the maker before either stores: the tile was made outside the lock.
            check(bothMaking.await(5, TimeUnit.SECONDS)) { "the second asker never reached the maker: the first held the lock" }
            bitmap
        }
        try {
            val pool = Executors.newFixedThreadPool(2)
            val results = (1..2).map { pool.submit<Any?> { ObjectGrainTiles.tile(ObjectGrain.PAPER) } }.map { it.get(10, TimeUnit.SECONDS) }
            pool.shutdown()
            assertNotNull(results[0])
            assertSame("both get the stored one", results[0], results[1])
            assertSame("and it stays the one", results[0], ObjectGrainTiles.tile(ObjectGrain.PAPER))
        } finally {
            ObjectGrainTiles.makeTile = { ObjectGrainTiles.make(it) }
        }
    }

    @Test
    fun `an ask for a ready tile does not wait on another tile's making`() {
        val ready = ObjectGrainTiles.tile(ObjectGrain.PAPER)
        assertNotNull(ready)
        val slowBitmap = checkNotNull(ObjectGrainTiles.make(Key(ObjectGrain.FIBRE, Pass.DARK)))
        val making = CountDownLatch(1)
        val release = CountDownLatch(1)
        ObjectGrainTiles.makeTile = {
            making.countDown()
            check(release.await(10, TimeUnit.SECONDS)) { "never released" }
            slowBitmap
        }
        val pool = Executors.newFixedThreadPool(1)
        val asker = Executors.newSingleThreadExecutor()
        try {
            val slow = pool.submit<Any?> { ObjectGrainTiles.tile(ObjectGrain.FIBRE) }
            assertTrue("the slow tile is being made", making.await(5, TimeUnit.SECONDS))
            // The main thread asks for the ready one while the other is still being made: it must not wait for it.
            val asked = asker.submit<Any?> { ObjectGrainTiles.tile(ObjectGrain.PAPER) }
            assertSame("a ready tile is answered at once", ready, asked.get(2, TimeUnit.SECONDS))
            assertFalse("while the slow one is still making", slow.isDone)
            release.countDown()
            assertNotNull(slow.get(10, TimeUnit.SECONDS))
        } finally {
            release.countDown()
            ObjectGrainTiles.makeTile = { ObjectGrainTiles.make(it) }
            pool.shutdown()
            asker.shutdown()
        }
    }

    @Test
    fun `a tile that failed on one thread does not win over the same tile made on another`() {
        val bitmap = checkNotNull(ObjectGrainTiles.make(Key(ObjectGrain.FIBRE, Pass.DARK)))
        val firstMaking = CountDownLatch(1)
        val secondMaking = CountDownLatch(1)
        val firstStored = CountDownLatch(1)
        val calls = AtomicInteger()
        ObjectGrainTiles.makeTile = {
            if (calls.getAndIncrement() == 0) {
                firstMaking.countDown()
                check(secondMaking.await(5, TimeUnit.SECONDS)) { "the second asker never reached the maker" }
                null
            } else {
                secondMaking.countDown()
                // The first asker's failure is stored before this tile is.
                check(firstStored.await(5, TimeUnit.SECONDS)) { "the first asker never stored its failure" }
                bitmap
            }
        }
        val first = Executors.newSingleThreadExecutor()
        val second = Executors.newSingleThreadExecutor()
        try {
            val failing = first.submit<Any?> { ObjectGrainTiles.tile(ObjectGrain.FIBRE) }
            assertTrue("the first asker is making", firstMaking.await(5, TimeUnit.SECONDS))
            val making = second.submit<Any?> { ObjectGrainTiles.tile(ObjectGrain.FIBRE) }
            assertNull("the failing asker gets nothing", failing.get(10, TimeUnit.SECONDS))
            firstStored.countDown()
            assertNotNull("the one that made the tile gets it", making.get(10, TimeUnit.SECONDS))
            assertNotNull("and it is the one kept", ObjectGrainTiles.tile(ObjectGrain.FIBRE))
        } finally {
            firstStored.countDown()
            ObjectGrainTiles.makeTile = { ObjectGrainTiles.make(it) }
            first.shutdown()
            second.shutdown()
        }
    }

    @Test
    fun `two different tiles are made at the same time`() {
        val paper = checkNotNull(ObjectGrainTiles.make(Key(ObjectGrain.PAPER, Pass.DARK)))
        val fibre = checkNotNull(ObjectGrainTiles.make(Key(ObjectGrain.FIBRE, Pass.DARK)))
        val bothMaking = CountDownLatch(2)
        ObjectGrainTiles.makeTile = { key ->
            bothMaking.countDown()
            // A make that waits for the other key's make: it hangs if either holds the lock while it makes.
            check(bothMaking.await(5, TimeUnit.SECONDS)) { "the other key's make never started: a make held the lock" }
            if (key.kind == ObjectGrain.PAPER) paper else fibre
        }
        val pool = Executors.newFixedThreadPool(2)
        try {
            val asks = listOf(ObjectGrain.PAPER, ObjectGrain.FIBRE).map { kind -> pool.submit<Any?> { ObjectGrainTiles.tile(kind) } }
            val results = asks.map { it.get(10, TimeUnit.SECONDS) }
            assertNotNull(results[0])
            assertNotNull(results[1])
            assertSame(results[0], ObjectGrainTiles.tile(ObjectGrain.PAPER))
            assertSame(results[1], ObjectGrainTiles.tile(ObjectGrain.FIBRE))
        } finally {
            ObjectGrainTiles.makeTile = { ObjectGrainTiles.make(it) }
            pool.shutdown()
        }
    }
}
