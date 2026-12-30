package app.pbbls.android.core.data.stones

import app.pbbls.android.core.common.stones.GoldenStones
import app.pbbls.android.core.common.stones.StoneBirth
import app.pbbls.android.core.common.stones.StoneBirths
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.stoneAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The renderer asks for its shaders by name: each must be in the assets, whole. */
class StoneAssetsTest {
    @Test
    fun `every material has its two shaders`() {
        assertEquals(9, StoneMaterial.entries.size)
        for (material in StoneMaterial.entries) {
            assertShader(StoneShaders.bake(material))
            assertShader(StoneShaders.light(material))
        }
    }

    @Test
    fun `the shaders every material shares are there`() {
        assertShader(StoneShaders.GEOMETRY)
        assertShader(StoneShaders.SIGN)
        assertShader(StoneShaders.VERTEX)
    }

    @Test
    fun `a bake has the switch its probes need`() {
        for (material in StoneMaterial.entries) {
            assertTrue(material.id, "uniform float uProbe;" in read(StoneShaders.bake(material)))
        }
    }

    @Test
    fun `every birth has its shaders`() {
        val births = StoneBirths(::stoneAsset)
        val files =
            GoldenStones.births.flatMapTo(mutableSetOf()) {
                val material = StoneMaterial.entries.first { material -> material.id == it.expect.material }
                val row = births.row(StoneBirth.entries.first { birth -> birth.id == it.expect.birth })
                listOf(StoneShaders.light(material, row), StoneShaders.bake(material, row))
            }
        files.forEach(::assertShader)
        assertEquals("light shaders", 15, files.count { ".light." in it })
        assertEquals("bakes of their own", 2, files.count { "~" in it && ".bake." in it })
        for (file in files.filter { ".light." in it }) {
            for (uniform in listOf(
                "uCut",
                "uSoft",
                "uK",
            )) {
                assertTrue("$file $uniform", Regex("uniform float [^;]*$uniform").containsMatchIn(read(file)))
            }
        }
    }

    private fun assertShader(file: String) {
        val source = read(file)
        assertTrue("$file must start with its version", source.startsWith("#version 300 es\n"))
        assertTrue("$file has no main", "void main()" in source)
    }

    private fun read(file: String) = stoneAsset(file).use { it.readBytes().decodeToString() }
}
