package app.pbbls.android.core.common.cloth

import java.text.Normalizer

/*
 * How wide a name is once sewn in thread, from the widths of `ClothAlphabetData`: `ClothAlphabet.swift` of the iPhone.
 * No file is read, so the first frame can measure names. The lines themselves are [ClothLines]'s.
 */
object ClothAlphabet {
    private val widths: Map<Int, Int> by lazy {
        buildMap { for ((width, signs) in ClothAlphabetData.SIGNS) signs.codePoints().forEach { put(it, width) } }
    }
    private val left: Map<Int, Int> by lazy { places(ClothAlphabetData.LEFT) }
    private val right: Map<Int, Int> by lazy { places(ClothAlphabetData.RIGHT) }
    private val pairs: List<Map<Int, Int>> by lazy {
        ClothAlphabetData.PAIRS.map { row -> (row.indices step 2).associate { row[it] to row[it + 1] } }
    }

    private fun places(groups: List<String>): Map<Int, Int> =
        buildMap { groups.forEachIndexed { place, signs -> signs.codePoints().forEach { put(it, place) } } }

    /** How much farther than their widths two signs stand from each other, each a code point. */
    internal fun between(
        first: Int,
        second: Int,
    ): Int {
        val a = left[first]
        val b = right[second]
        return if (a == null || b == null) 0 else pairs[a][b] ?: 0
    }

    /**
     * The width of [text] in letters of [size] points, or null when the alphabet lacks one of its signs: it is then
     * written whole with the font.
     */
    fun width(
        text: String,
        size: Double,
    ): Double? {
        var thousandths = 0
        var gaps = -1
        var before: Int? = null
        // An accent may come apart from its letter: composed, the two are one sign.
        for (sign in Normalizer.normalize(text, Normalizer.Form.NFC).codePoints().toArray()) {
            thousandths += widths[sign] ?: return null
            before?.let { thousandths += between(it, sign) }
            gaps++
            before = sign
        }
        return thousandths * size / 1000 + maxOf(gaps, 0) * ClothData.Name.SPACING
    }
}
