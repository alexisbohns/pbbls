package app.pbbls.android.core.data.stones

import android.app.Application
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class StoneBuildMarksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "stone-builds") }

    /** What the system knows of the processes that ended: whether each crashed in native code. */
    private val ends = mutableMapOf<Int, Boolean>()

    /** What was asked of the system: a process, and when it was alive. */
    private val asked = mutableListOf<Pair<Int, Long>>()
    private var lastPid = 100

    /** Each one is a new process. The clock reads ten times its number. */
    private fun marks(driver: String = "engine-driver"): StoneBuildMarks {
        val pid = ++lastPid
        return StoneBuildMarks(
            root,
            driver,
            { ended, at ->
                asked += ended to at
                ends[ended]
            },
            pid,
            { pid * 10L },
        )
    }

    private fun files() = root.walk().filter { it.isFile && it.name != DRAWN }.toList()

    /** What is on the disk, for [restore] to put back once the process is meant to have ended. */
    private fun snapshot(): Map<File, ByteArray> = root.walk().filter { it.isFile }.associateWith { it.readBytes() }

    private fun restore(files: Map<File, ByteArray>) {
        root.deleteRecursively()
        files.forEach { (file, bytes) -> file.apply { parentFile!!.mkdirs() }.writeBytes(bytes) }
    }

    /**
     * A process that ends while the driver builds: nothing after that instant runs, so the files are put back as they
     * were. [crashed] is what the system says of it later, null for nothing.
     */
    private fun endedWhileBuilding(
        material: StoneMaterial,
        crashed: Boolean?,
        driver: String = "engine-driver",
        marks: StoneBuildMarks = marks(driver),
    ) {
        var left = emptyMap<File, ByteArray>()
        marks.building(material, drawn = true) { left = snapshot() }
        assertTrue("the mark is on disk while the driver builds", left.any { it.key.name == material.id })
        restore(left)
        crashed?.let { ends[lastPid] = it }
    }

    private fun crashedWhileBuilding(
        material: StoneMaterial,
        driver: String = "engine-driver",
    ) = endedWhileBuilding(material, crashed = true, driver)

    private fun StoneBuildMarks.tries(material: StoneMaterial): Boolean = building(material, drawn = true) { true } ?: false

    @Test
    fun `a build that ends leaves no mark`() {
        assertEquals("built", marks().building(StoneMaterial.ONYX, drawn = true) { "built" })

        assertEquals(emptyList<File>(), files())
    }

    @Test
    fun `one crash is tried again, two are not`() {
        crashedWhileBuilding(StoneMaterial.ONYX)
        crashedWhileBuilding(StoneMaterial.ONYX)

        assertNull(marks().building(StoneMaterial.ONYX, drawn = true) { error("the driver must not be called") })
        assertTrue("the others are not concerned", marks().tries(StoneMaterial.MALACHITE))
        // For good, not once.
        assertNull(marks().building(StoneMaterial.ONYX, drawn = false) { error("the driver must not be called") })
    }

    @Test
    fun `a process ended for any other reason counts for nothing`() {
        repeat(5) { endedWhileBuilding(StoneMaterial.ONYX, crashed = false) }

        assertTrue(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `an ordinary end between two crashes does not hide them`() {
        crashedWhileBuilding(StoneMaterial.ONYX)
        endedWhileBuilding(StoneMaterial.ONYX, crashed = false)
        assertEquals(1, files().size)
        crashedWhileBuilding(StoneMaterial.ONYX)

        assertFalse(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `an end the system knows nothing of counts as a crash`() {
        repeat(2) { endedWhileBuilding(StoneMaterial.ONYX, crashed = null) }

        assertFalse(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `the system is asked only of a mark left over, once, with its process and time`() {
        marks().building(StoneMaterial.ONYX, drawn = true) { }
        marks().building(StoneMaterial.ONYX, drawn = true) { }
        assertEquals(emptyList<Pair<Int, Long>>(), asked)

        crashedWhileBuilding(StoneMaterial.ONYX)
        val first = lastPid
        crashedWhileBuilding(StoneMaterial.ONYX)
        val second = lastPid
        // The system forgets, the count does not.
        repeat(3) { assertFalse(marks().tries(StoneMaterial.ONYX)) }

        assertEquals(listOf(first to first * 10L, second to second * 10L), asked)
    }

    @Test
    fun `a mark that cannot be removed is emptied, and an empty one is none`() {
        repeat(3) {
            val marks = marks()
            try {
                assertTrue(marks.building(StoneMaterial.ONYX, drawn = true) { files().single().parentFile!!.setWritable(false) }!!)
            } finally {
                root.listFiles()!!.forEach { it.setWritable(true) }
            }
            assertEquals(0L, files().single().length())
        }
        assertEquals(emptyList<Pair<Int, Long>>(), asked)
        assertTrue(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `a driver that crashes at the first draw is found out, though it prepares well`() {
        repeat(2) {
            val marks = marks()
            assertEquals("launch ${it + 1}", true, marks.building(StoneMaterial.ONYX, drawn = false) { true })
            endedWhileBuilding(StoneMaterial.ONYX, crashed = true, marks = marks)
        }

        assertNull(marks().building(StoneMaterial.ONYX, drawn = false) { error("the driver must not be called") })
    }

    @Test
    fun `a stone drawn after a crash clears the count`() {
        crashedWhileBuilding(StoneMaterial.ONYX)
        assertTrue(marks().tries(StoneMaterial.ONYX))
        assertEquals(emptyList<File>(), files())
        crashedWhileBuilding(StoneMaterial.ONYX)

        assertTrue(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `an exception or a cancellation after a crash keeps the count`() {
        for (end in listOf(StoneGlException("refused", lost = false), CancellationException("left"))) {
            crashedWhileBuilding(StoneMaterial.ONYX)
            assertEquals(end, runCatching { marks().building(StoneMaterial.ONYX, drawn = true) { throw end } }.exceptionOrNull())
            crashedWhileBuilding(StoneMaterial.ONYX)

            assertFalse(marks().tries(StoneMaterial.ONYX))
            // The next one starts anew.
            root.deleteRecursively()
        }
    }

    @Test
    fun `a build that throws or is cancelled is not a crash`() {
        for (end in listOf(StoneGlException("refused", lost = false), CancellationException("left"), OutOfMemoryError())) {
            repeat(3) {
                val thrown = runCatching { marks().building(StoneMaterial.ONYX, drawn = true) { throw end } }.exceptionOrNull()
                assertEquals(end, thrown)
                assertEquals(emptyList<File>(), files())
            }
        }
    }

    @Test
    fun `another driver starts from nothing, and the old marks go`() {
        crashedWhileBuilding(StoneMaterial.ONYX)
        crashedWhileBuilding(StoneMaterial.ONYX)

        assertTrue(marks("engine-other").tries(StoneMaterial.ONYX))

        assertEquals(emptyList<File>(), files())
    }

    @Test
    fun `once drawn, a matter is not marked again in this process`() {
        val marks = marks()

        fun marked(drawn: Boolean): Boolean = marks.building(StoneMaterial.ONYX, drawn) { files().isNotEmpty() }!!

        // The driver may put off the work until the first stone.
        assertTrue(marked(drawn = false))
        assertTrue(marked(drawn = true))
        assertEquals(false, marked(drawn = true))
        assertEquals(false, marked(drawn = false))
    }

    @Test
    fun `a matter given up is said once`() {
        crashedWhileBuilding(StoneMaterial.ONYX)
        crashedWhileBuilding(StoneMaterial.ONYX)
        ShadowLog.clear()

        val marks = marks()
        repeat(3) { assertEquals(false, marks.tries(StoneMaterial.ONYX)) }

        assertEquals(1, ShadowLog.getLogsForTag("stones").count { "onyx" in it.msg })
    }

    @Test
    fun `a mark that cannot be written does not stop the drawing`() {
        root.writeText("a file where the folder should be")

        assertTrue(marks().tries(StoneMaterial.ONYX))
    }

    /** Nothing can be written there, as on a full disk. What is there can be read. */
    private fun <T> withNoRoom(block: () -> T): T {
        root.listFiles()!!.forEach { it.setWritable(false) }
        return try {
            block()
        } finally {
            root.listFiles()!!.forEach { it.setWritable(true) }
        }
    }

    @Test
    fun `a matter that crashed is not built when it cannot be marked, and its count stays`() {
        crashedWhileBuilding(StoneMaterial.ONYX)

        withNoRoom {
            val marks = marks()
            repeat(2) { assertNull(marks.building(StoneMaterial.ONYX, drawn = true) { error("the driver must not be called") }) }
        }

        // The disk has room again: one more crash is enough.
        crashedWhileBuilding(StoneMaterial.ONYX)
        assertFalse(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `half-written marks are removed and count for nothing`() {
        val partial = File(root, "engine-driver/onyx.123$PARTIAL_SUFFIX").apply { parentFile!!.mkdirs() }
        partial.writeText("2")

        assertTrue(marks().tries(StoneMaterial.ONYX))
        assertFalse(partial.exists())
    }

    /** A phone whose driver crashes on [bad]. */
    private inner class Phone(
        private val bad: Set<StoneMaterial>,
    ) {
        var crashes = 0
            private set

        /** One launch, with a stone of each of [asked] on screen, the nearest first. Says which were drawn before it ended. */
        fun launch(asked: List<StoneMaterial>): Set<StoneMaterial> {
            val marks = marks()
            val done = mutableSetOf<StoneMaterial>()
            // As the queue does.
            for (material in asked.sortedBy { it in marks.doubtful }) {
                var atCrash: Map<File, ByteArray>? = null
                val isDrawn =
                    marks.building(material, drawn = true) {
                        if (material in bad) atCrash = snapshot()
                        true
                    }
                atCrash?.let {
                    restore(it)
                    ends[lastPid] = true
                    crashes++
                    return done
                }
                if (isDrawn == true) done += material
            }
            return done
        }
    }

    @Test
    fun `a driver that draws nothing crashes the app four times, whatever is asked`() {
        val phone = Phone(bad = StoneMaterial.entries.toSet())

        repeat(20) { phone.launch(StoneMaterial.entries.shuffled(Random(it))) }

        assertEquals(4, phone.crashes)
    }

    @Test
    fun `two matters that crash twice each leave the seven others, then and later`() {
        val bad = setOf(StoneMaterial.LABRADORITE, StoneMaterial.HOT_CRACK)
        val phone = Phone(bad)
        val nearestFirst = bad + StoneMaterial.entries

        repeat(4) { phone.launch(nearestFirst.toList()) }

        assertEquals(4, phone.crashes)
        repeat(3) { assertEquals(StoneMaterial.entries.toSet() - bad, phone.launch(nearestFirst.toList())) }
        assertEquals(4, phone.crashes)
    }

    @Test
    fun `a matter that crashed once is tried again when nothing else is asked`() {
        crashedWhileBuilding(StoneMaterial.ONYX)

        assertEquals(setOf(StoneMaterial.ONYX), Phone(bad = emptySet()).launch(listOf(StoneMaterial.ONYX)))
    }

    @Test
    fun `no matter is doubtful once a stone was drawn on this driver`() {
        crashedWhileBuilding(StoneMaterial.ONYX)
        assertEquals(setOf(StoneMaterial.ONYX), marks().doubtful)
        assertTrue(marks().tries(StoneMaterial.MALACHITE))
        assertEquals(emptySet<StoneMaterial>(), marks().doubtful)

        assertTrue("another driver knows nothing of it", marks("engine-other").tries(StoneMaterial.ONYX))
    }

    @Test
    fun `a phone given up is said once`() {
        for (material in StoneMaterial.entries.take(4)) crashedWhileBuilding(material)
        ShadowLog.clear()

        val marks = marks()
        StoneMaterial.entries.forEach { assertNull(marks.building(it, drawn = true) { error("the driver must not be called") }) }

        assertEquals(1, ShadowLog.getLogsForTag("stones").size)
    }
}
