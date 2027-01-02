package app.pbbls.android.core.data.cloth

import android.app.Application
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClothPictureStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File

    @Before
    fun setUp() {
        root = folder.newFolder("cloth-pictures")
    }

    private fun TestScope.store(
        maxBytes: Long = Long.MAX_VALUE,
        keptBytes: Long = Long.MAX_VALUE,
    ) = StandardTestDispatcher(testScheduler).let { ClothPictureStore(root, it, CoroutineScope(it), maxBytes, keptBytes) }

    /** Every premultiplied value under every alpha, written as bytes, as the painter's come back from GL. */
    private fun picture(): Bitmap {
        val bytes = ByteBuffer.allocate(256 * 256 * 4)
        for (alpha in 0 until 256) {
            for (value in 0 until 256) {
                val colour = minOf(value, alpha).toByte()
                bytes
                    .put(colour)
                    .put(colour)
                    .put(minOf(255 - value, alpha).toByte())
                    .put(alpha.toByte())
            }
        }
        bytes.rewind()
        return createBitmap(256, 256).apply { copyPixelsFromBuffer(bytes) }
    }

    private fun bytes(bitmap: Bitmap) = ByteBuffer.allocate(bitmap.byteCount).also { bitmap.copyPixelsToBuffer(it) }.array()

    private fun files() = root.walk().filter { it.isFile }.toList()

    @Test
    fun `a picture comes back as it was drawn, to the byte`() =
        runTest {
            val store = store()
            val drawn = picture()
            store.write("a", drawn)

            val kept = store.read("a")!!

            assertTrue(kept.isPremultiplied)
            assertTrue(drawn.isPremultiplied)
            assertArrayEquals(bytes(picture()), bytes(drawn))
            assertArrayEquals(bytes(drawn), bytes(kept))
        }

    @Test
    fun `it is kept as a lossless WebP under the cloth's version`() =
        runTest {
            store().write("a", picture())

            val file = File(root, "$CLOTH_PICTURE_VERSION/a.webp")
            assertTrue(file.isFile)
            // The chunk of a lossless WebP, after `RIFF....WEBP`. With alpha, libwebp may announce it in `VP8X` first.
            val head = String(file.readBytes(), Charsets.ISO_8859_1)
            assertTrue(head.startsWith("RIFF") && head.contains("VP8L"))
        }

    @Test
    fun `another version's folder is removed`() =
        runTest {
            val old = File(root, "old.1/a.webp").apply { parentFile!!.mkdirs() }
            old.writeText("x")

            assertNull(store().read("a"))
            assertFalse(old.parentFile!!.exists())
        }

    @Test
    fun `over the limit, the longest unseen go until the kept size is reached`() =
        runTest {
            val store = store()
            for (key in listOf("a", "b", "c")) store.write(key, picture())
            val one = files().first().length()
            files().forEach { file -> file.setLastModified(1_000L * (file.nameWithoutExtension[0] - 'a' + 1)) }

            store(maxBytes = one * 3, keptBytes = one * 3).write("d", picture())

            assertEquals(listOf("b.webp", "c.webp", "d.webp"), files().map { it.name }.sorted())
        }

    @Test
    fun `clearing leaves nothing`() =
        runTest {
            val store = store()
            store.write("a", picture())

            store.clearAll()
            advanceUntilIdle()

            assertNull(store.read("a"))
            assertTrue(files().isEmpty())
        }

    @Test
    fun `a write begun before a clearing leaves no file`() =
        runTest {
            val store = store()
            launch(start = CoroutineStart.UNDISPATCHED) { store.write("a", picture()) }

            store.clearAll()
            advanceUntilIdle()

            assertTrue(files().isEmpty())
        }

    @Test
    fun `the app's store is beside the stones', under the cache`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val store = ClothPictureStore(context, dispatcher, CoroutineScope(dispatcher))

            store.write("a", picture())

            assertNotNull(store.read("a"))
            assertTrue(File(context.cacheDir, "cloth-pictures/$CLOTH_PICTURE_VERSION/a.webp").isFile)
        }
}
