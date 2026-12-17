package app.pbbls.android.core.data.voice

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** [VoiceFileStore]: where takes and downloads live, and the sweep of what an earlier process left behind. */
class VoiceFileStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory get() = folder.root.resolve("voice")
    private var now = 1_800_000_000_000L

    private fun TestScope.store() = VoiceFileStore(directory, StandardTestDispatcher(testScheduler)) { now }

    private fun leftover(
        name: String,
        ageMillis: Long,
    ): File {
        directory.mkdirs()
        return directory.resolve(name).also {
            it.writeText("stub")
            assertTrue(it.setLastModified(now - ageMillis))
        }
    }

    @Test
    fun `takes and downloads are distinct m4a files in an existing directory`() =
        runTest {
            val store = store()
            val take = store.newTake()
            val download = store.newDownload()

            assertTrue(directory.isDirectory)
            assertEquals(listOf(directory, directory), listOf(take.parentFile, download.parentFile))
            assertEquals(listOf("m4a", "m4a"), listOf(take.extension, download.extension))
            assertNotEquals(take, store.newTake())
            assertFalse("the recorder makes the file", take.exists())
        }

    @Test
    fun `nothing is touched before the first use`() =
        runTest {
            val old = leftover("old.m4a", 48.hours.inWholeMilliseconds)
            store()
            testScheduler.runCurrent()
            assertTrue(old.exists())
        }

    @Test
    fun `the first use removes files older than a day and keeps the rest`() =
        runTest {
            val old = leftover("old.m4a", (24.hours + 1.minutes).inWholeMilliseconds)
            val recent = leftover("recent.m4a", (24.hours - 1.minutes).inWholeMilliseconds)
            store().newTake()
            assertFalse(old.exists())
            assertTrue(recent.exists())
        }

    @Test
    fun `a file in use is never swept, however long the app stays open`() =
        runTest {
            val store = store()
            val take = store.newTake().also { it.writeText("stub") }
            now += 72.hours.inWholeMilliseconds
            store.newTake()
            store.newDownload()
            assertTrue(take.exists())
        }

    @Test
    fun `a directory cleared while the app runs comes back`() =
        runTest {
            val store = store()
            store.newTake()
            directory.deleteRecursively()
            store.newTake()
            assertTrue(directory.isDirectory)
        }

    @Test
    fun `deleting a missing file is harmless`() =
        runTest {
            val store = store()
            val take = store.newTake().also { it.writeText("stub") }
            store.delete(take)
            assertFalse(take.exists())
            store.delete(take)
        }
}
