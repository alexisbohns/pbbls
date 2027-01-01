package app.pbbls.android.features.path.sentence

import android.content.res.Resources
import android.icu.text.ListFormatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.pbbls.android.core.designsystem.PageTypography
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionWithPalette
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.core.ui.SentenceStrings
import java.util.Locale

/**
 * The words of the reference rows, by slug: the short name in a cell, the form in the sentence (F27). One added on the server
 * since this build shows its database name.
 */
internal class SentenceWords(
    private val resources: Resources,
    val locale: Locale,
) {
    fun emotionName(row: EmotionWithPalette): String = name(ReferenceType.EMOTION, row.slug, row.name)

    fun familyName(row: EmotionWithPalette): String = name(ReferenceType.EMOTION_CATEGORY, row.categorySlug, row.categoryName)

    fun domainName(row: Domain): String = name(ReferenceType.DOMAIN, row.slug, row.name)

    fun domainLabel(row: Domain): String = ReferenceStrings.domainLabelResourceId(row.slug)?.let(resources::getString) ?: row.label

    fun domainsForm(rows: List<Domain>): String =
        ListFormatter.getInstance(locale).format(rows.map { form(ReferenceType.DOMAIN, it.slug, domainName(it)) })

    /** The emotions' forms with the words between them, which are nobody's: a null row. */
    fun emotionsForm(rows: List<EmotionWithPalette>): List<Pair<String, EmotionWithPalette?>> {
        // Marks and not the forms, so that each is found again whatever it says.
        val marks = rows.indices.map { (FIRST_MARK + it).toString() }
        val parts = mutableListOf<Pair<String, EmotionWithPalette?>>()
        val between = StringBuilder()

        fun close() {
            if (between.isNotEmpty()) parts += between.toString() to null
            between.clear()
        }
        ListFormatter.getInstance(locale).format(marks).forEach { char ->
            val row = rows.getOrNull(char - FIRST_MARK)
            if (row == null) {
                between.append(char)
            } else {
                close()
                parts += form(ReferenceType.EMOTION, row.slug, emotionName(row)) to row
            }
        }
        close()
        return parts
    }

    private fun name(
        type: ReferenceType,
        slug: String,
        dbName: String,
    ): String = ReferenceStrings.resourceId(type, slug)?.let(resources::getString) ?: dbName

    private fun form(
        type: ReferenceType,
        slug: String,
        name: String,
    ): String = SentenceStrings.formResourceId(type, slug)?.let(resources::getString) ?: name

    private companion object {
        /** Of the range Unicode leaves to private use: no list format holds it. */
        const val FIRST_MARK = '\uE000'
    }
}

@Composable
internal fun rememberSentenceWords(): SentenceWords {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(resources, locale) { SentenceWords(resources, locale) }
}

/** One question with its answer under it: two strings on two lines, never joined (F27). */
internal data class SentenceLine(
    val stem: String,
    val answer: AnnotatedString?,
)

/** The sentence's lines for [draft], question by question. */
@Composable
internal fun rememberSentenceLines(
    draft: SentenceDraft,
    emotions: Collection<EmotionWithPalette>,
    domains: List<Domain>,
    words: SentenceWords,
    isNight: Boolean,
): (SentenceQuestion) -> SentenceLine {
    val resources = LocalResources.current
    val pale = MaterialTheme.colorScheme.onSurfaceVariant
    val domainInk = MaterialTheme.colorScheme.primary
    return remember(draft, emotions, domains, words, isNight, resources, pale, domainInk) {
        val answers =
            SentenceQuestion.entries.associateWith { question ->
                when (question) {
                    SentenceQuestion.DURATION ->
                        word(resources.getString(SentenceStrings.duration(draft.shownIntensity)), pale.takeIf { draft.intensity == null })
                    SentenceQuestion.POLARITY ->
                        word(
                            resources.getString(SentenceStrings.polarity(draft.shownPositiveness)),
                            pale.takeIf {
                                draft.positiveness ==
                                    null
                            },
                        )
                    SentenceQuestion.EMOTION -> emotionWords(words.emotionsForm(emotions.picked(draft.emotionIds) { it.id }), isNight)
                    SentenceQuestion.DOMAIN ->
                        domains.picked(draft.domainIds) { it.id }.takeIf { it.isNotEmpty() }?.let { rows ->
                            buildAnnotatedString {
                                withStyle(PageTypography.sentenceAnswer.copy(color = domainInk)) { append(words.domainsForm(rows)) }
                            }
                        }
                }
            }
        val lines =
            answers.mapValues { (question, answer) ->
                SentenceLine(resources.getString(if (answer == null) openStem(question) else SentenceStrings.stem(question)), answer)
            }
        lines::getValue
    }
}

/** What the first two questions show before they are answered (F18). */
internal val SentenceDraft.shownIntensity: Int get() = intensity ?: 1
internal val SentenceDraft.shownPositiveness: Int get() = positiveness ?: 0

/** The rows of these ids, in the order they were picked. One that is not loaded leaves nothing. */
internal fun <T> Collection<T>.picked(
    ids: List<String>,
    idOf: (T) -> String,
): List<T> = ids.mapNotNull { id -> firstOrNull { idOf(it) == id } }

/** Also while an answer's words are not loaded: never a stem with nothing after it. */
private fun openStem(question: SentenceQuestion): Int = SentenceStrings.openStem(question) ?: SentenceStrings.stem(question)

private fun word(
    text: String,
    pale: Color?,
): AnnotatedString =
    buildAnnotatedString {
        withStyle(if (pale == null) PageTypography.sentenceAnswer else PageTypography.sentenceProposal.copy(color = pale)) { append(text) }
    }

private fun emotionWords(
    parts: List<Pair<String, EmotionWithPalette?>>,
    isNight: Boolean,
): AnnotatedString? =
    parts.takeIf { it.isNotEmpty() }?.let {
        buildAnnotatedString {
            it.forEach { (text, row) ->
                if (row == null) {
                    append(text)
                } else {
                    withStyle(PageTypography.sentenceAnswer.copy(color = EmotionInk(row.palette, isNight).word)) { append(text) }
                }
            }
        }
    }
