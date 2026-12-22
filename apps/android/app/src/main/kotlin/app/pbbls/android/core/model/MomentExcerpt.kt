package app.pbbls.android.core.model

/**
 * The short text a Path row shows for a moment's description: whitespace
 * collapsed, then cut on a word at [LIMIT] code points. Mirrors `private.excerpt`
 * in `20261214120000_pebble_skin.sql` and iOS `MomentExcerpt.make`: change all
 * three together.
 *
 * Counts code points, never `String.length` (UTF-16 units): a hundred 🪨 are 100
 * here and 200 there. Only six ASCII characters are whitespace; a no-break space
 * is text.
 */
object MomentExcerpt {
    const val LIMIT = 160
    private const val SPACE = 0x20

    // space, tab, line feed, carriage return, form feed, vertical tab; nothing else (no NBSP)
    private val WHITESPACE = setOf(0x20, 0x09, 0x0A, 0x0D, 0x0C, 0x0B)

    fun make(
        description: String?,
        limit: Int = LIMIT,
    ): String? {
        if (description == null || limit <= 0) return null
        val collapsed = ArrayList<Int>(description.length)
        var pendingSpace = false
        description.codePoints().forEach { cp ->
            if (cp in WHITESPACE) {
                pendingSpace = collapsed.isNotEmpty()
            } else {
                if (pendingSpace) collapsed.add(SPACE)
                pendingSpace = false
                collapsed.add(cp)
            }
        }
        if (collapsed.isEmpty()) return null
        if (collapsed.size <= limit) return string(collapsed)
        val head = collapsed.subList(0, limit + 1)
        val space = head.lastIndexOf(SPACE)
        // collapsed holds no run of spaces and never starts with one, so the cut needs no trim
        return if (space < 0) string(collapsed.subList(0, limit)) else string(head.subList(0, space))
    }

    private fun string(codePoints: List<Int>): String =
        StringBuilder(codePoints.size).apply { codePoints.forEach { appendCodePoint(it) } }.toString()
}
