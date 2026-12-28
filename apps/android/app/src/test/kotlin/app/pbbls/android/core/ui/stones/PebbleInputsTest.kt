package app.pbbls.android.core.ui.stones

import app.pbbls.android.core.common.stones.StoneFamily
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.emotionsOf
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.EmotionWithPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The families a stone is drawn from, as the web's `pebbleInputs` reads them. */
class PebbleInputsTest {
    private val palette: EmotionPalette =
        requireNotNull(
            EmotionPalette.fromHex(
                primaryHex = "#7B5E99FF",
                secondaryHex = "#AE91CCFF",
                lightHex = "#F2EFF5FF",
                surfaceHex = "#7B5E991A",
                darkHex = "#2A2138FF",
                shadedHex = "#4A3A5CFF",
            ),
        )

    private val byEmotionId =
        listOf("happy" to "joy", "proud" to "pride", "afraid" to "fear", "anxious" to "fear")
            .associate { (id, category) ->
                id to EmotionWithPalette(id, id, id, "🙂", "cat-$category", category, category, palette)
            }

    @Test
    fun `the main emotion's family first, then the second's`() {
        assertEquals(listOf("joy", "fear"), familiesOf("happy", "afraid", byEmotionId))
        assertEquals(listOf("fear", "joy"), familiesOf("afraid", "happy", byEmotionId))
    }

    @Test
    fun `no second emotion, or none at all`() {
        assertEquals(listOf("joy"), familiesOf("happy", null, byEmotionId))
        assertEquals(emptyList<String>(), familiesOf(null, null, byEmotionId))
    }

    @Test
    fun `an unknown emotion is left out`() {
        assertEquals(listOf("joy"), familiesOf("happy", "new", byEmotionId))
        assertEquals(listOf("fear"), familiesOf("new", "afraid", byEmotionId))
        assertEquals(emptyList<String>(), familiesOf("happy", "afraid", emptyMap()))
    }

    @Test
    fun `two emotions of one family are both told, and the engine draws one`() {
        for (second in listOf("afraid", "anxious")) {
            val families = familiesOf("afraid", second, byEmotionId)
            assertEquals(listOf("fear", "fear"), families)
            assertEquals(listOf(StoneFamily.FEAR), emotionsOf(families))
        }
    }

    private fun moment(second: String?) =
        UiFixtures.pathMoment().let { it.copy(pebble = it.pebble?.copy(secondaryEmotion = second?.let { id -> EmotionRef(id, id, id) })) }

    @Test
    fun `a moment's families are not known until the emotions have loaded`() =
        runTest {
            val rows = EmotionRows("joy", "fear")
            val palettes = fakeEmotionPaletteService(rows.engine)
            assertNull(palettes.familiesOf(moment("emotion-fear")))

            rows.isUp = false
            palettes.load()
            assertTrue(palettes.loadFailed)
            assertNull("a failed load is no answer", palettes.familiesOf(moment("emotion-fear")))

            rows.isUp = true
            palettes.load()
            assertEquals(listOf("joy", "fear"), palettes.familiesOf(moment("emotion-fear")))
            assertEquals(listOf("joy"), palettes.familiesOf(moment(null)))
            assertEquals("one it does not know is left out", listOf("joy"), palettes.familiesOf(moment("emotion-new")))
        }

    @Test
    fun `a pebble read whole says the same as its row on the Path`() =
        runTest {
            val palettes = fakeEmotionPaletteService(EmotionRows("joy", "fear").engine)
            val fear = EmotionRef("emotion-fear", "fear", "Fear")
            val whole = UiFixtures.momentPebble().copy(secondaryEmotion = fear)
            assertNull(palettes.familiesOf(whole))

            palettes.load()
            assertEquals(palettes.familiesOf(moment(fear.id)), palettes.familiesOf(whole))
            assertEquals(listOf("joy"), palettes.familiesOf(UiFixtures.momentPebble()))
        }

    @Test
    fun `the matters of a Path's pebbles, both emotions counted, bare moments left out`() {
        val base = UiFixtures.pathMoment()

        fun pebble(
            valence: Valence,
            main: String?,
            second: String? = null,
        ) = base.copy(
            pebble =
                UiFixtures.pathPebble(valence = valence).copy(
                    emotion = main?.let { EmotionRef(it, it, it) },
                    secondaryEmotion = second?.let { EmotionRef(it, it, it) },
                ),
        )

        fun matters(vararg moments: PathMoment) = materialsOf(moments.toList(), byEmotionId)

        assertEquals(setOf(StoneMaterial.STARRY_OPAL), matters(pebble(Valence.HIGHLIGHT_SMALL, "happy")))
        assertEquals(setOf(StoneMaterial.ONYX), matters(pebble(Valence.HIGHLIGHT_SMALL, "happy", "afraid")))
        assertEquals(setOf(StoneMaterial.LABRADORITE), matters(pebble(Valence.LOWLIGHT_LARGE, "afraid")))
        assertEquals("a grey stone", setOf(StoneMaterial.MALACHITE), matters(pebble(Valence.NEUTRAL_SMALL, null)))
        assertEquals(emptySet<StoneMaterial>(), matters(base.copy(pebble = null)))
        assertEquals(2, matters(pebble(Valence.HIGHLIGHT_SMALL, "happy"), pebble(Valence.LOWLIGHT_SMALL, "afraid")).size)
    }
}
