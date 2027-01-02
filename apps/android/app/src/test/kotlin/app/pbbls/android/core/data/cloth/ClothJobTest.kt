package app.pbbls.android.core.data.cloth

import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothMark
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.stones.SignStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ClothJobTest {
    private fun band(
        name: String = "Mara",
        d: String = "M0,0 L10,10",
    ) = ClothBand(
        width = 393.0,
        height = 146.0,
        centre = 76.0,
        ends = false,
        marks = listOf(ClothMark(x = 60.0, side = 54.0, strokes = listOf(SignStroke(d, 6.0)))),
        names = ClothStrip(top = 108.0, height = 26.0, texts = listOf(ClothName(name, x = 60.0, size = 17.0))),
    )

    @Test
    fun `jobs of the same cloth are equal and share their key`() {
        val one = ClothJob(band(), density = 2.625f, night = false)
        val other = ClothJob(band(), density = 2.625f, night = false)

        assertEquals(one, other)
        assertEquals(one.hashCode(), other.hashCode())
        assertEquals(one.key, other.key)
    }

    @Test
    fun `a name, a drawing, the screen or the theme makes another picture`() {
        val job = ClothJob(band(), density = 2f, night = false)
        val others =
            listOf(
                ClothJob(band(name = "Elio"), density = 2f, night = false),
                ClothJob(band(d = "M0,0 L10,11"), density = 2f, night = false),
                ClothJob(band(), density = 2.625f, night = false),
                ClothJob(band(), density = 2f, night = true),
            )

        others.forEach {
            assertNotEquals(job, it)
            assertNotEquals(job.key, it.key)
        }
    }

    @Test
    fun `the density stops at three`() {
        assertEquals(ClothJob(band(), density = 3f, night = false), ClothJob(band(), density = 3.5f, night = false))
    }
}
