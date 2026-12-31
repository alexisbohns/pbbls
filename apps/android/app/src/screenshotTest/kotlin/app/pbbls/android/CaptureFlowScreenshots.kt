package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.features.path.capture.AtOnce
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.CaptureFlowContent
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.capture.CaptureFlowState
import app.pbbls.android.features.path.capture.CaptureFlowUiState
import app.pbbls.android.features.path.capture.CaptureStep
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.flow.steps.MomentMediaActions
import app.pbbls.android.features.path.sharing.PeoplePhase
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.SuggestionAnswer
import com.android.tools.screenshot.PreviewTest
import java.io.ByteArrayOutputStream
import java.time.OffsetDateTime

/**
 * Previews for Capture (#1048, #1515), one per step through the stateless
 * [CaptureFlowContent]: the photo step, the moment page empty, filled, uploading and failed,
 * and the close dialog with and without Save moment (R2). A fixed date: no clock in the
 * screenshot path.
 *
 * Render-to-view, not a regression gate — see `apps/android/CLAUDE.md`.
 */
private val capturedAt: OffsetDateTime = OffsetDateTime.parse("2026-10-11T18:05:27+02:00")

private fun pendingSnap(
    state: AttachedSnap.UploadState,
    withThumb: Boolean = false,
) = FormSnap.Pending(AttachedSnap(id = "preview-snap", localThumb = if (withThumb) previewThumb() else ByteArray(0), state = state))

/** A stand-in photo: a warm dusk gradient with a low hill, encoded the way the pipeline's thumb is (JPEG). */
private fun previewThumb(): ByteArray {
    val bitmap = Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, 420f, 0xFFE9C9A6.toInt(), 0xFFB9C6D2.toInt(), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 420f, 420f, paint)
    paint.shader = null
    paint.color = 0xFF7F7966.toInt()
    canvas.drawOval(-80f, 270f, 500f, 560f, paint)
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

private val people =
    listOf("Léa", "Tom", "Inès", "Sam").mapIndexed { index, name ->
        Connection("c-$index", "2026-10-0${index + 1}T00:00:00Z", ConnectionPeer(displayName = name))
    }

private fun picked(
    vararg ids: String,
    level: MomentAudience = MomentAudience.PEOPLE,
    photo: PhotoAnswer = PhotoAnswer(usual = PhotoAnswer.Usual.Known(true)),
) = SharingChoiceState(
    connections = people,
    people = PeoplePhase.LOADED,
    suggested = SuggestionAnswer(people.map { it.connectionId }),
    pick = if (level == MomentAudience.PEOPLE) Pick(level, ids.toList()) else Pick(level, emptyList()),
    photo = photo,
)

private val dusk get() = pendingSnap(AttachedSnap.UploadState.UPLOADED, withThumb = true)
private const val WORDS = "On a parlé du train de nuit. Elle dit oui, moi je dis presque."

@Composable
private fun CapturePreview(
    step: CaptureStep,
    name: String = "",
    words: String = "",
    snap: FormSnap? = null,
    seededFromPhoto: Boolean = false,
    @StringRes errorRes: Int? = null,
    @StringRes blockedRes: Int? = null,
    closeConfirm: Boolean = false,
    cameraAvailable: Boolean = false,
    isPicking: Boolean = false,
    voice: FormVoice? = null,
    offersVoice: Boolean = true,
    choice: SharingChoiceState = SharingChoiceState(connections = people, people = PeoplePhase.LOADED),
    typing: MomentField? = null,
    @StringRes photoErrorRes: Int? = null,
    startsAtMomentPage: Boolean = false,
    atOnce: AtOnce? = null,
    isSeveralRefused: Boolean = false,
) {
    val flow =
        CaptureFlowState(
            draft = CaptureDraft(name = name, description = words, happenedAt = capturedAt),
            step = step,
            hasSnap = snap != null,
            hasVoice = voice != null,
            seededFromPhoto = seededFromPhoto,
            errorRes = errorRes,
        )
    // Previews are not interactions: the machine is there for the callbacks only, so it never buzzes.
    val model = CaptureFlowModel(haptic = {}, initial = flow)
    CaptureFlowContent(
        uiState =
            CaptureFlowUiState(
                flow = flow,
                snap = snap,
                snapBlockedMessageRes = blockedRes,
                isCloseConfirmPresented = closeConfirm,
                cameraAvailable = cameraAvailable,
                isPicking = isPicking,
                voice = voice,
                voiceBlockedMessageRes =
                    when ((voice as? FormVoice.Pending)?.voice?.state) {
                        AttachedVoice.UploadState.UPLOADING -> R.string.voice_save_error_uploading
                        AttachedVoice.UploadState.FAILED -> R.string.voice_save_error_failed
                        AttachedVoice.UploadState.UPLOADED, null -> null
                    },
                offersVoice = offersVoice,
                startsAtMomentPage = startsAtMomentPage,
                atOnce = atOnce,
                photo = (snap as? FormSnap.Pending)?.snap?.localThumb?.takeIf { it.isNotEmpty() },
                canCrop = snap != null && !isPicking,
                photoErrorRes = photoErrorRes,
                isSeveralRefused = isSeveralRefused,
                choice = choice.copy(hasText = name.isNotBlank() || words.isNotBlank(), hasPhoto = snap != null, hasVoice = voice != null),
            ),
        model = model,
        onBack = {},
        onSave = {},
        onClose = {},
        onSaveFromClose = {},
        onKeepGoing = {},
        onDiscard = {},
        media = MomentMediaActions(onTake = if (cameraAvailable) ({}) else null),
        isKeyboardUp = typing != null,
        initialField = typing,
    )
}

