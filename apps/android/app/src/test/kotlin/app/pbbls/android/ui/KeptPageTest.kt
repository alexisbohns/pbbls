package app.pbbls.android.ui

import android.app.Application
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.QUESTION_SETTLES_MS
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.kept.KeptActions
import app.pbbls.android.features.path.kept.KeptContent
import app.pbbls.android.features.path.kept.KeptDoor
import app.pbbls.android.features.path.kept.KeptScreen
import app.pbbls.android.features.path.kept.KeptUiState
import app.pbbls.android.features.path.kept.KeptViewModel
import app.pbbls.android.features.path.kept.KeptWayOut
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.PendingShares
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.features.path.sharing.ShowToOneMoreFactory
import app.pbbls.android.features.path.voice.VoiceTimeFormat
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures.momentDetail
import app.pbbls.android.testing.afterAnnouncement
import app.pbbls.android.testing.announced
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.fakeWhoWasThere
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.noSnapRatios
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.util.Locale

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

    private lateinit var voices: FakeVoiceForms

    private val voiceClock = UnconfinedTestDispatcher()

    private fun host(
        keptAtOnce: Boolean = true,
        voice: VoiceNote? = VoiceNote("v-1", "user-1/v-1", 5_000),
        sharing: MomentSharing = MomentSharing.ONLY_ME,
    ): KeptViewModel {
        val id =
            server.add(
                momentDetail(name = "Canal", voice = voice, pebble = null, souls = emptyList())
                    .withSharing(sharing),
            )
        val audiences = AudienceKnowledge()
        val pendings = PendingShares()
        voices = FakeVoiceForms(voiceClock)
        val connections =
            FakeConnectionsService(listOf(connection("c-1", "Léa"), connection("c-2", "Tom"))).apply {
                links =
                    listOf(SoulLink("s-tom", "Tommy", "c-2"))
            }
        val viewModel =
            KeptViewModel(
                savedState = SavedStateHandle(),
                moments = server,
                writes = server,
                supabase = FakeSupabaseService(session = testSession("user-1")),
                audiences = audiences,
                pendingShares = pendings,
                peopleWrites = PeopleWrites(),
                pathChanges = PathChanges(),
                snapshots = FakeCompleteSnapshotStore(),
                achievements = FakeAchievementsService(),
                haptics = HapticsPreference(inMemorySettings()),
                snapAspect = noSnapRatios(CoroutineScope(Dispatchers.Main)),
                sharing = SharingChoiceFactory(connections, FakeProfileService(), server, audiences),
                showing = ShowToOneMoreFactory(connections, server, server, audiences, pendings, PathChanges()),
                voices = voices.controllers,
                machines = voices.machines,
            )
        val sharingSheet = fakeSharing(connections = connections)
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
                            sharing = sharingSheet,
                            people = people,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        return viewModel
    }

    private fun raiseKeyboard() {
        compose.activityRule.scenario.onActivity {
            val ime = WindowInsetsCompat.Type.ime()
            val up =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(ime, Insets.of(0, 0, 0, 600))
                    .setVisible(ime, true)
                    .build()
            ViewCompat.dispatchApplyWindowInsets(it.window.decorView, up)
        }
        compose.waitForIdle()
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

    /** What stays private is said in the moment page's own sentence, and only once someone else is picked (contract 7). */
    @Test
    fun `the page says what stays private as soon as someone is picked`() {
        val page = host(voice = null)
        compose.onNodeWithText(str(R.string.sharing_always_private)).assertDoesNotExist()
        page.onPerson("c-1")
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.sharing_always_private)).assertIsDisplayed()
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

    /** Offline, back is not a wall: it tries, then it asks, and it can go without the text. */
    @Test
    fun `offline the second back asks, Keep editing stays and Leave leaves`() {
        host()
        server.faults += List(9) { FakeMomentServer.Fault.NeverArrived }
        name.performClick()
        name.performTextInput("Le ")
        val back = {
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
        }
        back()
        compose.onNodeWithText(str(R.string.action_retry)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.kept_leave_title)).assertDoesNotExist()
        back()
        compose.onNodeWithText(str(R.string.kept_leave_title)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.kept_keep_editing)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.kept_leave_title)).assertDoesNotExist()
        assertTrue(calls.isEmpty())
        back()
        compose.onNodeWithText(str(R.string.kept_leave)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("done"), calls)
        assertEquals("Canal", server.moments.single().name)
    }

    /** On a phone's height the page is longer than the screen: a Done that failed must not look like a dead button. */
    @Test
    @Config(qualifiers = "w390dp-h800dp-xhdpi")
    fun `what did not save is said where Done was pressed, without a scroll`() {
        host()
        server.faults += List(9) { FakeMomentServer.Fault.NeverArrived }
        name.performClick()
        name.performTextInput("Le ")
        compose.onNodeWithText(str(R.string.kept_done)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.action_retry)).assertIsDisplayed()
    }

    /** On a short window the lines scroll with the page, to leave room to the fields: Done brings them back. */
    @Test
    @Config(qualifiers = "w360dp-h500dp-xhdpi")
    fun `on a short window what did not save comes back into view at Done`() {
        host()
        server.faults += List(9) { FakeMomentServer.Fault.NeverArrived }
        name.performScrollTo().performClick()
        name.performTextInput("Le ")
        compose.onNodeWithText(str(R.string.complete_cta)).performScrollTo()
        compose.onNodeWithText(str(R.string.kept_done)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.action_retry)).assertIsDisplayed()
    }

    @Test
    fun `while Done waits, what stands in its place is said`() {
        host()
        server.gate = CompletableDeferred()
        name.performClick()
        name.performTextInput("Le ")
        compose.onNodeWithText(str(R.string.kept_done)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.kept_done)).assertDoesNotExist()
        compose.onNodeWithContentDescription(str(R.string.voice_loading)).assertIsDisplayed()
        server.gate?.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf("done"), calls)
    }

    /** The line is down the page: Done, held back by it, brings it into view. */
    @Test
    @Config(qualifiers = "w390dp-h800dp-xhdpi")
    fun `a share that fails while Done waits is there to be read, and the next Done leaves`() {
        host()
        compose.onNodeWithText("Léa").performClick()
        val gate = CompletableDeferred<Unit>()
        server.audienceGate = gate
        server.audienceFaults += FakeMomentServer.Fault.Refused("audience_not_allowed")
        compose.onNodeWithText(str(R.string.sharing_show_one, "Léa")).performClick()
        compose.onNodeWithText(str(R.string.kept_done)).performClick()
        compose.waitForIdle()
        gate.complete(Unit)
        compose.waitForIdle()
        assertTrue(calls.isEmpty())
        compose.onNodeWithText(str(R.string.action_retry)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.kept_done)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("done"), calls)
    }

    private val question get() = str(R.string.show_too_ask, "Tom")

    private fun KeptViewModel.noteTom() {
        val people = listOf(SoulRef("s-tom", "Tommy"))
        val id = server.moments.single().id
        server.change(id) { it.withPeople(people) }
        onPeople(id, people)
        onAdded(id, listOf("s-tom"))
        compose.waitForIdle()
    }

    private fun shareWithLea() = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))

    @Test
    fun `who was noted is asked about, but not behind a sheet or over the keyboard`() {
        val page = host(sharing = shareWithLea())
        page.noteTom()
        compose.onNodeWithText(question).performScrollTo().assertIsDisplayed()

        page.onSharingRow()
        compose.waitForIdle()
        compose.onNodeWithText(question).assertDoesNotExist()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithText(question).assertExists()

        name.performClick()
        raiseKeyboard()
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `Show adds them once the question has settled, and a tap before that does nothing`() {
        val page = host(sharing = shareWithLea())
        compose.mainClock.autoAdvance = false
        page.noteTom()
        repeat(4) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val show = compose.onNodeWithText(str(R.string.show_too_yes))
        show.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(server.audiences.isEmpty())
        compose.mainClock.advanceTimeBy(QUESTION_SETTLES_MS)
        show.performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1", "c-2"))), server.audiences)
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `the question is said as it comes, and a refusal once, by name`() {
        val page = host(sharing = shareWithLea())
        page.noteTom()
        assertTrue(question in compose.announced())
        compose.afterAnnouncement()
        server.audienceFaults += FakeMomentServer.Fault.Refused("rate_limited")
        compose.onNodeWithText(str(R.string.show_too_yes)).performScrollTo().performClick()
        val said = str(R.string.kept_not_added, "Tom")
        assertEquals(1, compose.announced().count { it == said })
        compose.onNodeWithText(said).assertExists()
    }

    /** Beside the player of a voice found on the moment meanwhile. */
    private fun failedTake(keptAtOnce: Boolean) =
        KeptUiState.Content(
            momentDetail(name = "Canal", voice = VoiceNote("v-1", "user-1/v-1", 5_000), pebble = null, souls = emptyList())
                .withSharing(MomentSharing.ONLY_ME),
            keptAtOnce = keptAtOnce,
            take = FormVoice.Pending(AttachedVoice("v-2", "user-1/v-2", null, 5_000, AttachedVoice.UploadState.FAILED)),
            takeErrorRes = R.string.voice_save_error_failed,
        )

    private fun aFailedTakeHasBothButtons(isCramped: Boolean) {
        val pressed = mutableListOf<String>()
        val state = mutableStateOf(failedTake(keptAtOnce = true))
        compose.setContent {
            PebblesTheme {
                KeptContent(
                    state.value,
                    keptAtOnce = state.value.keptAtOnce,
                    actions = KeptActions(onRetryTake = { pressed += "retry" }, onRemoveTake = { pressed += "remove" }),
                    voice = { Text("player of ${it.id}") },
                )
            }
        }
        for (keptAtOnce in listOf(true, false)) {
            state.value = failedTake(keptAtOnce)
            compose.waitForIdle()
            compose.onNodeWithText("player of v-1").assertExists()
            compose.onNodeWithText(str(R.string.voice_save_error_failed)).assertIsDisplayed()
            val screen = compose.onRoot().getUnclippedBoundsInRoot()
            for (button in listOf(R.string.action_retry, R.string.voice_remove_confirm)) {
                val node = compose.onNodeWithText(str(button))
                if (isCramped) node.performScrollTo()
                node.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue("within the screen", bounds.left >= screen.left && bounds.right <= screen.right)
                node.performClick()
            }
            assertEquals(listOf("retry", "remove"), pressed)
            pressed.clear()
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h800dp-xhdpi")
    fun `a failed voice has Retry and Remove on its line, on both pages`() = aFailedTakeHasBothButtons(isCramped = false)

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun `in a large text both buttons of a failed voice are there, whole`() = aFailedTakeHasBothButtons(isCramped = true)

    /** From the page's own button to the way out, with no network at all. */
    @Test
    fun `offline a failed voice is removed from its line, and Done leaves`() {
        val viewModel = host(voice = null)
        voices.repo.uploadResults += List(2) { IOException("offline") }
        // Off screen while it records: a turning reel is never idle.
        isShown.value = false
        compose.runOnIdle {
            viewModel.onDoor(KeptDoor.VOICE)
            viewModel.voiceForm.recorderMachine.send(VoiceMachineIntent.RECORD)
        }
        voices.machines.capture.recordedMs = 5_000
        voiceClock.scheduler.advanceTimeBy(5_000)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        compose.runOnIdle {
            viewModel.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
            viewModel.voiceForm.keep()
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        isShown.value = true
        compose.waitForIdle()
        server.readsFail = true

        compose.onNodeWithText(str(R.string.voice_remove_confirm)).performClick()
        compose.onNodeWithText(str(R.string.voice_remove_title)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.voice_cancel)).performClick()
        compose.onNodeWithText(str(R.string.voice_save_error_failed)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.voice_remove_confirm)).performClick()
        compose.onAllNodesWithText(str(R.string.voice_remove_confirm)).onLast().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.voice_save_error_failed)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.kept_done)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("done"), calls)
    }

    /** Its chip is down the page, and Done is only a spinner meanwhile. */
    @Test
    @Config(qualifiers = "w390dp-h500dp-xhdpi")
    fun `a voice Done waits for is brought into view`() {
        val take = AttachedVoice("v-2", "user-1/v-2/voice.m4a", null, 5_000, AttachedVoice.UploadState.UPLOADING)
        val moment = momentDetail(name = "Canal", pebble = null, souls = emptyList()).withSharing(MomentSharing.ONLY_ME)
        val state = mutableStateOf(KeptUiState.Content(moment, take = FormVoice.Pending(take)))
        compose.setContent {
            PebblesTheme { KeptContent(state.value, keptAtOnce = false, actions = KeptActions()) }
        }
        compose.waitForIdle()
        val chip = compose.onNodeWithContentDescription(str(R.string.voice_chip_a11y, VoiceTimeFormat.spoken(5_000, Locale.ENGLISH)))
        chip.assertIsNotDisplayed()
        state.value = state.value.copy(isLeaving = true)
        compose.waitForIdle()
        chip.assertIsDisplayed()
    }

    /** iOS case 4: the machine goes under the keyboard, the voice does not. */
    @Test
    fun aVoiceCanStillBeHeardWhileTyping() {
        host()
        name.performClick()
        raiseKeyboard()
        compose.onNodeWithContentDescription(str(R.string.voice_key_play)).performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        compose.waitForIdle()
        name.assertIsFocused()
        assertEquals(1, voices.machines.engines.engines.size)
        compose.onNodeWithContentDescription(str(R.string.voice_key_stop)).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(str(R.string.voice_key_play)).assertIsDisplayed()
        name.assertIsFocused()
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

    /** After a kill, the text is asked about before the page is there, or when it cannot be read. */
    @Test
    fun `the question shows without the page`() {
        val state = mutableStateOf<KeptUiState>(KeptUiState.Loading)
        val wayOut = mutableStateOf(KeptWayOut.HELD)
        compose.setContent {
            PebblesTheme { KeptContent(state.value, keptAtOnce = true, actions = KeptActions(), wayOut = wayOut.value) }
        }
        for (each in listOf(KeptUiState.Loading, KeptUiState.Error)) {
            state.value = each
            wayOut.value = KeptWayOut.HELD
            compose.waitForIdle()
            compose.onNodeWithText(str(R.string.moment_save_error_generic)).assertIsDisplayed()
            wayOut.value = KeptWayOut.ASKS
            compose.waitForIdle()
            compose.onNodeWithText(str(R.string.kept_leave_title)).assertIsDisplayed()
        }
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

    @Test
    fun `nothing is asked while the recorder is up, and the question comes back once it is gone`() {
        Settings.Global.putFloat(compose.activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val page = host(voice = null, sharing = shareWithLea())
        page.noteTom()
        compose.onNodeWithText(question).assertExists()
        page.onDoor(KeptDoor.VOICE)
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.voice_recorder_title)).assertExists()
        compose.onNodeWithText(question).assertDoesNotExist()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.voice_recorder_title)).assertDoesNotExist()
        compose.onNodeWithText(question).assertExists()
    }
}
