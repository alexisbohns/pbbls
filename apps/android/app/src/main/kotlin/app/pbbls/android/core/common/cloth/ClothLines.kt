package app.pbbls.android.core.common.cloth

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/*
 * The alphabet of thread: the centre line of every sign a name can hold, so that a name is sewn as one hand writes it.
 * A port of `packages/cloth/src/letters.ts`. Lengths are thousandths of the letters' size, y down from the line they
 * stand on. `letters.json` already holds the lines a hand put right.
 */

/** The lines of a text, from its left end: the points of each stroke, x then y. One point alone is a dot. */
class Lettered(
    val strokes: List<DoubleArray>,
    val width: Double,
)

/** [open] gives `letters.json`. It is read once, at the first text. */
class ClothLines(
    private val open: () -> InputStream,
) {
    @Serializable
    private class Sign(
        /** Width. */
        val w: Int,
        /** The sign whose lines come before its own. */
        val of: String? = null,
        /** How far to the right those are. */
        val by: Double = 0.0,
        /** Lines of x and y, apart by `;`. */
        val d: String = "",
    )

    @Serializable
    private class Letters(
        val signs: Map<String, Sign>,
    )

    private val signs: Map<String, Sign> by lazy {
        open().use { Json.decodeFromString<Letters>(it.readBytes().decodeToString()) }.signs
    }
    private val drawn = ConcurrentHashMap<String, List<DoubleArray>>()

    private fun linesOfSign(sign: String): List<DoubleArray> {
        drawn[sign]?.let { return it }
        val entry = signs.getValue(sign)
        val base =
            entry.of?.let { of ->
                linesOfSign(of).map { line -> DoubleArray(line.size) { if (it % 2 == 0) line[it] + entry.by else line[it] } }
            }
        val own =
            entry.d.split(";").filter { it.isNotEmpty() }.map { line ->
                val numbers = line.split(" ")
                DoubleArray(numbers.size / 2 * 2) { numbers[it].toDouble() }
            }
        val all = base.orEmpty() + own
        drawn[sign] = all
        return all
    }

    /**
     * The lines of [text], with [spacing] more between two signs. Null when a sign is missing: the text is then written
     * whole with a font, never half in thread.
     */
    fun of(
        text: String,
        spacing: Double,
    ): Lettered? {
        val strokes = mutableListOf<DoubleArray>()
        var width = 0.0
        var before: Int? = null
        // An accent may come apart from its letter: composed, the two are one sign.
        for (read in Normalizer.normalize(text, Normalizer.Form.NFC).codePoints().toArray()) {
            val character = String(Character.toChars(read))
            val sign = ClothAlphabetData.TWINS[character] ?: character
            val entry = signs[sign] ?: return null
            val code = sign.codePointAt(0)
            before?.let { width += spacing + ClothAlphabet.between(it, code) }
            val at = width
            for (line in linesOfSign(sign)) strokes += DoubleArray(line.size) { if (it % 2 == 0) line[it] + at else line[it] }
            width += entry.w
            before = code
        }
        return Lettered(strokes, width)
    }
}
