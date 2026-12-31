package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.model.PebbleEdit
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.DiscardDialog
import app.pbbls.android.features.path.EditMomentContent
import app.pbbls.android.features.path.EditMomentUiState
import app.pbbls.android.features.path.EditPebbleActions
import app.pbbls.android.features.path.EditPebbleContent
import app.pbbls.android.features.path.EditPebbleUiState
import app.pbbls.android.features.path.PhotoAskedAgainDialog
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sentence.SentenceState
import app.pbbls.android.features.path.sharing.PhotoAnswer
import com.android.tools.screenshot.PreviewTest
import java.time.OffsetDateTime

/**
 * Previews for the two edit screens (#542, #1048 R5): Edit pebble's written sentence, the sentence over it, what is said when
 * a save fails or a change would be lost; and Edit moment with and without content.
 */
private val stored =
    PebbleEdit(
        SentenceDraft(
            intensity = 2,
            positiveness = 1,
            emotionIds = listOf("e-grateful", "e-happy"),
            domainIds = listOf("d-friends", "d-travel"),
        ),
        collectionIds = listOf("c-wins"),
    )

/** What an older build or the web may have stored: four domains, two collections. */
private val rich =
    PebbleEdit(
        stored.sentence.copy(intensity = 3, positiveness = -1, domainIds = listOf("d-friends", "d-travel", "d-work", "d-health")),
        collectionIds = listOf("c-wins", "c-walks"),
    )

private val editRefs =
    PreviewReferenceData(
        domains = listOf("friends", "travel", "work", "health").map { Domain("d-$it", it, it, "") },
        souls = PebbleCardFixtures.soulsById.values.toList(),
        collections = listOf(PebbleCollection("c-wins", "Petites victoires"), PebbleCollection("c-walks", "Balades")),
    )

@Composable
private fun EditPebblePreview(
    edit: PebbleEdit = stored,
    openedAt: SentenceQuestion? = null,
    question: SentenceQuestion = openedAt ?: SentenceQuestion.DOMAIN,
    @StringRes saveErrorRes: Int? = null,
    asksToLeave: Boolean = false,
    isSaving: Boolean = false,
    isGone: Boolean = false,
    isUnsure: Boolean = false,
) {
    val sentence = SentenceState(edit.sentence, question, phase = if (isSaving) SentencePhase.SENDING else SentencePhase.OPEN)
    PebblesTheme {
        CompositionLocalProvider(LocalReferenceDataService provides editRefs, LocalEmotionPaletteService provides previewEmotions) {
            EditPebbleContent(
                uiState =
                    EditPebbleUiState.Content(
                        sentence = sentence,
                        collectionIds = edit.collectionIds,
                        possible = if (isUnsure) listOf(stored, edit) else listOf(stored),
                        glyph = MomentPreviewFixtures.pebbleGlyph(),
                        pebbleId = "preview",
                        momentName = "Le canal",
                        isSentenceOpen = openedAt != null,
                        openedAt = openedAt ?: SentenceQuestion.DURATION,
                        saveErrorRes = saveErrorRes,
                        asksToLeave = asksToLeave,
                        isGone = isGone,
                    ),
                model = SentenceModel(haptic = {}, initial = sentence),
                families = listOf("joy"),
                actions = EditPebbleActions(),
            )
        }
    }
}

/** Nothing changed yet: Save waits. */
@PreviewTest
@PreviewSentence
@PreviewWideTall
@Composable
fun EditPebble_Content() {
    EditPebblePreview()
}

/** The largest stone, four domains and two collections: they are all said, and Save is live. */
@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_Rich() {
    EditPebblePreview(rich)
}

@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_Error() {
    EditPebblePreview(rich, saveErrorRes = R.string.moment_save_error_generic)
}

/** The sentence over the page, at the question pressed: nothing above it, and no cross. */
@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_Question() {
    EditPebblePreview(openedAt = SentenceQuestion.EMOTION)
}

/** The last question ends on Save, whose failure it says too. */
@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_LastQuestion() {
    EditPebblePreview(
        rich,
        openedAt = SentenceQuestion.EMOTION,
        question = SentenceQuestion.DOMAIN,
        saveErrorRes = R.string.moment_save_error_generic,
    )
}

@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_Discard() {
    EditPebblePreview(rich, asksToLeave = true)
}

/** A save got no answer: that nothing will be saved is not known, so it is not said. */
@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_DiscardUnsure() {
    EditPebblePreview(rich, saveErrorRes = R.string.moment_save_error_generic, asksToLeave = true, isUnsure = true)
}

/** Deleted on another device: said without a retry, and nothing can be saved. */
@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_Gone() {
    EditPebblePreview(rich, saveErrorRes = R.string.pebble_error_gone, isGone = true)
}

