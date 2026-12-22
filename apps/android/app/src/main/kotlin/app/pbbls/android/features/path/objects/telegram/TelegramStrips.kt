package app.pbbls.android.features.path.objects.telegram

import java.text.BreakIterator
import java.util.Locale

/**
 * The telegram's message (port of iOS `TelegramStrips`): the title, then the start of the note, in capitals, "STOP" at each
 * sentence's end, pasted on the form as strips of tape. Pure, so the tests pin the words and the breaks with a measure of their
 * own; the drawing measures with the strip's own text style, remembered on what it reads.
 *
 * Text is cut in grapheme clusters through `java.text.BreakIterator` (extended grapheme clusters on JDK 21 and on ART), never
 * by `Char`: an emoji family, a flag or a letter with its accent is one unit.
 */
object TelegramStrips {
    /** The marks that end a sentence: a run of them becomes " STOP". */
    private val enders = setOf(".", "!", "?", "…", "؟")

    /** Closing marks that may follow a sentence's end before the space ("oui.»"). */
    private val closers = setOf("\"", "'", "»", "”", "’", ")", "]")
    const val STOP = "STOP"
    const val ELLIPSIS = "…"

    /**
     * Each strip's width in object units (`u = form width / 100`), its tape's padding included: lines 3 and 4 are shorter,
     * leaving the postmark its corner. A line of text takes a strip's width less [TAPE_PADDING] either side.
     */
    val stripWidths: List<Float> = listOf(84f, 84f, 58f, 58f)

    /** The tape's padding either side of the words, in object units. */
    const val TAPE_PADDING = 1.8f

    /**
     * "IL A DIT OUI STOP RENDEZ-VOUS DIMANCHE STOP ÇA STOP STOP": the name, then STOP, then the excerpt. A run of `.`, `!`, `?`
     * or `…` that ends a sentence (followed by a space or the end, closing quotes aside) becomes " STOP"; one inside a word
     * ("3.5", "U.S", "(etc.),") is kept, with the closing marks after it ("U.S.'s", "(ETC.), OK"). An excerpt the database cut
     * mid-sentence takes no trailing STOP. Uppercased with [locale] (a script without case is left as it is), whitespace
     * collapsed; empty when there is nothing to say.
     */
    fun message(
        name: String?,
        excerpt: String?,
        locale: Locale,
    ): String {
        val parts = mutableListOf<String>()
        stopped(name)?.let { parts += if (it.endsWithStop) it.text else "${it.text} $STOP" }
        stopped(excerpt)?.let { parts += it.text }
        return parts.joinToString(" ").uppercase(locale)
    }

    private class Stopped(
        val text: String,
        val endsWithStop: Boolean,
    )

    /** `text` with its sentence ends as STOP and its whitespace collapsed; null for nothing. */
    private fun stopped(text: String?): Stopped? {
        if (text == null) return null
        val characters = graphemes(text)
        val out = StringBuilder()
        var index = 0
        var endsWithStop = false
        while (index < characters.size) {
            val character = characters[index]
            if (character !in enders) {
                out.append(character)
                if (!isWhitespace(character)) endsWithStop = false
                index += 1
                continue
            }
            var end = index
            while (end < characters.size && characters[end] in enders) end += 1
            var after = end
            while (after < characters.size && characters[after] in closers) after += 1
            val atSentenceEnd = after == characters.size || isWhitespace(characters[after])
            if (atSentenceEnd) {
                for (i in end until after) out.append(characters[i])
                out.append(' ').append(STOP).append(' ')
                endsWithStop = true
                index = after
            } else {
                // Inside a sentence: keep the marks; what follows them (a closer, an apostrophe) is read next.
                for (i in index until end) out.append(characters[i])
                endsWithStop = false
                index = end
            }
        }
        val collapsed = words(graphemes(out.toString())).joinToString(" ")
        return if (collapsed.isEmpty()) null else Stopped(collapsed, endsWithStop)
    }

