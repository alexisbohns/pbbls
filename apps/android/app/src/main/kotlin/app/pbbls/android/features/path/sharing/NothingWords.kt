package app.pbbls.android.features.path.sharing

import android.content.res.Resources
import app.pbbls.android.R

/** Why the button waits when nobody would see anything (F10). Rules of `apps/web/lib/sharing/nothing-words.ts`. */
sealed interface NothingWords {
    data class UnheardOne(
        val name: String,
    ) : NothingWords

    data object Unheard : NothingWords

    /** No name and no words. */
    data object Empty : NothingWords

    /** As [Empty], with a photo that stays private. */
    data object EmptyPhoto : NothingWords
}

/** Null when there is something to show. A voice comes first: it is what the person expects to be shared. */
fun nothingWords(
    choice: SharingChoiceState,
    words: SaveWords,
): NothingWords? =
    when {
        !choice.showsNothing -> null
        choice.hasVoice && words is SaveWords.One -> NothingWords.UnheardOne(words.name)
        choice.hasVoice -> NothingWords.Unheard
        choice.hasPhoto -> NothingWords.EmptyPhoto
        else -> NothingWords.Empty
    }

/** The one person who will see the name and the date of a voice, and not the voice; null when that is not the case. */
fun voiceSeenBy(
    choice: SharingChoiceState,
    words: SaveWords,
    nameOnly: Boolean,
): String? = (words as? SaveWords.One)?.name.takeIf { choice.hasVoice && nameOnly && !choice.hasPhoto }

internal fun NothingWords.text(resources: Resources): String =
    when (this) {
        is NothingWords.UnheardOne -> resources.getString(R.string.sharing_unheard_one, name)
        NothingWords.Unheard -> resources.getString(R.string.sharing_unheard)
        NothingWords.Empty -> resources.getString(R.string.sharing_shows_nothing)
        NothingWords.EmptyPhoto -> resources.getString(R.string.sharing_shows_nothing_photo)
    }
