package app.pbbls.android.core.data.stones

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

    private fun assertShader(file: String) {
        val source = read(file)
        assertTrue("$file must start with its version", source.startsWith("#version 300 es\n"))
        assertTrue("$file has no main", "void main()" in source)
    }

    private fun read(file: String) = stoneAsset(file).use { it.readBytes().decodeToString() }
}
