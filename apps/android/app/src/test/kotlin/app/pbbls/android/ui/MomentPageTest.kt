package app.pbbls.android.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.CaptureFlowContent
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.capture.CaptureFlowState
import app.pbbls.android.features.path.capture.CaptureFlowUiState
import app.pbbls.android.features.path.capture.CaptureStep
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.flow.steps.MomentMediaActions
import app.pbbls.android.features.path.sharing.FaceActions
import app.pbbls.android.features.path.sharing.KeepBar
import app.pbbls.android.features.path.sharing.PeoplePhase
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.voice.VoiceTimeFormat
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.connection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The moment page with the keyboard up, which Robolectric's own keyboard never is. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class MomentPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val at = OffsetDateTime.parse("2026-10-11T18:05:27+02:00")

    /** The page tells the time where the phone is, and CI is not where a laptop is. */
    private val shownTime = at.atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm"))
    private val lea = SharingChoiceState(connections = listOf(connection("c-1", "Léa")), people = PeoplePhase.LOADED)
    private val asking =
        lea.copy(
            hasPhoto = true,
            hasText = true,
            pick = Pick(MomentAudience.PEOPLE, listOf("c-1")),
            photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(null)),
        )

    private fun str(
        id: Int,
        vararg args: Any,
    ): String = ApplicationProvider.getApplicationContext<Application>().getString(id, *args)

    private fun host(
        typing: MomentField?,
        choice: SharingChoiceState = lea,
        voice: FormVoice? = null,
    ): CaptureFlowModel {
        val snap = FormSnap.Pending(AttachedSnap(id = "s-1", localThumb = ByteArray(0), state = AttachedSnap.UploadState.UPLOADED))
        val flow =
            CaptureFlowState(CaptureDraft("Walk", "", at), CaptureStep.MOMENT, hasSnap = true, hasVoice = voice != null)
        val model = CaptureFlowModel(haptic = {}, initial = flow)
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    CaptureFlowContent(
                        uiState = CaptureFlowUiState(flow = flow, snap = snap, voice = voice, canCrop = true, choice = choice),
                        model = model,
                        onSave = { calls += "save" },
                        onSaveThenComplete = {},
                        onBack = {},
                        onClose = {},
                        onSaveFromClose = {},
                        onKeepGoing = {},
                        onDiscard = {},
                        media =
                            MomentMediaActions(
                                onCrop = { calls += "crop" },
                                onRemove = { calls += "remove" },
                                onOpenVoice = { calls += "listen" },
                            ),
                        isKeyboardUp = typing != null,
                        initialField = typing,
                    )
                }
            }
        }
        return model
    }

    @Test
    fun `the cross removes the photo, and Crop crops it`() {
        host(typing = null)
        compose.onNodeWithContentDescription(str(R.string.photo_remove_a11y)).performClick()
        compose.onNodeWithText(str(R.string.photo_crop)).performClick()
        assertEquals(listOf("remove", "crop"), calls)
    }

    @Test
    fun `while the words are typed the name stays editable, with the date under it`() {
        val model = host(typing = MomentField.WORDS)
        compose.onNodeWithContentDescription(str(R.string.capture_when_a11y)).assertDoesNotExist()
        compose.onNodeWithText(shownTime, substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription(str(R.string.capture_field_name)).assertIsDisplayed().performTextInput("!")
        assertEquals("Walk!", model.draft.name)
    }

    @Test
    fun `a voice can be listened to while typing`() {
        val voice = AttachedVoice("v-1", "u/v-1", localFile = null, durationMs = 5_000, state = AttachedVoice.UploadState.UPLOADED)
        host(typing = MomentField.WORDS, voice = FormVoice.Pending(voice))
        val length = VoiceTimeFormat.spoken(5_000, Locale.ENGLISH)
        compose.onNodeWithContentDescription(str(R.string.voice_chip_a11y, length)).performClick()
        assertEquals(listOf("listen"), calls)
    }

    @Test
    fun `over the keyboard the button asks about the photo, and unfolds instead of keeping`() {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    KeepBar(
                        choice = asking,
                        actions = FaceActions(),
                        onPhotoAnswer = {},
                        onUnfold = { calls += "unfold" },
                        canKeep = false,
                        isKeeping = false,
                        onKeep = { calls += "keep" },
                        isFolded = true,
                    )
                }
            }
        }
        compose.onNodeWithText(str(R.string.sharing_and_photo)).assertIsEnabled().performClick()
        compose.onNodeWithContentDescription(str(R.string.sharing_unfold_a11y, "Léa")).performClick()
        assertEquals(listOf("unfold", "unfold"), calls)
    }

    @Test
    fun `unfolded, the same question holds the button`() {
        host(typing = null, choice = asking)
        compose.onNodeWithText(str(R.string.sharing_keep_one, "Léa")).assertIsNotEnabled()
        compose.onNodeWithText(str(R.string.sharing_photo_too)).assertIsDisplayed()
    }

    /** A Pixel's height is not enough at twice the text size: the faces are in the page, under what is seen. */
    @Test
    @Config(fontScale = 2f)
    fun `at a large text the button leads to the photo question, out of sight in the page`() {
        host(typing = null, choice = asking)
        compose.onNodeWithText(str(R.string.sharing_photo_too)).assertIsNotDisplayed()
        compose.onNodeWithText(str(R.string.sharing_and_photo)).assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.sharing_photo_too)).assertIsDisplayed()
        assertEquals(emptyList<String>(), calls)
    }
}
