package app.pbbls.android.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.EditMomentScreen
import app.pbbls.android.features.path.EditMomentViewModel
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** Edit moment, over its real ViewModel: what it says when a save fails, and before a change is lost. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-port-420dpi")
class EditMomentTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun str(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private val writes = FakeMomentWriteService()
    private var left = 0

    private fun open() {
        val detail = UiFixtures.momentDetail(name = "Canal")
        val viewModel =
            EditMomentViewModel(
                moments = FakeMomentReadService(moments = mapOf(detail.id to detail)),
                writes = writes,
                supabase = FakeSupabaseService(session = testSession("user-1")),
                snapFiles = FakeSnapWriteRepository(),
                media = FakeComposerMedia(),
                profiles = FakeProfileService(),
                haptics = HapticsPreference(inMemorySettings()),
                karma = KarmaNotificationService(CoroutineScope(SupervisorJob())),
                voices = FakeVoiceForms(UnconfinedTestDispatcher()).controllers,
                audiences = AudienceKnowledge(),
                connectionsService = FakeConnectionsService(),
            )
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme { EditMomentScreen(momentId = detail.id, onDismiss = { left++ }, onSaved = {}, viewModel = viewModel) }
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int): SemanticsNodeInteraction = compose.onNodeWithText(str(id))

    private fun SemanticsNodeInteraction.press() {
        performClick()
        compose.waitForIdle()
    }

    private fun rename() {
        compose.onNodeWithText("Canal").performTextReplacement("Basin")
        compose.waitForIdle()
    }

    @Test
    fun `back asks before a change is lost, and so does Cancel`() {
        open()
        rename()
        Espresso.pressBack()
        compose.waitForIdle()
        text(R.string.edit_pebble_discard_title).assertIsDisplayed()
        text(R.string.edit_pebble_discard_text).assertIsDisplayed()
        text(R.string.edit_pebble_keep_editing).press()
        text(R.string.edit_pebble_discard_title).assertDoesNotExist()
        compose.onNodeWithText("Basin").assertIsDisplayed()
        assertEquals(0, left)

        text(R.string.action_cancel).press()
        text(R.string.edit_pebble_discard).press()
        assertEquals(1, left)
        assertTrue(writes.saved.isEmpty())
    }

    @Test
    fun `nothing changed leaves at once`() {
        open()
        Espresso.pressBack()
        compose.waitForIdle()
        text(R.string.edit_pebble_discard_title).assertDoesNotExist()
        assertEquals(1, left)
    }

    @Test
    fun `after an unanswered save the question no longer says that nothing is saved`() {
        open()
        rename()
        writes.failNext = IOException("the answer was lost")
        text(R.string.action_save).press()
        text(R.string.moment_error_unchecked).assertExists()
        text(R.string.action_cancel).press()
        text(R.string.edit_pebble_discard_title).assertIsDisplayed()
        text(R.string.edit_pebble_discard_text).assertDoesNotExist()
        text(R.string.edit_pebble_discard).press()
        assertEquals(1, left)
    }
}
