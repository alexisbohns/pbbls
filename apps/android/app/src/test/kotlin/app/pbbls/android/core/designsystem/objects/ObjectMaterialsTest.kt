package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import org.junit.Assert.assertEquals
import org.junit.Test

/** The materials every moment object shares (iOS `ObjectMaterials`): the hex builder, the night's dim, the cast. */
class ObjectMaterialsTest {
    @Test
    fun `hex reads 0xRRGGBB as sRGB with its opacity`() {
        val c = ObjectMaterials.hex(0x463016, 0.30f)
        assertEquals(0x46 / 255f, c.red, 2e-3f)
        assertEquals(0x30 / 255f, c.green, 2e-3f)
        assertEquals(0x16 / 255f, c.blue, 2e-3f)
        assertEquals(0.30f, c.alpha, 2e-3f)
        assertEquals(1f, ObjectMaterials.hex(0xFFFFFF).alpha, 0f)
    }

    @Test
    fun `night multiplies a material by DB, day by nothing`() {
        assertEquals(ObjectMaterials.hex(0xDBDBDB), ObjectMaterials.DIM_NIGHT)
        assertEquals(Color.White, ObjectMaterials.dim(night = false))
        assertEquals(ObjectMaterials.DIM_NIGHT, ObjectMaterials.dim(night = true))
        val paper = ObjectMaterials.hex(0xF4E6CB, 0.5f)
        assertEquals(paper, paper.dimmed(night = false))
        val night = paper.dimmed(night = true)
        assertEquals(paper.red * 0xDB / 255f, night.red, 2e-3f)
        assertEquals(paper.green * 0xDB / 255f, night.green, 2e-3f)
        assertEquals(paper.blue * 0xDB / 255f, night.blue, 2e-3f)
        assertEquals("alpha is kept", 0.5f, night.alpha, 2e-3f)
    }

    @Test
    fun `the cast shadow deepens at night`() {
        assertEquals(ObjectMaterials.hex(0x463016, 0.30f), ObjectMaterials.cast(night = false))
        assertEquals(ObjectMaterials.hex(0x000000, 0.62f), ObjectMaterials.cast(night = true))
    }

    @Test
    fun `the shared inks are the boards'`() {
        assertEquals(ObjectMaterials.hex(0x1A140D), ObjectMaterials.GRAIN_INK)
        assertEquals(ObjectMaterials.hex(0x332E26), ObjectMaterials.FIBRE_INK)
        assertEquals(ObjectMaterials.hex(0x40260F), ObjectMaterials.KRAFT_INK)
        assertEquals(ObjectMaterials.hex(0xF4E6CB), ObjectMaterials.KRAFT_LIGHT)
        assertEquals(ObjectMaterials.hex(0x14161A), ObjectMaterials.PLASTIC_INK)
        assertEquals(ObjectMaterials.hex(0x704214), ObjectMaterials.SEPIA)
    }
}