/** Nothing picked yet: Just write, the camera, the voice and the Library tile. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@PreviewLargeFontTall
@Composable
fun Capture_Photo() {
    PebblesTheme { CapturePreview(CaptureStep.PHOTO, cameraAvailable = true) }
}

/** No camera app: the camera button is not drawn, and the voice stays. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Composable
fun Capture_PhotoNoCamera() {
    PebblesTheme { CapturePreview(CaptureStep.PHOTO) }
}

/** Neither a camera nor a microphone: "Just write" takes the row. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Composable
fun Capture_PhotoNoCameraNoMicrophone() {
    PebblesTheme { CapturePreview(CaptureStep.PHOTO, offersVoice = false) }
}

/** Back here from the moment page: the tile shows the current photo. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Capture_PhotoPicked() {
    PebblesTheme {
        CapturePreview(CaptureStep.PHOTO, cameraAvailable = true, snap = pendingSnap(AttachedSnap.UploadState.UPLOADED, withThumb = true))
    }
}

/** A first pick being read, no photo yet: the tile's busy state. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Capture_PhotoPicking() {
    PebblesTheme { CapturePreview(CaptureStep.PHOTO, cameraAvailable = true, isPicking = true) }
}

/** A new pick being read over the current photo: the photo, the scrim and the spinner. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Capture_PhotoReplacing() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.PHOTO,
            cameraAvailable = true,
            isPicking = true,
            snap = pendingSnap(AttachedSnap.UploadState.UPLOADED, withThumb = true),
        )
    }
}

/** A pick during its beat: the photo, and the spinner. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Capture_PhotoUploading() {
    PebblesTheme {
        CapturePreview(CaptureStep.PHOTO, cameraAvailable = true, snap = pendingSnap(AttachedSnap.UploadState.UPLOADING, withThumb = true))
    }
}

/** "Several" over a photo on its way: the page says what it waits for. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@PreviewLargeFontTall
@Composable
fun Capture_SeveralWaits() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.PHOTO,
            cameraAvailable = true,
            snap = pendingSnap(AttachedSnap.UploadState.UPLOADING, withThumb = true),
            blockedRes = R.string.pebble_save_error_photo_uploading,
            isSeveralRefused = true,
        )
    }
}

/** "Several" over a voice that failed. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Capture_SeveralFailed() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.PHOTO,
            cameraAvailable = true,
            name = "Walk",
            voice = FormVoice.Pending(AttachedVoice("v-1", "user-1/v-1", null, 5_000, AttachedVoice.UploadState.FAILED)),
            isSeveralRefused = true,
        )
    }
}

/** Nothing typed, no photo and no voice: the button waits, "Add a photo" and "Add a voice". */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@PreviewWideTall
@PreviewLargeFontTall
@Composable
fun Capture_MomentEmpty() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT) }
}

/** The page as the iOS render shows it: a name, a date, a few words. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@PreviewLargeFontTall
@Composable
fun Capture_MomentFilled() {
    PebblesTheme {
        CapturePreview(CaptureStep.MOMENT, name = "Coffee with Léa", words = "We sat by the canal and talked until the light went.")
    }
}

/** Close to the limit: the counter shows. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Composable
fun Capture_MomentCounter() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, name = "Swim at dawn", words = "w".repeat(250)) }
}

/** A photo still uploading, its date seeded from it: the spinner, and "from the photo". */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@PreviewWideTall
@Composable
fun Capture_MomentUploading() {
    PebblesTheme {
        // The blocked state the app is in while a photo uploads: the button waits.
        CapturePreview(
            CaptureStep.MOMENT,
            snap = pendingSnap(AttachedSnap.UploadState.UPLOADING),
            seededFromPhoto = true,
            blockedRes = R.string.pebble_save_error_photo_uploading,
        )
    }
}

