package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The cases of `packages/stones/src/math.test.ts`; the other numbers written out are the ones the engine gives. */
class StoneMathTest {
    @Test
    fun `hash gives the same numbers as the shaders' h11`() {
        val found = listOf(0.0, 1.0, 1.5, 21.0, 90533.0, 755021.0, -3.25).map { (hash(it) * 16777216).toInt() }
        assertEquals(listOf(9794607, 13316767, 7383279, 7781485, 4385824, 7846759, 930265), found)
    }

    @Test
    fun `hash reads its argument on steps of a 64th`() {
        assertEquals(hash(2.0), hash(2 + 1.0 / 256), 0.0)
        assertNotEquals(hash(2.0), hash(2 + 1.0 / 64), 0.0)
    }

    @Test
    fun `sineHash is the engine's`() {
        assertEquals(0.7674902132130228, sineHash(21.0, 3), 1e-9)
        assertEquals(0.311240147711942, sineHash(90533.0, 7, 12.9, 78.2), 1e-9)
    }

    @Test
    fun `smoothstep, bump and hypot`() {
        assertEquals(0.15625, smoothstep(0.0, 2.0, 0.5), 0.0)
        assertEquals(1.0, smoothstep(0.0, 2.0, 9.0), 0.0)
        assertEquals(1.0, smoothstep(2.0, 0.0, -1.0), 0.0)
        assertEquals(listOf(0.0, 0.5, 1.0, 0.5, 0.0), listOf(0.0, 0.5, 1.5, 2.5, 3.0).map { bump(it, 0.0, 1.0, 2.0, 3.0) })
        assertEquals(5.0, hypot(3.0, 4.0), 0.0)
        assertEquals(3.0, hypot(1.0, 2.0, 2.0), 0.0)
    }
}
