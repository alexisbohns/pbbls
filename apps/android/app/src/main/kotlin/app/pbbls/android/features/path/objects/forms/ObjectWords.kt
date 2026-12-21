package app.pbbls.android.features.path.objects.forms

import android.content.res.Resources
import app.pbbls.android.R
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import java.util.Locale

/** The words every model writes the same way. Port of iOS `ObjectWords`. */
object ObjectWords {
    /**
     * The title a model writes: the moment's name, trimmed; for an untitled moment its emotion's name; for a moment
     * with neither, "untitled", capitalised in [locale]. [ObjectSpeech] reads the same title.
     */
    fun title(
        snapshot: MomentObjectSnapshot,
        resources: Resources,
        locale: Locale,
    ): String =
        trimmedName(snapshot)
            ?: snapshot.emotion?.let { emotionName(it, resources) }
            ?: untitled(resources, locale)

    /** Whether the moment has a name of its own (not only whitespace). */
    fun isTitled(snapshot: MomentObjectSnapshot): Boolean = trimmedName(snapshot) != null

    /** The name, trimmed; null when it is blank. */
    fun trimmedName(snapshot: MomentObjectSnapshot): String? = snapshot.name?.trim()?.takeIf { it.isNotEmpty() }

    /** The emotion as the card reads it: its catalog name, else the database's. */
    internal fun emotionName(
        emotion: EmotionRef,
        resources: Resources,
    ): String = ReferenceStrings.resourceId(ReferenceType.EMOTION, emotion.slug)?.let(resources::getString) ?: emotion.name

    /** "Untitled" (the catalog's word, its first letter capitalised in [locale]). */
    internal fun untitled(
        resources: Resources,
        locale: Locale,
    ): String {
        val word = resources.getString(R.string.path_spine_untitled)
        if (word.isEmpty()) return word
        val first = word.offsetByCodePoints(0, 1)
        return word.substring(0, first).uppercase(locale) + word.substring(first)
    }

    /** The no-break space that binds the last two words of a title. */
    private const val NO_BREAK_SPACE = '\u00A0'

    private val RUNS_OF_SPACES = Regex(" {2,}")

    /** The last two words are bound when they are this short together (their space included). */
    private const val TAIL_LIMIT = 14

    /**
     * [title] as it is drawn when it may wrap: the last two words are bound with a no-break space when they are short
     * together ([TAIL_LIMIT] characters or fewer), so the line breaker never leaves a lone word on the last line, as Apple's
     * does ("Forest walk, all / of us", not "all of / us"). Runs of spaces are collapsed to one first. A title of fewer than three words, or whose last words
     * are long, is left alone. For the drawn text only: the spoken label keeps its plain spaces.
     */
    fun bindingTail(title: String): String {
        // A run of spaces is one: a double space before the last word would bind it alone, indented.
        val words = RUNS_OF_SPACES.replace(title, " ")
        val last = words.lastIndexOf(' ')
        if (last <= 0) return words
        val before = words.lastIndexOf(' ', last - 1)
        // Fewer than three words: nothing to rebalance.
        if (before < 0) return words
        if (words.length - before - 1 > TAIL_LIMIT) return words
        return words.substring(0, last) + NO_BREAK_SPACE + words.substring(last + 1)
    }
}