/** A photo alone is a moment: the button works without a name. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Composable
fun Capture_MomentPhotoOnly() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, snap = pendingSnap(AttachedSnap.UploadState.UPLOADED), seededFromPhoto = true) }
}

/** An upload that failed: the orange label, Retry, and the button held back. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Composable
fun Capture_MomentFailed() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            name = "Swim at dawn",
            snap = pendingSnap(AttachedSnap.UploadState.FAILED),
            blockedRes = R.string.pebble_save_error_photo_failed,
        )
    }
}

/** A voice alone is a moment: the chip with its length, the button works without a name. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "dark", showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@PreviewLargeFontTall
@Composable
fun Capture_MomentVoice() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, voice = pendingVoice(AttachedVoice.UploadState.UPLOADED)) }
}

/** A voice still uploading: the chip says so, and the button waits. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Composable
fun Capture_MomentVoiceUploading() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, voice = pendingVoice(AttachedVoice.UploadState.UPLOADING)) }
}

/** A voice that did not upload, beside a photo that did. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Composable
fun Capture_MomentVoiceFailed() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            snap = pendingSnap(AttachedSnap.UploadState.UPLOADED, withThumb = true),
            voice = pendingVoice(AttachedVoice.UploadState.FAILED),
        )
    }
}

/** A refused save stays on the page with the R10 copy. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@PreviewLargeFontTall
@Composable
fun Capture_MomentError() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, name = "Swim at dawn", errorRes = R.string.moment_save_error_generic) }
}

/** A save without an answer (F5): two sentences, so it wraps. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@PreviewLargeFontTall
@Composable
fun CaptureMomentUnchecked() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, name = "Swim at dawn", errorRes = R.string.moment_error_unchecked) }
}

@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(showBackground = true, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Capture_CloseConfirmWithSave() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, name = "Swim at dawn", closeConfirm = true) }
}

/** The dialog keeps and shows in one tap, so its button names them (contract point 7). */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(name = "fr-fs2", showBackground = true, heightDp = 720, locale = "fr", fontScale = 2f)
@Composable
fun Capture_CloseConfirmForSomeone() {
    PebblesTheme {
        CapturePreview(CaptureStep.PHOTO, name = "Swim at dawn", closeConfirm = true, choice = picked("c-0", "c-1"))
    }
}

/** Words only cannot save: the dialog asks, offers no Save moment and says why. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr-fs2", showBackground = true, heightDp = 720, locale = "fr", fontScale = 2f)
@Composable
fun Capture_CloseConfirmWordsOnly() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, words = "We sat by the canal.", closeConfirm = true) }
}

/** A photo still uploading: the dialog offers no Save moment and says why. */
@PreviewTest
@Preview(showBackground = true, heightDp = 720)
@Preview(name = "fr", showBackground = true, heightDp = 720, locale = "fr")
@Preview(name = "fr-fs2", showBackground = true, heightDp = 720, locale = "fr", fontScale = 2f)
@Composable
fun Capture_CloseConfirm() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.PHOTO,
            snap = pendingSnap(AttachedSnap.UploadState.UPLOADING),
            blockedRes = R.string.pebble_save_error_photo_uploading,
            closeConfirm = true,
        )
    }
}

