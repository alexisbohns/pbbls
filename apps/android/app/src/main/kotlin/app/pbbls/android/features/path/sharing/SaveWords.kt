package app.pbbls.android.features.path.sharing

import android.content.res.Resources
import app.pbbls.android.R
import app.pbbls.android.core.model.MomentAudience

/** Who the button names (F8). Rules of `apps/web/lib/sharing/save-words.ts`. */
sealed interface SaveWords {
    data object Me : SaveWords

    data object Connections : SaveWords

    data object Public : SaveWords

    data class One(
        val name: String,
    ) : SaveWords

    data class Two(
        val first: String,
        val second: String,
    ) : SaveWords

    data class Many(
        val count: Int,
    ) : SaveWords
}

/** [names] may hold fewer than the people picked, while they are unknown: they are then counted, never guessed. */
fun saveWords(
    pick: Pick,
    names: List<String>,
): SaveWords {
    val count = pick.connectionIds.size
    return when {
        pick.isMe -> SaveWords.Me
        pick.level == MomentAudience.CONNECTIONS -> SaveWords.Connections
        pick.level == MomentAudience.PUBLIC -> SaveWords.Public
        count == 1 && names.size == 1 -> SaveWords.One(names[0])
        count == 2 && names.size == 2 -> SaveWords.Two(names[0], names[1])
        else -> SaveWords.Many(count)
    }
}

/** What the button does: keep a new moment, or show one already kept. */
enum class SaveVerb { KEEP, SHOW }

/** @property idle there is nothing to do yet, so the button cannot be pressed. */
data class ButtonWords(
    val verb: SaveVerb,
    val idle: Boolean,
)

/**
 * Which of the two sets of words the button reads. A moment already kept and left at Me has nothing to show; taken back
 * to Me, it is kept for you.
 */
fun buttonWords(
    verb: SaveVerb,
    words: SaveWords,
    changed: Boolean,
): ButtonWords =
    when {
        verb == SaveVerb.KEEP || words != SaveWords.Me -> ButtonWords(verb, idle = false)
        changed -> ButtonWords(SaveVerb.KEEP, idle = false)
        else -> ButtonWords(verb, idle = true)
    }

/** The button's label. */
internal fun SaveWords.text(
    resources: Resources,
    verb: SaveVerb,
): String {
    val keeps = verb == SaveVerb.KEEP
    return when (this) {
        SaveWords.Me -> resources.getString(if (keeps) R.string.sharing_keep_me else R.string.sharing_show_me)
        SaveWords.Connections ->
            resources.getString(if (keeps) R.string.sharing_keep_connections else R.string.sharing_show_connections)
        SaveWords.Public -> resources.getString(if (keeps) R.string.sharing_keep_public else R.string.sharing_show_public)
        is SaveWords.One -> resources.getString(if (keeps) R.string.sharing_keep_one else R.string.sharing_show_one, name)
        is SaveWords.Two ->
            resources.getString(if (keeps) R.string.sharing_keep_two else R.string.sharing_show_two, first, second)
        is SaveWords.Many ->
            resources.getQuantityString(if (keeps) R.plurals.sharing_keep_many else R.plurals.sharing_show_many, count, count)
    }
}

/** The moment is kept and its sharing was refused: who does not see it yet. Me when nobody picked is still connected. */
internal fun SaveWords.notYetText(resources: Resources): String =
    when (this) {
        SaveWords.Me -> resources.getString(R.string.sharing_stays_with_you)
        SaveWords.Connections -> resources.getString(R.string.sharing_kept_connections)
        SaveWords.Public -> resources.getString(R.string.sharing_kept_public)
        is SaveWords.One -> resources.getString(R.string.sharing_kept_one, name)
        is SaveWords.Two -> resources.getString(R.string.sharing_kept_two, first, second)
        is SaveWords.Many -> resources.getQuantityString(R.plurals.sharing_kept_many, count, count)
    }
