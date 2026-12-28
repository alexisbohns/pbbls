package app.pbbls.android.core.ui.stones

import app.pbbls.android.core.common.stones.StoneFamily
import app.pbbls.android.core.common.stones.emotionsOf
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.EmotionWithPalette
import org.junit.Assert.assertEquals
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
}