/** The canvas's A3: a photo, a name, a date from the photo, words. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 780, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fs2", showBackground = true, heightDp = 780, locale = "fr", fontScale = 2f)
@Composable
fun Capture_MomentPhoto() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            name = "Soir au bord de l’eau",
            words = WORDS,
            snap = dusk,
            seededFromPhoto = true,
            choice = picked(),
        )
    }
}

/** One person picked, the usual photo answer a switch. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 780, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fs2", showBackground = true, heightDp = 780, locale = "fr", fontScale = 2f)
@Composable
fun Capture_MomentForOne() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            name = "Soir au bord de l’eau",
            words = WORDS,
            snap = dusk,
            seededFromPhoto = true,
            choice = picked("c-0"),
        )
    }
}

/** The first photo answer, and three people stacked. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Preview(name = "fs2", showBackground = true, heightDp = 780, locale = "fr", fontScale = 2f)
@Composable
fun Capture_MomentForManyFirstPhoto() {
    PebblesTheme {
        val choice = picked("c-0", "c-1", "c-2", photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(null)))
        CapturePreview(CaptureStep.MOMENT, name = "Soir au bord de l’eau", snap = dusk, choice = choice)
    }
}

/** By link. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Composable
fun Capture_MomentPublic() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, name = "Soir au bord de l’eau", choice = picked(level = MomentAudience.PUBLIC)) }
}

/** The canvas's C3: a voice alone, meant for Léa. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Preview(name = "fs2", showBackground = true, heightDp = 780, locale = "fr", fontScale = 2f)
@Composable
fun Capture_MomentNothingToShow() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, voice = pendingVoice(AttachedVoice.UploadState.UPLOADED), choice = picked("c-0")) }
}

/** The canvas's C4: a name and a voice. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Composable
fun Capture_MomentVoiceAndName() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            name = "Dimanche",
            voice = pendingVoice(AttachedVoice.UploadState.UPLOADED),
            choice = picked("c-0"),
        )
    }
}

/** The canvas's A2k: the name being typed, in what the keyboard leaves. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 440, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 440, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fs2", showBackground = true, heightDp = 440, locale = "fr", fontScale = 2f)
@Composable
fun Capture_TypingName() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            name = "Soir au bord",
            snap = dusk,
            seededFromPhoto = true,
            choice = picked("c-0"),
            typing = MomentField.NAME,
        )
    }
}

/** The canvas's A3k: the words being typed, a voice still there to be heard. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 440, locale = "fr")
@Preview(name = "dark", showBackground = true, heightDp = 440, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fs2", showBackground = true, heightDp = 440, locale = "fr", fontScale = 2f)
@Composable
fun Capture_TypingWords() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            name = "Soir au bord de l’eau",
            words = WORDS,
            snap = dusk,
            voice = pendingVoice(AttachedVoice.UploadState.UPLOADED),
            choice = picked("c-0", "c-1", "c-2", photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(null))),
            typing = MomentField.WORDS,
        )
    }
}

/** The canvas's C3k: the reason over the folded line. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 440, locale = "fr")
@Composable
fun Capture_TypingNothingToShow() {
    PebblesTheme {
        CapturePreview(
            CaptureStep.MOMENT,
            voice = pendingVoice(AttachedVoice.UploadState.UPLOADED),
            choice = picked("c-0"),
            typing = MomentField.NAME,
        )
    }
}

/** A photo that could not be read, on the start page and opened directly on the moment page. */
@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Composable
fun Capture_PhotoUnreadable() {
    PebblesTheme { CapturePreview(CaptureStep.PHOTO, cameraAvailable = true, photoErrorRes = R.string.photo_unreadable) }
}

@PreviewTest
@Preview(name = "fr", showBackground = true, heightDp = 780, locale = "fr")
@Composable
fun Capture_MomentPhotoUnreadable() {
    PebblesTheme {
        CapturePreview(CaptureStep.MOMENT, cameraAvailable = true, photoErrorRes = R.string.photo_unreadable, startsAtMomentPage = true)
    }
}

/** Kept at once: a photo on its way, then one that did not go through, and the same for a voice. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 780, locale = "fr")
@Composable
fun Capture_AtOncePhotoGoing() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, snap = pendingSnap(AttachedSnap.UploadState.UPLOADING), atOnce = AtOnce.PHOTO) }
}

@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 780, locale = "fr")
@Preview(
    name = "fr fs2 night",
    showBackground = true,
    widthDp = 390,
    heightDp = 844,
    locale = "fr",
    fontScale = 2f,
    uiMode = UI_MODE_NIGHT_YES,
)
@Composable
fun Capture_AtOncePhotoFailed() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, snap = pendingSnap(AttachedSnap.UploadState.FAILED), atOnce = AtOnce.PHOTO) }
}

@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 780, locale = "fr")
@Preview(
    name = "fr fs2 night",
    showBackground = true,
    widthDp = 390,
    heightDp = 844,
    locale = "fr",
    fontScale = 2f,
    uiMode = UI_MODE_NIGHT_YES,
)
@Composable
fun Capture_AtOnceVoiceFailed() {
    PebblesTheme { CapturePreview(CaptureStep.MOMENT, voice = pendingVoice(AttachedVoice.UploadState.FAILED), atOnce = AtOnce.VOICE) }
}
