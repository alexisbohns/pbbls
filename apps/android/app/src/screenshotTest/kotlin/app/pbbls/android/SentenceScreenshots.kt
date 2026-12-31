package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.firstQuestion
import app.pbbls.android.features.path.complete.CompleteFlowContent
import app.pbbls.android.features.path.complete.CompleteFlowUiState
import app.pbbls.android.features.path.sentence.EmotionList
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sentence.SentenceState
import app.pbbls.android.features.path.sentence.rememberSentenceLines
import app.pbbls.android.features.path.sentence.rememberSentenceWords
import com.android.tools.screenshot.PreviewTest

/**
 * The sentence (canvas page 6): its four questions, its two full lists, the search, and what is said when something is
 * missing or did not go. Render-to-view, as every preview here.
 */
private val slugs =
    (
        "family friends partner dating community health selfcare fitness hobbies spirituality identity work education tasks " +
            "money weather travel currentevents"
    ).split(" ")

private val domains =
    slugs.map {
        Domain("d-$it", it, it, "", strokes = listOf(GlyphStroke("M 20 120 Q 100 40 180 120", 10.0)), viewBox = "0 0 200 200")
    }

private fun withRows(hasRows: Boolean) =
    PreviewReferenceData(domains = if (hasRows) domains else emptyList(), souls = PebbleCardFixtures.soulsById.values.toList())

@Composable
private fun SentencePreview(
    draft: SentenceDraft = SentenceDraft(),
    question: SentenceQuestion = firstQuestion(draft),
    isListOpen: Boolean = false,
    name: String? = "Le canal",
    people: List<String> = emptyList(),
    @StringRes errorRes: Int? = null,
    isSending: Boolean = false,
    emotions: EmotionPaletteService = previewEmotions,
    hasDomains: Boolean = true,
) {
    val sentence = SentenceState(draft, question, isListOpen, if (isSending) SentencePhase.SENDING else SentencePhase.OPEN)
    val refs = withRows(hasDomains)
    PebblesTheme {
        CompositionLocalProvider(LocalReferenceDataService provides refs, LocalEmotionPaletteService provides emotions) {
            CompleteFlowContent(
                uiState =
                    CompleteFlowUiState(
                        sentence = sentence,
                        errorRes = errorRes,
                        momentPeople = people,
                        momentName = name,
                        isMomentLoaded = true,
                    ),
                model = SentenceModel(haptic = {}, initial = sentence),
                souls = refs.souls,
                palette = null,
                families = null,
                onBack = {},
                onClose = {},
                onComplete = {},
                onDone = {},
                hapticsOn = false,
            )
        }
    }
}

private val timed = SentenceDraft(intensity = 2, positiveness = 1)
private val felt = timed.copy(emotionIds = listOf("e-grateful", "e-happy"))
private val told = felt.copy(domainIds = listOf("d-friends", "d-travel"))

/** Canvas page 6: a phone, by day, at night, and at the largest text. */
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Preview(name = "fr night", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr", fontScale = 2f)
annotation class PreviewSentence

@PreviewTest
@PreviewSentence
@PreviewWideTall
@Composable
fun Sentence_Duration() {
    SentencePreview()
}

/** The answer above, faded; the pale one below. */
@PreviewTest
@PreviewSentence
@Composable
fun Sentence_Polarity() {
    SentencePreview(SentenceDraft(intensity = 2))
}

/** Come back to: its answer is given, and said so. */
@PreviewTest
@Preview(name = "en", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun Sentence_PolarityAnswered() {
    SentencePreview(timed, question = SentenceQuestion.POLARITY)
}

@PreviewTest
@PreviewSentence
@Composable
fun Sentence_EmotionOpen() {
    SentencePreview(timed)
}

/** Two picked: the hint is gone and the other cells rest. */
@PreviewTest
@PreviewSentence
@Composable
fun Sentence_EmotionTwo() {
    SentencePreview(felt, question = SentenceQuestion.EMOTION)
}

/** A hard moment proposes other words. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Composable
fun Sentence_EmotionHard() {
    SentencePreview(SentenceDraft(intensity = 3, positiveness = -1, emotionIds = listOf("e-sad")), question = SentenceQuestion.EMOTION)
}

@PreviewTest
@PreviewSentence
@Composable
fun Sentence_DomainOpen() {
    SentencePreview(felt)
}

@PreviewTest
@PreviewSentence
@PreviewWideTall
@Composable
fun Sentence_Domain() {
    SentencePreview(told, question = SentenceQuestion.DOMAIN, people = PebbleCardFixtures.soulsById.keys.take(2))
}

/** A small phone: the whole question or a scroll, never a cell cut short. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 320, heightDp = 568, locale = "fr")
@Composable
fun Sentence_DomainSmall() {
    SentencePreview(told, question = SentenceQuestion.DOMAIN)
}

/** The pebble was not made: why, and Try again; nothing answered is lost. */
@PreviewTest
@PreviewSentence
@Composable
fun Sentence_DomainFailed() {
    SentencePreview(told, question = SentenceQuestion.DOMAIN, errorRes = R.string.complete_partial_failure)
}

@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Composable
fun Sentence_DomainSending() {
    SentencePreview(told, question = SentenceQuestion.DOMAIN, isSending = true)
}

@PreviewTest
@PreviewSentence
@Composable
fun Sentence_EmotionList() {
    SentencePreview(timed.copy(emotionIds = listOf("e-happy")), question = SentenceQuestion.EMOTION, isListOpen = true)
}

@PreviewTest
@PreviewSentence
@Composable
fun Sentence_DomainList() {
    SentencePreview(told, question = SentenceQuestion.DOMAIN, isListOpen = true)
}

/** Offline since the app opened. */
@PreviewTest
@PreviewSentence
@Composable
fun Sentence_NoEmotions() {
    SentencePreview(timed, emotions = noPreviewEmotions, hasDomains = false)
}

@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Composable
fun Sentence_NoDomains() {
    SentencePreview(felt, hasDomains = false)
}

/** The search over the keyboard, "re" typed, then a word nobody has. */
@Composable
private fun SearchPreview(query: String) {
    PebblesTheme {
        CompositionLocalProvider(LocalReferenceDataService provides withRows(true), LocalEmotionPaletteService provides previewEmotions) {
            val words = rememberSentenceWords()
            val draft = timed.copy(emotionIds = listOf("e-happy"))
            val rows = previewEmotions.byEmotionId.values
            val isNight = LocalConfiguration.current.isNightModeActive
            Surface(Modifier.fillMaxSize()) {
                EmotionList(
                    line = rememberSentenceLines(draft, rows, domains, words, isNight)(SentenceQuestion.EMOTION),
                    name = "Le canal",
                    rows = rows,
                    draft = draft,
                    words = words,
                    isNight = isNight,
                    model = SentenceModel(haptic = {}, initial = SentenceState(draft, SentenceQuestion.EMOTION, isListOpen = true)),
                    initialQuery = query,
                )
            }
        }
    }
}

@PreviewTest
@PreviewSentence
@Composable
fun Sentence_Search() {
    SearchPreview("re")
}

@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Composable
fun Sentence_SearchNone() {
    SearchPreview("zzz")
}
