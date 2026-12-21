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
}
