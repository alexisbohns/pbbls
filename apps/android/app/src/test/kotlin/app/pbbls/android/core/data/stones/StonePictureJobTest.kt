package app.pbbls.android.core.data.stones

import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.common.stones.StoneInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class StonePictureJobTest {
    private fun inputs(
        positiveness: Int = 1,
        intensity: Int = 2,
        families: List<String> = listOf("joy", "fear"),
        strokes: List<SignStroke> = listOf(SignStroke("M10,10 L90,90", 6.0)),
        pebbleId: String = "0f8a2c4e-1b3d-4e5f-8a9b-0c1d2e3f4a5b",
        displayed: Int = 56,
    ) = StoneInputs(positiveness, intensity, families, strokes, pebbleId, displayed)

    private fun job(
        inputs: StoneInputs = inputs(),
        density: Float = 2.625f,
        night: Boolean = false,
    ) = StonePictureJob(inputs, density, night)

    @Test
    fun `a key is a SHA-256 in lowercase hex, the same for equal jobs`() {
        assertTrue(job().key.matches(Regex("[0-9a-f]{64}")))
        assertEquals(job().key, job().key)
        assertEquals("${StoneData.ENGINE_VERSION}.1", PICTURE_VERSION)
    }

    @Test
    fun `every input that changes changes the key`() {
        val changed =
            listOf(
                job(inputs(positiveness = 0)),
                job(inputs(intensity = 3)),
                job(inputs(families = listOf("fear", "joy"))),
                job(inputs(families = listOf("joy"))),
                job(inputs(strokes = emptyList())),
                job(inputs(strokes = listOf(SignStroke("M10,10 L90,91", 6.0)))),
                job(inputs(strokes = listOf(SignStroke("M10,10 L90,90", 7.0)))),
                job(inputs(pebbleId = "0f8a2c4e-1b3d-4e5f-8a9b-0c1d2e3f4a5c")),
                job(inputs(displayed = 57)),
                job(density = 2f),
                job(night = true),
            )
        val keys = (changed + job()).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `text never slides from one field into the next`() {
        fun key(vararg strokes: String) = job(inputs(strokes = strokes.map { SignStroke(it, 6.0) })).key
        assertNotEquals(key("M0 0", "L1 1"), key("M0 0L1 1"))
        assertNotEquals(key("M0 0L", "1 1"), key("M0 0", "L1 1"))
        assertNotEquals(key(""), key())
        // Two broken characters that a byte encoding would both write as "?".
        assertNotEquals(key("\uD800"), key("\uD801"))
    }

    @Test
    fun `an id in capitals names the same picture`() {
        val id = "0f8a2c4e-1b3d-4e5f-8a9b-0c1d2e3f4a5b"
        assertEquals(job(inputs(pebbleId = id)).key, job(inputs(pebbleId = id.uppercase())).key)
    }

    @Test
    fun `families count as the stone reads them`() {
        fun key(vararg families: String) = job(inputs(families = families.toList())).key
        assertEquals(key("joy", "fear"), key("joy", "unheard-of", "joy", "fear", "anger"))
        assertEquals(key(), key("shame"))
        assertEquals(key(), key("unheard-of"))
    }

    @Test
    fun `a face is the same stone at any size, and no other`() {
        assertEquals(job().face, job(inputs(displayed = 240), density = 1f).face)
        assertNotEquals(job().face, job(night = true).face)
        assertNotEquals(job().face, job(inputs(intensity = 3)).face)
    }

    @Test
    fun `jobs for the same picture are equal`() {
        assertEquals(job(), job())
        assertEquals(job().hashCode(), job().hashCode())
        assertEquals(job(density = 3f), job(density = 4f))
        assertNotEquals(job(), job(inputs(displayed = 57)))
        assertNotEquals(job(), job(density = 2f))
        assertNotEquals(job(), job(night = true))
        assertNotEquals(job(), job(inputs(positiveness = 0)))
    }

    @Test
    fun `the density is rounded to two decimals, between 1 and 3`() {
        assertEquals(2.63f, job(density = 2.625f).density, 0f)
        assertEquals(3f, job(density = 3.5f).density, 0f)
        assertEquals(1f, job(density = 0f).density, 0f)
        assertEquals(1f, job(density = Float.NaN).density, 0f)
        assertEquals(job(density = 2.6251f).key, job(density = 2.6299f).key)
        assertEquals(job(density = 3f).key, job(density = 4f).key)
    }

    @Test
    fun `the key knows every field of what it names`() {
        fun fields(type: Class<*>) =
            type.declaredFields
                .filterNot { Modifier.isStatic(it.modifiers) }
                .map { it.name }
                .toSet()
        val message = "A field was added, removed or renamed: see that writeStone or key in StonePictureJob counts it."

        assertEquals(
            message,
            setOf("positiveness", "intensity", "families", "strokes", "pebbleId", "displayed"),
            fields(StoneInputs::class.java),
        )
        assertEquals(message, setOf("d", "width"), fields(SignStroke::class.java))
    }

    @Test
    fun `equal inputs are equal`() {
        assertEquals(inputs(), inputs())
        assertEquals(inputs().hashCode(), inputs().hashCode())
    }
}
