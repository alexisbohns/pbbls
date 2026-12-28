package app.pbbls.android.core.data.stones

import app.pbbls.android.core.common.stones.StoneData
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoneProgramFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "stone-programs") }

    private fun files(
        renderer: String = "Mali-G715",
        version: String = "OpenGL ES 3.2 v1.r44",
        fingerprint: String = "google/shiba/1",
    ) = StoneProgramFiles(root, renderer, version, fingerprint)

    private val binary = ProgramBinary(0x8741, byteArrayOf(1, 2, 3, 4, 5))

    private fun kept() = root.walk().filter { it.isFile }.toList()

    @Test
    fun `a program reads back as it was kept, by a later launch too`() {
        files().write("opal.bake", binary)

        val read = files().read("opal.bake")!!
        assertEquals(binary.format, read.format)
        assertArrayEquals(binary.bytes, read.bytes)
        assertNull(files().read("onyx.bake"))
        assertEquals(1, kept().size)
        assertTrue(
            kept()
                .single()
                .parentFile!!
                .name
                .startsWith("${StoneData.ENGINE_VERSION}-"),
        )
    }

    @Test
    fun `another driver or build never reads them, and their folder is removed`() {
        val others =
            listOf(
                files(renderer = "Adreno 740"),
                files(version = "OpenGL ES 3.2 v1.r45"),
                files(fingerprint = "google/shiba/2"),
            )
        for (other in others) {
            files().write("opal.bake", binary)

            assertNull(other.read("opal.bake"))
            assertEquals(emptyList<File>(), kept())
            assertEquals(emptyList<String>(), root.list()!!.toList())
        }
    }

    @Test
    fun `another engine's folder is removed`() {
        File(root, "0000-abc").apply { mkdirs() }.resolve("opal.bake").writeText("old")

        files().write("opal.bake", binary)

        assertEquals(1, root.list()!!.size)
    }

    @Test
    fun `a forgotten program is gone`() {
        files().write("opal.bake", binary)

        files().forget("opal.bake")

        assertNull(files().read("opal.bake"))
        assertEquals(emptyList<File>(), kept())
    }

    @Test
    fun `a file too short to hold a program is a miss and is removed`() {
        files().write("opal.bake", binary)
        kept().single().writeBytes(byteArrayOf(0, 0))

        assertNull(files().read("opal.bake"))
        assertEquals(emptyList<File>(), kept())
    }

    @Test
    fun `a folder that cannot be made keeps nothing and throws nothing`() {
        root.writeText("in the way")

        files().write("opal.bake", binary)
        assertNull(files().read("opal.bake"))
        files().forget("opal.bake")

        assertFalse(root.isDirectory)
    }
}
