package app.pbbls.android.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.features.path.capture.AtOnce
import app.pbbls.android.features.path.capture.CaptureFlowContent
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.capture.CaptureFlowState
import app.pbbls.android.features.path.capture.CaptureFlowUiState
import app.pbbls.android.features.path.capture.CaptureStep
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What stands in the moment page's place while a photo or a voice is kept at once, and when that failed (contract 5). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class AtOncePageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private fun str(
        @StringRes id: Int,
    ) = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun host(state: CaptureFlowUiState) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    CaptureFlowContent(
                        uiState = state,
                        model = CaptureFlowModel(haptic = {}, initial = state.flow),
                        onSave = {},
                        onBack = { calls += "back" },
                        onClose = { calls += "close" },
                        onSaveFromClose = {},
                        onKeepGoing = {},
                        onDiscard = { calls += "discard" },
                        onRetryAtOnce = { calls += "retry" },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private val onPage = CaptureFlowState(step = CaptureStep.MOMENT)

    private fun photo(state: AttachedSnap.UploadState) =
        CaptureFlowUiState(
            flow = onPage.copy(hasSnap = true),
            snap = FormSnap.Pending(AttachedSnap("s-1", ByteArray(0), state)),
            atOnce = AtOnce.PHOTO,
        )

    private fun voice(state: AttachedVoice.UploadState) =
        CaptureFlowUiState(
            flow = onPage.copy(hasVoice = true),
            voice = FormVoice.Pending(AttachedVoice("v-1", "user-1/v-1", null, 5_000, state)),
            atOnce = AtOnce.VOICE,
        )

    @Test
    fun `on its way there is nothing to write, choose or press but the cross`() {
        host(photo(AttachedSnap.UploadState.UPLOADING))
        compose.onNodeWithText(str(R.string.kept_photo_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(str(R.string.capture_field_name)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.sharing_keep_me)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.record_photo_retry)).assertDoesNotExist()
        compose.onNodeWithContentDescription(str(R.string.action_close)).performClick()
        assertEquals(listOf("close"), calls)
    }

    @Test
    fun `a voice that did not go through says so, with Retry and Discard`() {
        host(voice(AttachedVoice.UploadState.FAILED))
        compose.onNodeWithText(str(R.string.kept_voice_title)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.voice_not_kept)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.record_photo_retry)).performClick()
        compose.onNodeWithText(str(R.string.record_close_discard)).performClick()
        assertEquals(listOf("retry", "discard"), calls)
    }
}
