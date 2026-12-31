package app.pbbls.android.core.model

/** The sentence's questions, in the order they are asked (F17). */
enum class SentenceQuestion { DURATION, POLARITY, EMOTION, DOMAIN }

/**
 * What the sentence holds: the pebble half of a moment. Null is a question not answered; the pale "my day" and "neutral" on
 * screen are not answers until they are accepted.
 */
data class SentenceDraft(
    val intensity: Int? = null,
    val positiveness: Int? = null,
    /** The main emotion, then the second if any: [MAX_EMOTIONS] at most. */
    val emotionIds: List<String> = emptyList(),
    /** In the order tapped, [MAX_DOMAINS] at most, though an untouched older pebble may hold more. */
    val domainIds: List<String> = emptyList(),
    val collectionId: String? = null,
    /** People an older draft still holds: to add to the moment's, never the pebble's, and kept until they are written. */
    val pendingSoulIds: List<String> = emptyList(),
) {
    /** What `complete_pebble` needs: the four answers. */
    val isComplete: Boolean
        get() = intensity != null && positiveness != null && emotionIds.isNotEmpty() && domainIds.isNotEmpty()

    /** The two first answers together; null until both are given. */
    val valence: Valence? get() = Valence.orNull(positiveness, intensity)

    companion object {
        const val MAX_EMOTIONS = 2
        const val MAX_DOMAINS = 3
    }
}

/** Where a sentence reopens: the first question with no answer, else the last one. */
fun firstQuestion(draft: SentenceDraft): SentenceQuestion =
    when {
        draft.intensity == null -> SentenceQuestion.DURATION
        draft.positiveness == null -> SentenceQuestion.POLARITY
        draft.emotionIds.isEmpty() -> SentenceQuestion.EMOTION
        else -> SentenceQuestion.DOMAIN
    }
