package app.pbbls.android.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.features.path.capture.CaptureCloseQuestion
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.CaptureFlowState
import app.pbbls.android.features.path.capture.CaptureFlowUiState
import app.pbbls.android.features.path.capture.CaptureStep
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What waits says for what, over the closing question and in the button that works (contract 4). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h900dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class WaitingWordsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun str(id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun inDialog(words: String): SemanticsNodeInteraction = compose.onNode(hasText(words) and hasAnyAncestor(isDialog()))

    @Test
    fun `the closing question that offers no way to keep says why`() {
        val named = CaptureFlowUiState(flow = CaptureFlowState(draft = CaptureDraft(name = "Canal"), step = CaptureStep.MOMENT))
        val photo = named.copy(flow = named.flow.copy(draft = CaptureDraft(), hasSnap = true))
        val shown = SharingChoiceState(hasPhoto = true, pick = Pick(MomentAudience.PUBLIC, emptyList()))
        val waits =
            listOf(
                photo.copy(snapBlockedMessageRes = R.string.pebble_save_error_photo_uploading) to
                    R.string.pebble_save_error_photo_uploading,
                photo.copy(snapBlockedMessageRes = R.string.pebble_save_error_photo_failed) to R.string.pebble_save_error_photo_failed,
                named.copy(voiceBlockedMessageRes = R.string.voice_save_error_uploading) to R.string.voice_save_error_uploading,
                named.copy(flow = named.flow.copy(draft = CaptureDraft(description = "Cold water"))) to R.string.moment_error_empty,
                photo.copy(choice = shown) to R.string.sharing_photo_too,
                photo.copy(choice = shown.copy(photo = PhotoAnswer(picked = false))) to R.string.sharing_shows_nothing_photo,
            )
        var state by mutableStateOf(named)
        compose.setContent {
            PebblesTestHarness { PebblesTheme { CaptureCloseQuestion(state, onSave = {}, onDiscard = {}, onKeepGoing = {}) } }
        }
        val reasons = waits.map { str(it.second) }.distinct()
        reasons.forEach { inDialog(it).assertDoesNotExist() }
        for ((waiting, reason) in waits) {
            state = waiting
            inDialog(str(reason)).assertIsDisplayed()
            (reasons - str(reason)).forEach { inDialog(it).assertDoesNotExist() }
        }
    }

    @Test
    fun `the primary button keeps its name while it works`() {
        var isLoading by mutableStateOf(false)
        compose.setContent {
            PebblesTheme { PebblesPrimaryButton(text = "Keep", onClick = {}, isLoading = isLoading) }
        }
        compose.onNodeWithText("Keep").assertIsDisplayed()
        isLoading = true
        compose.onNode(hasClickAction()).assertContentDescriptionEquals("Keep").assertIsNotEnabled()
    }
}
