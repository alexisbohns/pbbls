package app.pbbls.android.core.ui.render

import org.junit.Assert.assertEquals
import org.junit.Test

/** The transform algebra the seals, the rings and the glyphs are placed with. */
class AffineTest {
    @Test
    fun `concat applies the argument first then the receiver`() {
        // translate(10,20) ∘ scale(2): p → translate(scale(p)) = (2·x + 10, 2·y + 20).
        val t = Affine(1f, 0f, 0f, 1f, 10f, 20f).concat(Affine(2f, 0f, 0f, 2f, 0f, 0f))
        assertEquals(Affine(2f, 0f, 0f, 2f, 10f, 20f), t)
    }

    @Test
    fun `identity is a concat no-op on both sides`() {
        val t = Affine(0.7f, 0f, 0f, 0.7f, 30f, 30f)
        assertEquals(t, t.concat(Affine.IDENTITY))
        assertEquals(t, Affine.IDENTITY.concat(t))
    }
}
