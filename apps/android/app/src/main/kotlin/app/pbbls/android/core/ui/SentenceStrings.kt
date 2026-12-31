package app.pbbls.android.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.pbbls.android.R
import app.pbbls.android.core.model.DomainGroup
import app.pbbls.android.core.model.SentenceQuestion

/**
 * The words of the sentence that makes a pebble (F27): a stem and its answer, two strings never joined in code. An emotion
 * and a domain have a form of their own there ("de la joie", "my work"), beside their names in [ReferenceStrings].
 */
object SentenceStrings {
    private val emotionForms: Map<String, Int> =
        mapOf(
            "joyful" to R.string.sentence_emotion_joyful,
            "happy" to R.string.sentence_emotion_happy,
            "amused" to R.string.sentence_emotion_amused,
            "amazed" to R.string.sentence_emotion_amazed,
            "excited" to R.string.sentence_emotion_excited,
            "passionate" to R.string.sentence_emotion_passionate,
            "proud" to R.string.sentence_emotion_proud,
            "confident" to R.string.sentence_emotion_confident,
            "brave" to R.string.sentence_emotion_brave,
            "grateful" to R.string.sentence_emotion_grateful,
            "calm" to R.string.sentence_emotion_calm,
            "peaceful" to R.string.sentence_emotion_peaceful,
            "surprised" to R.string.sentence_emotion_surprised,
            "hopeful" to R.string.sentence_emotion_hopeful,
            "relieved" to R.string.sentence_emotion_relieved,
            "satisfied" to R.string.sentence_emotion_satisfied,
            "content" to R.string.sentence_emotion_content,
            "worried" to R.string.sentence_emotion_worried,
            "scared" to R.string.sentence_emotion_scared,
            "stressed" to R.string.sentence_emotion_stressed,
            "anxious" to R.string.sentence_emotion_anxious,
            "overwhelmed" to R.string.sentence_emotion_overwhelmed,
            "angry" to R.string.sentence_emotion_angry,
            "frustrated" to R.string.sentence_emotion_frustrated,
            "annoyed" to R.string.sentence_emotion_annoyed,
            "irritated" to R.string.sentence_emotion_irritated,
            "jealous" to R.string.sentence_emotion_jealous,
            "disgusted" to R.string.sentence_emotion_disgusted,
            "ashamed" to R.string.sentence_emotion_ashamed,
            "guilty" to R.string.sentence_emotion_guilty,
            "embarrassed" to R.string.sentence_emotion_embarrassed,
            "indifferent" to R.string.sentence_emotion_indifferent,
            "sad" to R.string.sentence_emotion_sad,
            "lonely" to R.string.sentence_emotion_lonely,
            "disappointed" to R.string.sentence_emotion_disappointed,
            "discouraged" to R.string.sentence_emotion_discouraged,
            "drained" to R.string.sentence_emotion_drained,
            "hopeless" to R.string.sentence_emotion_hopeless,
        )

    private val domainForms: Map<String, Int> =
        mapOf(
            "friends" to R.string.sentence_domain_friends,
            "family" to R.string.sentence_domain_family,
            "partner" to R.string.sentence_domain_partner,
            "dating" to R.string.sentence_domain_dating,
            "community" to R.string.sentence_domain_community,
            "health" to R.string.sentence_domain_health,
            "selfcare" to R.string.sentence_domain_selfcare,
            "fitness" to R.string.sentence_domain_fitness,
            "identity" to R.string.sentence_domain_identity,
            "spirituality" to R.string.sentence_domain_spirituality,
            "work" to R.string.sentence_domain_work,
            "hobbies" to R.string.sentence_domain_hobbies,
            "education" to R.string.sentence_domain_education,
            "tasks" to R.string.sentence_domain_tasks,
            "money" to R.string.sentence_domain_money,
            "travel" to R.string.sentence_domain_travel,
            "weather" to R.string.sentence_domain_weather,
            "currentevents" to R.string.sentence_domain_currentevents,
        )

    /** The form of [slug], or null for one this build does not know and for a family, which the sentence never says. */
    @StringRes
    internal fun formResourceId(
        type: ReferenceType,
        slug: String,
    ): Int? =
        when (type) {
            ReferenceType.EMOTION -> emotionForms[slug]
            ReferenceType.DOMAIN -> domainForms[slug]
            ReferenceType.EMOTION_CATEGORY -> null
        }

    /** What the sentence says for [slug]; one added on the server since this build shows its database name alone. */
    @Composable
    fun form(
        type: ReferenceType,
        slug: String,
        fallbackDbName: String,
    ): String = formResourceId(type, slug)?.let { stringResource(it) } ?: fallbackDbName

    @StringRes
    fun stem(question: SentenceQuestion): Int =
        when (question) {
            SentenceQuestion.DURATION -> R.string.sentence_stem_duration
            SentenceQuestion.POLARITY -> R.string.sentence_stem_polarity
            SentenceQuestion.EMOTION -> R.string.sentence_stem_emotion
            SentenceQuestion.DOMAIN -> R.string.sentence_stem_domain
        }

    /** The stem of a question with no answer to show, whole on its own; null for the first two, which always have one. */
    @StringRes
    fun openStem(question: SentenceQuestion): Int? =
        when (question) {
            SentenceQuestion.DURATION, SentenceQuestion.POLARITY -> null
            SentenceQuestion.EMOTION -> R.string.sentence_stem_open_emotion
            SentenceQuestion.DOMAIN -> R.string.sentence_stem_open_domain
        }

    @StringRes
    fun duration(intensity: Int): Int =
        when (intensity) {
            1 -> R.string.sentence_duration_day
            2 -> R.string.sentence_duration_week
            else -> R.string.sentence_duration_month
        }

    @StringRes
    fun polarity(positiveness: Int): Int =
        when (positiveness) {
            -1 -> R.string.sentence_polarity_negative
            0 -> R.string.sentence_polarity_neutral
            else -> R.string.sentence_polarity_positive
        }

    @StringRes
    fun group(group: DomainGroup): Int =
        when (group) {
            DomainGroup.PEOPLE -> R.string.sentence_group_people
            DomainGroup.ME -> R.string.sentence_group_me
            DomainGroup.DAYS -> R.string.sentence_group_days
            DomainGroup.WORLD -> R.string.sentence_group_world
        }
}
