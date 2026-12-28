package app.pbbls.android.core.data.stones

import android.app.Application
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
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

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class StoneBuildMarksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "stone-builds") }

    /** Each one is a new process. */
    private fun marks(driver: String = "engine-driver") = StoneBuildMarks(root, driver)

    private fun files() = root.walk().filter { it.isFile }.toList()

    /** A process killed while the driver builds: nothing after that instant runs, so the files are put back as they were. */
    private fun killedWhileBuilding(
        material: StoneMaterial,
        driver: String = "engine-driver",
    ) {
        var left = emptyMap<File, ByteArray>()
        marks(driver).building(material, drawn = true) { left = files().associateWith { it.readBytes() } }
        assertTrue("the mark is on disk while the driver builds", left.isNotEmpty())
        left.forEach { (file, bytes) -> file.apply { parentFile!!.mkdirs() }.writeBytes(bytes) }
    }

    private fun StoneBuildMarks.tries(material: StoneMaterial): Boolean = building(material, drawn = true) { true } ?: false

    @Test
    fun `a build that ends leaves no mark`() {
        assertEquals("built", marks().building(StoneMaterial.ONYX, drawn = true) { "built" })

        assertEquals(emptyList<File>(), files())
    }

    @Test
    fun `one unfinished build is tried again, two are not`() {
        killedWhileBuilding(StoneMaterial.ONYX)
        killedWhileBuilding(StoneMaterial.ONYX)

        assertNull(marks().building(StoneMaterial.ONYX, drawn = true) { error("the driver must not be called") })
        assertTrue("the others are not concerned", marks().tries(StoneMaterial.MALACHITE))
        // For good, not once.
        assertNull(marks().building(StoneMaterial.ONYX, drawn = false) { error("the driver must not be called") })
    }

    @Test
    fun `a build that ends clears the one that did not`() {
        killedWhileBuilding(StoneMaterial.ONYX)
        assertTrue(marks().tries(StoneMaterial.ONYX))
        killedWhileBuilding(StoneMaterial.ONYX)

        assertTrue(marks().tries(StoneMaterial.ONYX))
    }

    @Test
    fun `a build that throws or is cancelled is not an unfinished one`() {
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
        killedWhileBuilding(StoneMaterial.ONYX)
        killedWhileBuilding(StoneMaterial.ONYX)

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
        killedWhileBuilding(StoneMaterial.ONYX)
        killedWhileBuilding(StoneMaterial.ONYX)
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
}