    /**
     * The message cut into strips, one per entry of [widths]: greedy on words; a word wider than a whole strip is broken between
     * grapheme clusters (an emoji is never split). When the message does not fit, the last strip ends with "…" and still fits
     * its width.
     */
    fun lines(
        message: String,
        widths: List<Float>,
        measure: (String) -> Float,
    ): List<String> {
        if (widths.isEmpty()) return emptyList()
        val words = ArrayDeque(splitOnSpaces(graphemes(message)))
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        for (width in widths) {
            if (words.isEmpty()) break
            var line = ""
            while (words.isNotEmpty()) {
                val word = words.first()
                val candidate = if (line.isEmpty()) word.joinToString("") else "$line ${word.joinToString("")}"
                if (measure(candidate) <= width) {
                    line = candidate
                    words.removeFirst()
                } else if (line.isEmpty()) {
                    val headSize = headSize(word, width, measure)
                    line = word.subList(0, headSize).joinToString("")
                    // A single grapheme wider than the strip leaves no rest: the word is done, no empty strip.
                    if (headSize >= word.size) words.removeFirst() else words[0] = word.subList(headSize, word.size)
                    break
                } else {
                    break
                }
            }
            lines += line
        }
        if (words.isNotEmpty()) {
            lines[lines.lastIndex] = ellipsised(lines.last(), widths.last(), measure)
        }
        return lines
    }

    /** How many graphemes of [word] fit [width], at least one. */
    private fun headSize(
        word: List<String>,
        width: Float,
        measure: (String) -> Float,
    ): Int {
        val head = StringBuilder()
        var count = 0
        for (grapheme in word) {
            val next = head.toString() + grapheme
            if (count > 0 && measure(next) > width) break
            head.append(grapheme)
            count += 1
        }
        return count
    }

    /** [line] shortened until it fits [width] with "…" after it: whole words first while more than one is left, then graphemes. */
    private fun ellipsised(
        line: String,
        width: Float,
        measure: (String) -> Float,
    ): String {
        var kept = graphemes(line)
        while (kept.isNotEmpty() && measure(kept.joinToString("") + ELLIPSIS) > width) {
            val space = kept.lastIndexOf(" ")
            kept = if (space >= 0) kept.subList(0, space) else kept.subList(0, kept.size - 1)
        }
        return kept.joinToString("") + ELLIPSIS
    }

    /** The words box: the excerpt's whitespace-separated words. */
    fun wordCount(excerpt: String?): Int = if (excerpt == null) 0 else words(graphemes(excerpt)).size

    /** The whitespace-separated words of [characters], empty runs dropped. */
    private fun words(characters: List<String>): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (character in characters) {
            if (isWhitespace(character)) {
                if (current.isNotEmpty()) out += current.toString()
                current.clear()
            } else {
                current.append(character)
            }
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    /** [characters] split on a lone " " grapheme, empty runs dropped; each word is its graphemes. */
    private fun splitOnSpaces(characters: List<String>): List<List<String>> {
        val out = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        for (character in characters) {
            if (character == " ") {
                if (current.isNotEmpty()) out += current
                current = mutableListOf()
            } else {
                current += character
            }
        }
        if (current.isNotEmpty()) out += current
        return out
    }

    /** Unicode White_Space, read on a grapheme's first scalar as Swift's `Character.isWhitespace` does. */
    private fun isWhitespace(grapheme: String): Boolean {
        val scalar = grapheme.codePointAt(0)
        return scalar in 0x09..0x0D || scalar == 0x20 || scalar == 0x85 || Character.isSpaceChar(scalar)
    }

    /** The extended grapheme clusters of [text]. */
    private fun graphemes(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT)
        breaks.setText(text)
        val out = ArrayList<String>(text.length)
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            out += text.substring(start, end)
            start = end
            end = breaks.next()
        }
        return out
    }
}
