package app.pbbls.android.features.path.valence

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The polarity words, Positive / Neutral / Negative, mirroring iOS's `PolarityWordsTests`. Only the
 * words changed: resource names and stored values keep `highlight` and `lowlight`, and the stones keep
 * their material names.
 */
class PolarityWordsTest {
    /** Every `<string>` and every `<item>` of a `<plurals>` or `<string-array>`, keyed by name. */
    private fun values(path: String): List<Pair<String, String>> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        return listOf("string", "item").flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { nodes.item(it) as Element }.map { element ->
                val name = element.getAttribute("name").ifEmpty { (element.parentNode as Element).getAttribute("name") }
                name to element.textContent.replace("\\'", "'")
            }
        }
    }

    private val en by lazy { values("src/main/res/values/strings.xml") }
    private val fr by lazy { values("src/main/res/values-fr/strings.xml") }

    private fun List<Pair<String, String>>.of(vararg names: String): List<String?> = names.map { toMap()[it] }

    @Test
    fun `polarity words read positive neutral negative`() {
        val keys = arrayOf("valence_lowlight", "valence_neutral", "valence_highlight")
        assertEquals(listOf("Negative", "Neutral", "Positive"), en.of(*keys))
        assertEquals(listOf("Négatif", "Neutre", "Positif"), fr.of(*keys))
    }

    @Test
    fun `the help line and the six firsts name them`() {
        val keys = arrayOf("valence_help_line_2", "achievements_ceremony_six_firsts_body")
        assertEquals(
            listOf(
                "Left to right: negative, neutral, positive.",
                "Small, medium and large; negative, neutral and positive.",
            ),
            en.of(*keys),
        )
        assertEquals(
            listOf(
                "De gauche à droite : négatif, neutre, positif.",
                "Petit, moyen et grand ; négatif, neutre et positif.",
            ),
            fr.of(*keys),
        )
    }

    @Test
    fun `no old polarity word survives`() {
        val old = listOf("Temps fort", "temps fort", "Creux", "creux", "Highlight", "highlight", "Lowlight", "lowlight")
        val survivors =
            (en.map { "values/${it.first}" to it.second } + fr.map { "values-fr/${it.first}" to it.second })
                .filter { (_, value) -> old.any { it in value } }
        assertEquals(emptyList<Pair<String, String>>(), survivors)
    }

    @Test
    fun `the stones keep their material words`() {
        val keys = arrayOf("path_spine_stone_small_lowlight", "path_spine_stone_large_highlight")
        assertEquals(listOf("Small lava stone", "Large gem"), en.of(*keys))
        assertEquals(listOf("Petite pierre de lave", "Grande gemme"), fr.of(*keys))
    }
}
