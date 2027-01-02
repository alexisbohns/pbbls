package app.pbbls.android.core.data.cloth

import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.data.stones.ProgramBinary
import app.pbbls.android.core.data.stones.StoneProgramFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ClothProgramFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val cloth by lazy { File(folder.root, "cloth-programs") }

    private fun files() = clothProgramFiles(cloth, "Mali-G715", "OpenGL ES 3.2", "google/shiba/1")

    private val binary = ProgramBinary(1, byteArrayOf(1, 2, 3))

    @Test
    fun `the folder is named after the cloth's engine, not the stones'`() {
        files().write("cotton_weave-abc", binary)

        val name = cloth.list()!!.single()
        assertTrue(name, name.startsWith("${ClothData.ENGINE_VERSION}-"))
    }

    @Test
    fun `programs of another engine or shader are removed, and the stones' are left`() {
        val stones = File(folder.root, "stone-programs")
        StoneProgramFiles(stones, "Mali-G715", "OpenGL ES 3.2", "google/shiba/1").write("opal.bake", binary)
        val stoneFolder = stones.list()!!.single()
        // As the folders of another cloth, and of the build that named them after the stones.
        for (old in listOf("000000000000-00000000-abc", "${StoneData.ENGINE_VERSION}-abc")) {
            File(cloth, old).apply { mkdirs() }.resolve("cotton_weave-old").writeText("old")
        }

        files().write("cotton_weave-abc", binary)

        assertEquals(1, cloth.list()!!.size)
        assertEquals(listOf(stoneFolder), stones.list()!!.toList())
        assertEquals(1, File(stones, stoneFolder).list()!!.size)
    }
}