@PreviewTest
@PreviewSentence
@Composable
fun EditPebble_GoneAtTheLastQuestion() {
    EditPebblePreview(
        rich,
        openedAt = SentenceQuestion.EMOTION,
        question = SentenceQuestion.DOMAIN,
        saveErrorRes = R.string.pebble_error_gone,
        isGone = true,
    )
}

private val momentDraft =
    PebbleDraft(
        happenedAt = OffsetDateTime.parse("2026-07-08T14:23:00Z"),
        name = "Shipped the Android edit flow",
        description = "Prefilled from the loaded moment.",
    )

/** Edit moment (R5): when, name, description, and the photo and voice sections only. */
@PreviewTest
@Preview(showBackground = true)
@PreviewFrench
@Composable
fun EditMoment_Content() {
    PebblesTheme {
        EditMomentContent(
            uiState = EditMomentUiState.Content(draft = momentDraft, offersVoice = true),
            onDraftChange = {},
            onCancel = {},
            onSave = {},
            onRetry = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** A moment that has its voice, which shows even where none can be recorded. */
@PreviewTest
@Preview(showBackground = true)
@Preview(name = "dark", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun EditMoment_Voice() {
    PebblesTheme {
        EditMomentContent(
            uiState =
                EditMomentUiState.Content(
                    draft = momentDraft,
                    voice = FormVoice.Existing(VoiceNote("preview-voice", "user/preview-voice/voice.m4a", 42_000)),
                ),
            onDraftChange = {},
            onCancel = {},
            onSave = {},
            onRetry = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** A new photo on a moment Léa and Tom see: who they are, then the photo. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1900, locale = "fr", fontScale = 2f)
@Composable
fun EditMoment_NewPhotoQuestion() {
    PebblesTheme {
        EditMomentContent(
            uiState =
                EditMomentUiState.Content(
                    draft = momentDraft,
                    snap =
                        FormSnap.Pending(
                            AttachedSnap(id = "snap-new", localThumb = ByteArray(0), state = AttachedSnap.UploadState.UPLOADED),
                        ),
                    audience = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea", "c-tom")),
                    connections =
                        listOf(
                            Connection("c-lea", "2026-10-01T00:00:00Z", ConnectionPeer(displayName = "Léa")),
                            Connection("c-tom", "2026-10-02T00:00:00Z", ConnectionPeer(displayName = "Tom")),
                        ),
                    photoAnswer = PhotoAnswer(usual = PhotoAnswer.Usual.Known(null)),
                ),
            onDraftChange = {},
            onCancel = {},
            onSave = {},
            onRetry = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The moment has more people by the time it is saved. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 500, locale = "fr")
@Composable
fun EditMoment_PhotoAskedAgain() {
    PebblesTheme { PhotoAskedAgainDialog(audience = "Léa, Tom +1", onAnswer = {}) }
}

/** A blank name, no photo and no voice: Save disabled, the hint shown (R6). */
@PreviewTest
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun EditMoment_NeedsContent() {
    PebblesTheme {
        EditMomentContent(
            uiState = EditMomentUiState.Content(draft = momentDraft.copy(name = ""), offersVoice = true),
            onDraftChange = {},
            onCancel = {},
            onSave = {},
            onRetry = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun EditMomentLeaving(
    @StringRes saveErrorRes: Int? = null,
    asksToLeave: Boolean = false,
    isUnsure: Boolean = false,
) {
    PebblesTheme {
        EditMomentContent(
            uiState =
                EditMomentUiState.Content(
                    draft = momentDraft,
                    saveErrorRes = saveErrorRes,
                    asksToLeave = asksToLeave,
                    isUnsure = isUnsure,
                ),
            onDraftChange = {},
            onCancel = {},
            onSave = {},
            onRetry = {},
            modifier = Modifier.fillMaxSize(),
        )
        if (asksToLeave) DiscardDialog(isUnsure = isUnsure, onKeepEditing = {}, onDiscard = {})
    }
}

/** Leaving with a change asks first (#1915). */
@PreviewTest
@PreviewSentence
@Composable
fun EditMoment_Discard() {
    EditMomentLeaving(asksToLeave = true)
}

/** A save got no answer: that nothing will be saved is not known, so it is not said. */
@PreviewTest
@PreviewSentence
@Composable
fun EditMoment_DiscardUnsure() {
    EditMomentLeaving(R.string.moment_error_unchecked, asksToLeave = true, isUnsure = true)
}

/** The answer never came: said as that, over the form. */
@PreviewTest
@PreviewSentence
@Composable
fun EditMoment_Unsure() {
    EditMomentLeaving(R.string.moment_error_unchecked, isUnsure = true)
}
