package app.pbbls.android.core.data.cloth

import app.pbbls.android.core.common.cloth.ClothMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What is the cloth's own: the matters and their names. The counting is the stones', tested there. */
class ClothBuildMarksTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val root by lazy { temp.newFolder("cloth-builds") }

    private fun marks() = ClothBuildMarks(root, "engine-driver", { _, _ -> true }, pid = 1, now = { 1L })

    /** As a process leaves it that ended while it built. */
    private fun left(material: ClothMaterial) {
        File(root, "engine-driver/${material.slug}").apply { parentFile!!.mkdirs() }.writeText("1 7 70")
    }

    @Test
    fun `two crashes give a matter of the cloth up, and not the others`() {
        left(ClothMaterial.COTTON)

        val marks = marks()

        assertNull(marks.building(ClothMaterial.COTTON, drawn = false) { error("the driver must not be called") })
        assertEquals("built", marks.building(ClothMaterial.SAND, drawn = false) { "built" })
        assertEquals("2", File(root, "engine-driver/cotton").readText())
    }
}
