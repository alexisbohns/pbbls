package app.pbbls.android.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.kept.KeptScreen
import app.pbbls.android.features.path.kept.KeptViewModel
import app.pbbls.android.features.path.kept.PendingShares
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures.momentDetail
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.fakeWhoWasThere
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.noSnapRatios
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page of a moment kept at once, over its real ViewModel and a server that keeps what it is sent. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h2000dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class KeptPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val server = FakeMomentServer()
    private val calls = mutableListOf<String>()
    private val isShown = mutableStateOf(true)

    private fun str(
        id: Int,
        vararg args: Any,
    ): String = ApplicationProvider.getApplicationContext<Application>().getString(id, *args)

    private fun host(keptAtOnce: Boolean = true): KeptViewModel {
        val id =
            server.add(
                momentDetail(name = "Canal", voice = VoiceNote("v-1", "user-1/v-1", 5_000), pebble = null, souls = emptyList())
                    .withSharing(MomentSharing.ONLY_ME),
            )
        val audiences = AudienceKnowledge()
        val voices = FakeVoiceForms(UnconfinedTestDispatcher())
        val connections = FakeConnectionsService(listOf(connection("c-1", "Léa")))
        val viewModel =
            KeptViewModel(
                savedState = SavedStateHandle(),
                moments = server,
                writes = server,
                supabase = FakeSupabaseService(session = testSession("user-1")),
                audiences = audiences,
                pendingShares = PendingShares(),
                peopleWrites = PeopleWrites(),
                pathChanges = PathChanges(),
                achievements = FakeAchievementsService(),
                haptics = HapticsPreference(inMemorySettings()),
                snapAspect = noSnapRatios(CoroutineScope(Dispatchers.Main)),
                sharing = SharingChoiceFactory(connections, FakeProfileService(), server, audiences),
                voices = voices.controllers,
                machines = voices.machines,
            )
        val sharing = fakeSharing(connections = connections)
        val people = fakeWhoWasThere()
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    if (isShown.value) {
                        KeptScreen(
                            momentId = id,
                            keptAtOnce = keptAtOnce,
                            onDone = { calls += "done" },
                            onGone = { calls += "gone" },
                            onMakePebble = { calls += "pebble" },
                            onInvite = { calls += "invite" },
                            viewModel = viewModel,
                            sharing = sharing,
                            people = people,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        return viewModel
    }

    private val name get() = compose.onNodeWithContentDescription(str(R.string.capture_field_name))
    private val names get() = server.saves.map { it.name }

    @Test
    fun `OK in the name saves it, and nothing before`() {
        host()
        name.performClick()
        name.performTextInput("Le ")
        compose.waitForIdle()
        assertTrue(server.saves.isEmpty())
        name.performImeAction()
        compose.waitForIdle()
        assertEquals(1, names.size)
        assertTrue(names.single()!!.contains("Le"))
    }

    @Test
    fun `leaving the name for the words saves it`() {
        host()
        name.performClick()
        name.performTextInput("Le ")
        compose.onNodeWithContentDescription(str(R.string.capture_field_words)).performClick()
        compose.waitForIdle()
        assertEquals(1, names.size)
    }

    @Test
    fun openingThePickerSavesNothing() {
        host()
        compose.onNodeWithContentDescription(str(R.string.capture_when_a11y)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.capture_when_sheet_title)).assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertTrue(server.saves.isEmpty())
    }

    @Test
    fun `system back is Done, saves what was typed and shows the moment to nobody`() {
        host()
        compose.onNodeWithText("Léa").performClick()
        name.performClick()
        name.performTextInput("Le ")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, names.size)
        assertEquals(listOf("done"), calls)
        assertTrue(server.audiences.isEmpty())
    }

    @Test
    fun `the app leaving the screen saves what was typed and shows the moment to nobody`() {
        host()
        compose.onNodeWithText("Léa").performClick()
        name.performClick()
        name.performTextInput("Le ")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(1, names.size)
        assertTrue(server.audiences.isEmpty())
    }

    @Test
    fun `the bar names nobody until someone is picked, then shows them the moment`() {
        host()
        compose.onNodeWithText(str(R.string.sharing_show_me)).assertIsNotEnabled()
        compose.onNodeWithText("Léa").performClick()
        compose.onNodeWithText(str(R.string.sharing_show_one, "Léa")).performClick()
        compose.waitForIdle()
        assertEquals(listOf(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))), server.audiences)
        // The row says it now, and the bar is gone.
        compose.onNodeWithText(str(R.string.sharing_show_one, "Léa")).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.kept_done)).assertIsDisplayed()
    }

    @Test
    fun `a name changed on another device reaches a field left alone here`() {
        val viewModel = host()
        server.change(server.moments.single().id) { it.copy(name = "La Seine") }
        compose.runOnIdle { viewModel.onResumed() }
        compose.waitForIdle()
        compose.onNodeWithText("La Seine").assertIsDisplayed()
        name.performClick()
        name.performImeAction()
        compose.waitForIdle()
        assertTrue(server.saves.isEmpty())
    }

    @Test
    fun `the plain page has the doors and no field`() {
        host(keptAtOnce = false)
        compose.onNodeWithContentDescription(str(R.string.capture_field_name)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.kept_more)).assertIsDisplayed()
        // It has a voice already.
        compose.onNodeWithText(str(R.string.voice_add)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.complete_cta)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("pebble"), calls)
    }
}
