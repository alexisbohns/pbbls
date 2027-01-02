package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothAlphabetData
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothNames
import java.text.Normalizer

/**
 * Names measured as the alphabet of thread has them, from the generated widths, and cut by iOS's `ClothLetters.sewn`.
 * A name the alphabet lacks a sign of is measured roughly, where a phone asks its font; emoji are told by their code
 * points, for the same reason.
 */
internal object AlphabetNames : ClothNames {
    private val widths: Map<Int, Int> =
        ClothAlphabetData.SIGNS
            .flatMap { (width, signs) -> signs.codePoints().toArray().map { it to width } }
            .toMap()
    private val left = places(ClothAlphabetData.LEFT)
    private val right = places(ClothAlphabetData.RIGHT)

    override fun sewn(
        name: String,
        size: Double,
        widest: Double,
    ): String {
        val kept = name.codePoints().toArray().filterNot { isColoured(it) || it == ZERO_WIDTH_JOINER || it == EMOJI_LOOK }
        val plain = String(kept.toIntArray(), 0, kept.size).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (width(plain, size) <= widest) return plain
        val letters = plain.codePoints().toArray()
        var count = letters.size - 1
        while (count > 0 && width(cut(letters, count), size) > widest) count--
        return cut(letters, count)
    }

    override fun width(
        text: String,
        size: Double,
    ): Double {
        val signs = Normalizer.normalize(text, Normalizer.Form.NFC).codePoints().toArray()
        if (signs.any { it !in widths }) return signs.size * (FALLBACK * size + ClothData.Lettering.SPACING)
        var thousandths = 0
        signs.forEachIndexed { i, sign ->
            thousandths += widths.getValue(sign)
            if (i > 0) thousandths += kerning(signs[i - 1], sign)
        }
        return thousandths * size / 1000 + maxOf(signs.size - 1, 0) * THREAD_SPACING
    }

    private fun cut(
        letters: IntArray,
        count: Int,
    ): String = String(letters, 0, count).trim() + "…"

    private fun isColoured(sign: Int): Boolean = sign >= 0x1F000 || sign in 0x2600..0x27BF

    private fun kerning(
        before: Int,
        sign: Int,
    ): Int {
        val row = left[before] ?: return 0
        val to = right[sign] ?: return 0
        val pairs = ClothAlphabetData.PAIRS[row]
        val at = (pairs.indices step 2).firstOrNull { pairs[it] == to } ?: return 0
        return pairs[at + 1]
    }

    private fun places(groups: List<String>): Map<Int, Int> =
        groups.flatMapIndexed { place, signs -> signs.codePoints().toArray().map { it to place } }.toMap()

    private const val FALLBACK = 0.55

    /** `ClothAlphabet.spacing`: the room thread adds between two letters, in points. */
    private const val THREAD_SPACING = 0.35
    private const val ZERO_WIDTH_JOINER = 0x200D
    private const val EMOJI_LOOK = 0xFE0F
}
