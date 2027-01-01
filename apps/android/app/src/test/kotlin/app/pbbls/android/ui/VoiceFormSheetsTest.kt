package app.pbbls.android.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.voice.VoiceFormController
import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import app.pbbls.android.features.path.voice.VoiceFormSheets
import app.pbbls.android.features.path.voice.VoiceRecorderStage
import app.pbbls.android.features.path.voice.VoiceTimeFormat
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.FakeVoiceMicrophone
import app.pbbls.android.testing.FakeVoiceRepository
import app.pbbls.android.testing.LooperTimeSource
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.util.Locale

/**
 * The voice sheets over a real activity: what the controller cannot see by itself, which is the app leaving, a
 * rotation, back, the permission dialog and the trip to the settings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-port-420dpi", sdk = [PIXEL_TEST_SDK])
class VoiceFormSheetsTest {
    /** Stands for a form's ViewModel: what it holds outlives a rotation. */
    class FormHolder : ViewModel() {
        lateinit var controller: VoiceFormController

        override fun onCleared() = controller.release()
    }

    @get:Rule(order = 0)
    val folder = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val microphone = FakeVoiceMicrophone()
    private val repo = FakeVoiceRepository()
    private lateinit var machines: FakeVoiceMachineFactory
    private lateinit var controllers: VoiceFormControllerFactory
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var form: VoiceFormController
    private var keepsAtOnce = false

    /** What the page was told that the sheet over it says. */
    private val says = mutableListOf<Int?>()

    @Before
    fun launch() {
        // Reduced motion: the tape's frame loop would keep the test clock from ever being idle.
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val main = Dispatchers.Main.immediate
        val files = VoiceFileStore(folder.root, main, System::currentTimeMillis)
        machines = FakeVoiceMachineFactory(files, repo, io = main, timeSource = LooperTimeSource)
        controllers = VoiceFormControllerFactory(machines, microphone, repo, CoroutineScope(SupervisorJob() + main))
        activity = Robolectric.buildActivity(ComponentActivity::class.java)
        show()
    }

    @After
    fun close() {
        activity
            .pause()
            .stop()
            .destroy()
    }

    /** Sets the form's content in the activity there is, as its `onCreate` would. */
    private fun show() {
        activity.create()
        val holder = ViewModelProvider(activity.get())[FormHolder::class.java]
        if (!::form.isInitialized) {
            form = controllers.create(holder.viewModelScope, { "user-1" }, { false }, { keepsAtOnce })
            holder.controller = form
        }
        activity.get().setContent {
            PebblesTheme {
                TextButton(onClick = form::openRecorder) { Text("add") }
                VoiceFormSheets(form, hapticsOn = { false }, onSays = { says += it })
            }
        }
        activity
            .start()
            .postCreate(null)
            .resume()
            .visible()
        compose.waitForIdle()
    }

    /** A rotation: the activity is destroyed and made again, and its ViewModels stay. */
    private fun rotate() {
        activity.recreate()
        activity.get().setContent {
            PebblesTheme { VoiceFormSheets(form, hapticsOn = { false }) }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = compose.onNodeWithText(app.getString(id))

    private fun key(id: Int) = compose.onNodeWithContentDescription(app.getString(id))

    private fun pass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        compose.waitForIdle()
    }

    private fun record(seconds: Long = 5) {
        compose.onNodeWithText("add").performClick()
        key(R.string.voice_key_record).performClick()
        pass(seconds)
        assertEquals(VoiceRecorderStage.RECORDING, form.state.value.stage)
    }

    private fun finishTake() {
        key(R.string.voice_key_stop).performClick()
        pass(1)
        assertEquals(VoiceRecorderStage.REVIEW, form.state.value.stage)
    }

    private val answers get() = shadowOf(activity.get())

    private fun answerPermission(granted: Boolean) {
        val request = answers.lastRequestedPermission
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), request.requestedPermissions.toList())
        microphone.isAllowed = granted
        val result = if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        compose.runOnUiThread {
            activity.get().onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(result))
        }
        compose.waitForIdle()
    }

    private fun leaveAndReturn(meanwhile: () -> Unit = {}) {
        activity.pause().stop()
        pass(1)
        meanwhile()
        activity.start().resume()
        compose.waitForIdle()
    }

    @Test
    fun `a rotation during a take changes nothing to it`() {
        record()
        rotate()
        pass(3)
        assertEquals(VoiceRecorderStage.RECORDING, form.state.value.stage)
        assertEquals(1, machines.captures.size)
        key(R.string.voice_key_stop).assertExists()
    }

    /** What TalkBack is told of the take, without being asked: null until there is something to say. */
    private fun announced(): String? =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
            .fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.single() }
            .singleOrNull()

    private fun ready(seconds: Int) = app.getString(R.string.voice_take_ready_a11y, VoiceTimeFormat.spoken(seconds * 1_000, Locale.ENGLISH))

    @Test
    fun `TalkBack hears that a stopped take is ready and how long it is, and nothing while it records`() {
        machines.capture.recordedMs = 12_600
        compose.onNodeWithText("add").performClick()
        compose.waitForIdle()
        // There before it has something to say: TalkBack reads a live region that changes, not one that appears.
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
        assertNull(announced())
        key(R.string.voice_key_record).performClick()
        repeat(12) {
            pass(1)
            assertNull(announced())
        }
        finishTake()
        // As the machine counts it, to the nearest second.
        assertEquals(ready(seconds = 13), announced())
        // Listening to it says nothing more.
        compose.onNodeWithContentDescription(app.getString(R.string.voice_key_play), substring = true).performClick()
        pass(1)
        assertEquals(ready(seconds = 13), announced())
        key(R.string.voice_key_redo).performClick()
        compose.waitForIdle()
        assertNull(announced())
    }

    @Test
    fun `TalkBack hears of a take the minute ended, and of one the app's leaving ended`() {
        machines.capture.recordedMs = 60_000
        record(seconds = 59)
        pass(2)
        assertEquals(VoiceRecorderStage.REVIEW, form.state.value.stage)
        assertEquals(ready(seconds = 60), announced())

        key(R.string.voice_key_redo).performClick()
        machines.capture.recordedMs = 5_000
        key(R.string.voice_key_record).performClick()
        pass(5)
        leaveAndReturn()
        assertEquals(ready(seconds = 5), announced())
    }

    @Test
    fun `leaving the app ends the take and keeps it`() {
        record()
        leaveAndReturn()
        assertEquals(VoiceRecorderStage.REVIEW, form.state.value.stage)
        text(R.string.voice_keep).assertIsEnabled()
    }

    @Test
    fun `back while recording does nothing, and back over a take asks`() {
        record()
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(VoiceRecorderStage.RECORDING, form.state.value.stage)
        text(R.string.voice_discard_title).assertDoesNotExist()
        text(R.string.voice_keep).assertIsNotEnabled()

        finishTake()
        Espresso.pressBack()
        compose.waitForIdle()
        text(R.string.voice_discard_title).assertExists()
        text(R.string.voice_discard).performClick()
        compose.waitForIdle()
        text(R.string.voice_recorder_title).assertDoesNotExist()
        assertTrue(folder.root.walk().none { it.isFile })
    }

    @Test
    fun `back with nothing recorded closes the sheet`() {
        compose.onNodeWithText("add").performClick()
        text(R.string.voice_recorder_title).assertExists()
        Espresso.pressBack()
        compose.waitForIdle()
        text(R.string.voice_recorder_title).assertDoesNotExist()
        assertNull(form.state.value.sheet)
    }

    @Test
    fun `keep closes the sheet, and recording again opens the recorder once the listening sheet is gone`() {
        record()
        finishTake()
        text(R.string.voice_keep).performClick()
        compose.waitForIdle()
        text(R.string.voice_recorder_title).assertDoesNotExist()
        assertEquals(1, repo.uploads.size)

        compose.runOnUiThread(form::openListening)
        compose.waitForIdle()
        text(R.string.voice_done).assertExists()
        key(R.string.voice_key_redo).performClick()
        text(R.string.voice_redo_title).assertExists()
        text(R.string.voice_key_redo).performClick()
        compose.waitForIdle()
        text(R.string.voice_done).assertDoesNotExist()
        text(R.string.voice_recorder_title).assertExists()
    }

    /** Only then: a voice in Storage may still fail to join its moment, and the sheet has no line for that. */
    @Test
    fun `the page is told that the sheet says a failed upload, while it does`() {
        repo.uploadResults += List(2) { IOException("offline") }
        record()
        finishTake()
        text(R.string.voice_keep).performClick()
        pass(3)
        compose.runOnUiThread(form::openListening)
        compose.waitForIdle()
        text(R.string.voice_upload_failed).assertExists()
        assertEquals(R.string.voice_save_error_failed, says.last())
        text(R.string.voice_retry).performClick()
        pass(1)
        text(R.string.voice_upload_failed).assertDoesNotExist()
        text(R.string.voice_done).assertExists()
        assertEquals("it is in Storage", null, says.last())
    }

    @Test
    fun `the sheet of a failed upload says nothing more once it is gone`() {
        repo.uploadResults += List(2) { IOException("offline") }
        record()
        finishTake()
        text(R.string.voice_keep).performClick()
        pass(3)
        compose.runOnUiThread(form::openListening)
        compose.waitForIdle()
        text(R.string.voice_done).performClick()
        compose.waitForIdle()
        text(R.string.voice_done).assertDoesNotExist()
        assertEquals(listOf(R.string.voice_save_error_failed, null), says.takeLast(2))
    }

    @Test
    fun `offline, a press on play is one try`() {
        compose.runOnUiThread {
            form.seedExisting(VoiceNote("old", "user-1/old/voice.m4a", 42_000))
            form.openListening()
        }
        compose.waitForIdle()
        machines.fetcher.results.add(IOException("offline"))
        compose.onNodeWithContentDescription(app.getString(R.string.voice_key_play), substring = true).performClick()
        compose.waitForIdle()
        text(R.string.voice_unavailable).assertExists()
        assertEquals(1, machines.fetcher.urls.size)
    }

    @Test
    fun `a refusal shows why and opens this app's settings, and coming back allowed gives the record key back`() {
        microphone.isAllowed = false
        compose.onNodeWithText("add").performClick()
        compose.waitForIdle()
        answerPermission(granted = false)
        text(R.string.voice_denied).assertExists()
        text(R.string.voice_keep).assertDoesNotExist()

        text(R.string.voice_open_settings).performClick()
        val intent: Intent = answers.nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)

        leaveAndReturn { microphone.isAllowed = true }
        text(R.string.voice_denied).assertDoesNotExist()
        key(R.string.voice_key_record).assertExists()
        assertEquals("nothing records by itself", 0, machines.capture.beginCalls)
    }

    @Test
    fun `allowing the microphone waits for the record key`() {
        microphone.isAllowed = false
        compose.onNodeWithText("add").performClick()
        compose.waitForIdle()
        answerPermission(granted = true)
        pass(2)
        assertEquals(VoiceRecorderStage.READY, form.state.value.stage)
        key(R.string.voice_key_record).performClick()
        pass(2)
        assertEquals(VoiceRecorderStage.RECORDING, form.state.value.stage)
    }

    @Test
    fun `a take kept at once has no Keep, says that it is kept, and its stop closes the sheet`() {
        keepsAtOnce = true
        record()
        text(R.string.voice_keep).assertDoesNotExist()
        text(R.string.voice_prompt_at_once).assertExists()
        key(R.string.voice_key_stop).performClick()
        pass(1)
        assertNull(form.state.value.sheet)
        text(R.string.voice_recorder_title).assertDoesNotExist()
        assertEquals(1, repo.uploads.size)
    }

    /** It has no time left to say it: the page is told nothing, and says it by itself. */
    @Test
    fun `an upload that fails as the listening sheet leaves is not said to be the sheet's`() {
        repo.uploadResults += List(2) { IOException("offline") }
        val gate = CompletableDeferred<Unit>()
        repo.onUpload = { gate.await() }
        record()
        finishTake()
        text(R.string.voice_keep).performClick()
        pass(1)
        compose.runOnUiThread(form::openListening)
        compose.waitForIdle()
        text(R.string.voice_done).assertExists()
        says.clear()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread(form::closeListening)
        compose.mainClock.advanceTimeByFrame()
        gate.complete(Unit)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        compose.mainClock.advanceTimeByFrame()
        text(R.string.voice_done).assertExists()
        text(R.string.voice_upload_failed).assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(emptyList<Int?>(), says.filterNotNull())
    }

    /** Confirmed, the question takes the sheet away; put aside, the sheet says it. */
    @Test
    fun `an upload that fails under the sheet's question is the sheet's only once the question is put aside`() {
        repo.uploadResults += List(2) { IOException("offline") }
        val gate = CompletableDeferred<Unit>()
        repo.onUpload = { gate.await() }
        record()
        finishTake()
        text(R.string.voice_keep).performClick()
        pass(1)
        compose.runOnUiThread(form::openListening)
        compose.waitForIdle()
        key(R.string.voice_key_redo).performClick()
        text(R.string.voice_redo_title).assertExists()
        gate.complete(Unit)
        pass(3)
        assertNull(says.last())
        compose.runOnUiThread(form::dismissQuestion)
        compose.waitForIdle()
        assertEquals(R.string.voice_save_error_failed, says.last())
    }
}
