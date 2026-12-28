package app.pbbls.android.core.data.stones

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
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
import org.robolectric.shadows.ShadowLog
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StonePictureStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File

    @Before
    fun setUp() {
        root = folder.newFolder("stone-pictures")
    }

    private fun TestScope.store(
        maxBytes: Long = Long.MAX_VALUE,
        keptBytes: Long = Long.MAX_VALUE,
    ) = StandardTestDispatcher(testScheduler).let { StonePictureStore(root, it, CoroutineScope(it), maxBytes, keptBytes) }

    private fun picture(side: Int = 64): Bitmap =
        createBitmap(side, side).apply {
            eraseColor(Color.TRANSPARENT)
            for (x in 0 until side / 2) for (y in 0 until side) setPixel(x, y, Color.argb(128, 200, 40, 40))
        }

    private fun kept(key: String) = File(root, "$PICTURE_VERSION/$key.webp")

    private fun files() = root.walk().filter { it.isFile }.toList()

    @Test
    fun `a picture reads back as the renderer's own`() =
        runTest {
            val store = store()
            store.write("a", picture())

            val read = store.read("a")!!
            assertEquals(64, read.width)
            assertEquals(64, read.height)
            assertEquals(Bitmap.Config.ARGB_8888, read.config)
            assertTrue(read.isPremultiplied)
            assertEquals(128, Color.alpha(read.getPixel(10, 32)))
            assertEquals(200f, Color.red(read.getPixel(10, 32)).toFloat(), 8f)
            assertEquals(0, Color.alpha(read.getPixel(54, 32)))
        }

    @Test
    fun `it is kept as a lossy WebP under its version`() =
        runTest {
            store().write("a", picture())

            val bytes = kept("a").readBytes().decodeToString()
            assertEquals("RIFF", bytes.substring(0, 4))
            assertEquals("WEBP", bytes.substring(8, 12))
            assertTrue("lossy", "VP8 " in bytes)
            assertFalse("not lossless", "VP8L" in bytes.substring(12, 16))
        }

    @Test
    fun `a picture never kept is a miss`() =
        runTest {
            assertNull(store().read("a"))
        }

    @Test
    fun `a file that cannot be read is a miss and is removed`() =
        runTest {
            val store = store()
            kept("a").apply { parentFile!!.mkdirs() }.writeText("not a picture")

            assertNull(store.read("a"))
            assertFalse(kept("a").exists())
        }

    @Test
    fun `a write that fails leaves no half file`() =
        runTest {
            val store = store()
            // A folder with something in it, where the picture should go: the last step cannot be done.
            File(kept("a"), "in-the-way").apply { parentFile!!.mkdirs() }.writeText("x")

            store.write("a", picture())

            assertEquals(listOf("in-the-way"), files().map { it.name })
        }

    @Test
    fun `a picture that cannot be encoded is not kept and nothing is thrown`() =
        runTest {
            val store = store()
            store.write("a", picture().apply { recycle() })

            assertEquals(emptyList<File>(), files())
        }

    @Test
    fun `a folder that cannot be made keeps nothing and throws nothing`() =
        runTest {
            val blocked = folder.newFile("a-file")
            root = blocked
            val store = store()

            store.write("a", picture())

            assertNull(store.read("a"))
            store.clearAll()
        }

    @Test
    fun `over the limit, the longest unseen go until the kept size is reached`() =
        runTest {
            store().write("a", picture())
            val one = kept("a").length()
            root.deleteRecursively()
            val store = store(maxBytes = one * 4, keptBytes = one * 2)
            listOf("a", "b", "c", "d").forEachIndexed { age, key ->
                store.write(key, picture())
                kept(key).setLastModified(1_000_000L * (age + 1))
            }
            assertEquals("at the limit, nothing goes", 4, files().size)
            // Read, so no longer the longest unseen.
            assertNotNull(store.read("a"))

            store.write("e", picture())

            assertEquals(setOf("a.webp", "e.webp"), files().map { it.name }.toSet())
        }

    @Test
    fun `a store counts what an earlier launch left`() =
        runTest {
            store().write("a", picture())
            val one = kept("a").length()
            kept("a").setLastModified(1_000_000L)

            store(maxBytes = one, keptBytes = one).write("b", picture())

            assertEquals(listOf("b.webp"), files().map { it.name })
        }

    @Test
    fun `another version's folder is removed`() =
        runTest {
            val old = File(root, "old.0/a.webp").apply { parentFile!!.mkdirs() }
            old.writeText("x")

            store().read("a")

            assertFalse(old.parentFile!!.exists())
        }

    @Test
    fun `clearing leaves nothing, and the store works again after`() =
        runTest {
            val store = store()
            store.write("a", picture())

            store.clearAll()
            assertEquals(emptyList<File>(), files())
            assertNull(store.read("a"))

            store.write("b", picture())
            assertNotNull(store.read("b"))
        }

    /** Everything beside and under the store's folder. */
    private fun beside() = folder.root.list()!!.toList()

    @Test
    fun `a clearing takes the folder away at once and unlinks it on the disk thread`() =
        runTest {
            val store = store()
            store.write("a", picture())

            store.clearAll()

            assertFalse(root.exists())
            assertEquals("set aside, not yet unlinked", 1, beside().size)
            advanceUntilIdle()
            assertEquals(emptyList<String>(), beside())
        }

    @Test
    fun `two clearings in a row leave nothing`() =
        runTest {
            val store = store()
            store.write("a", picture())

            store.clearAll()
            store.clearAll()
            advanceUntilIdle()

            assertEquals(emptyList<String>(), beside())
        }

    @Test
    fun `what an earlier process set aside goes at the first use`() =
        runTest {
            File(folder.root, "stone-pictures.cleared-earlier/v/a.webp").apply { parentFile!!.mkdirs() }.writeText("x")

            store().read("a")
            advanceUntilIdle()

            assertEquals(listOf("stone-pictures"), beside())
        }

    @Test
    fun `what an earlier process set aside goes at a clearing too`() =
        runTest {
            File(folder.root, "stone-pictures.cleared-earlier/v/a.webp").apply { parentFile!!.mkdirs() }.writeText("x")

            store().clearAll()
            advanceUntilIdle()

            assertEquals(emptyList<String>(), beside())
        }

    @Test
    fun `another version's folder that would not go is tried again at the next use`() =
        runTest {
            val old = File(root, "old.0").apply { mkdirs() }
            old.resolve("a.webp").writeText("x")
            val store = store()
            assertTrue(old.setWritable(false))
            try {
                store.read("a")
                assertTrue(old.exists())
                assertTrue("logged", ShadowLog.getLogsForTag("stones").any { "old.0" in it.msg })
            } finally {
                old.setWritable(true)
            }

            store.read("a")

            assertFalse(old.exists())
        }

    @Test
    fun `a write begun before a clearing leaves no file`() =
        runTest {
            val store = store()
            // Runs up to the hop to the disk thread, which has not happened yet.
            launch(start = CoroutineStart.UNDISPATCHED) { store.write("a", picture()) }

            store.clearAll()
            advanceUntilIdle()

            assertEquals(emptyList<File>(), files())
        }

    @Test
    fun `writes racing a clearing on other threads leave no file`() =
        runBlocking {
            val disk: CoroutineDispatcher = Dispatchers.IO
            val store = StonePictureStore(root, disk, CoroutineScope(disk), Long.MAX_VALUE, Long.MAX_VALUE)
            val picture = picture()
            repeat(40) { round ->
                val writes =
                    List(8) { launch(start = CoroutineStart.UNDISPATCHED) { store.write("$round-$it", picture) } }
                // A different moment of the writes each round.
                Thread.sleep((round % 5).toLong())
                store.clearAll()
                writes.joinAll()
                assertEquals("round $round", emptyList<File>(), files())
            }
        }
}
