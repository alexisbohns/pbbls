package app.pbbls.android.features.path

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SharedPebbleLink
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.FakeVoiceRepository
import app.pbbls.android.testing.LooperTimeSource
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.fakeShowing
import app.pbbls.android.testing.fakeWhoWasThere
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * A moment's voice on its opened page, over a real activity: what the ViewModel cannot see by itself, which is the
 * screen leaving, the app going and a rotation, and the keys a person presses (#1729).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi")
class PebbleDetailVoiceTest {
    @get:Rule(order = 0)
    val folder = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val note = VoiceNote(id = "voice-1", storagePath = "user-1/voice-1/voice.m4a", durationMs = 12_000)
    private lateinit var machines: FakeVoiceMachineFactory
    private lateinit var service: FakeMomentReadService
    private lateinit var viewModel: PebbleDetailViewModel
    private lateinit var activity: ActivityController<ComponentActivity>
    private var edits = 0
    private var backs = 0

    @Before
    fun launch() {
        // Reduced motion: the tape's frame loop would keep the test clock from ever being idle.
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val main = Dispatchers.Main.immediate
        machines =
            FakeVoiceMachineFactory(
                VoiceFileStore(folder.root, main, System::currentTimeMillis),
                FakeVoiceRepository(),
                main,
                LooperTimeSource,
            )
        service = FakeMomentReadService(moments = mapOf("m1" to voiceOnly()))
        val scope = CoroutineScope(SupervisorJob())
        viewModel =
            PebbleDetailViewModel(
                service,
                FakeMomentWriteService(),
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                SnapAspectCache(
                    urls =
                        SnapURLCache(
                            object : SignedUrlProviding {
                                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
                            },
                            scope,
                            nowMillis = { 0L },
                        ),
                    scope = scope,
                    decoder = SnapBoundsDecoder { null },
                ),
                machines,
                HapticsPreference(inMemorySettings()),
                PathChanges(),
                PathSeeds(),
                FakeReferenceDataService(),
                main,
            )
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

    /** A moment with a voice and neither a name nor a photo, with no pebble yet. */
    private fun voiceOnly(pebble: Boolean = false): MomentDetail =
        UiFixtures.momentDetail(
            id = "m1",
            name = null,
            pebble = if (pebble) UiFixtures.momentPebble() else null,
            voice = note,
        )

    private fun show() {
        activity.create()
        activity.get().setContent {
            PebblesTheme {
                PebblesTestHarness {
                    PebbleDetailScreen(
                        momentId = "m1",
                        viewModel = viewModel,
                        sharing = fakeSharing(),
                        showing = fakeShowing(),
                        people = fakeWhoWasThere(),
                        onEditMoment = { edits += 1 },
                        onBack = { backs += 1 },
                    )
                }
            }
        }
        activity
            .start()
            .postCreate(null)
            .resume()
            .visible()
        compose.waitForIdle()
        pass(1)
    }

    private fun pass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        compose.waitForIdle()
    }

    private fun key(id: Int) = compose.onNodeWithContentDescription(app.getString(id), substring = true)

    private val state get() = viewModel.player.state.value
    private val untitled get() = app.getString(R.string.path_spine_untitled)

    // ---- A moment with only a voice ----

    @Test
    fun `a voice-only moment's page reads untitled, offers its voice, and fetches nothing yet`() {
        // The bare page's object says it: the moment has no name.
        compose.onNodeWithContentDescription(untitled, substring = true, ignoreCase = true).assertExists()
        key(R.string.voice_key_play).assertExists()
        compose.onNodeWithText(app.getString(R.string.complete_cta)).assertExists()
        assertTrue(machines.fetcher.urls.isEmpty())
        assertEquals(VoicePlayerState.Idle, state)
    }

    @Test
    fun `a press on play loads the stored voice, then plays it`() {
        key(R.string.voice_key_play).performClick()
        pass(1)
        assertEquals(1, machines.fetcher.urls.size)
        assertEquals(VoicePlayerState.Playing, state)
        key(R.string.voice_key_pause).assertExists()
    }

    @Test
    fun `offline says so under the machine, the rest of the page works, and play tries again`() {
        machines.fetcher.results.add(IOException("offline"))
        key(R.string.voice_key_play).performClick()
        pass(1)
        assertEquals(VoicePlayerState.Unavailable, state)
        assertEquals("one press is one try", 1, machines.fetcher.urls.size)
        compose.onNodeWithText(app.getString(R.string.voice_unavailable)).assertExists()
        compose.onNodeWithText(app.getString(R.string.complete_cta)).assertExists()

        key(R.string.voice_key_play).performClick()
        pass(1)
        compose.onNodeWithText(app.getString(R.string.voice_unavailable)).assertDoesNotExist()
        assertEquals(2, machines.fetcher.urls.size)
        assertEquals(VoicePlayerState.Playing, state)
    }

    // ---- A pebble's page ----

    @Test
    fun `a pebble's page has the machine below its card, and one without a voice has none`() {
        service.moments = mapOf("m1" to voiceOnly(pebble = true))
        viewModel.retry()
        pass(1)
        key(R.string.voice_key_play).assertExists()

        service.moments = mapOf("m1" to UiFixtures.momentDetail(id = "m1", voice = null))
        viewModel.retry()
        pass(1)
        compose.onNodeWithContentDescription(app.getString(R.string.voice_key_play), substring = true).assertDoesNotExist()
    }

    // ---- Where it stops ----

    private fun play() {
        key(R.string.voice_key_play).performClick()
        pass(1)
        assertEquals(VoicePlayerState.Playing, state)
    }

    @Test
    fun `a rotation does not stop it`() {
        play()
        val engine = machines.engines.last
        activity.recreate()
        activity.get().setContent {
            PebblesTheme {
                PebblesTestHarness {
                    PebbleDetailScreen(
                        momentId = "m1",
                        viewModel = viewModel,
                        sharing = fakeSharing(),
                        showing = fakeShowing(),
                        people = fakeWhoWasThere(),
                    )
                }
            }
        }
        pass(2)
        assertEquals(VoicePlayerState.Playing, state)
        assertTrue(engine.isPlaying)
        key(R.string.voice_key_pause).assertExists()
    }

    @Test
    fun `the app going stops it, and coming back does not start it again`() {
        play()
        activity.pause().stop()
        pass(1)
        assertEquals(VoicePlayerState.Ready, state)
        assertFalse(machines.engines.last.isPlaying)
        activity.start().resume()
        pass(1)
        assertEquals(VoicePlayerState.Ready, state)
    }

    @Test
    fun `leaving the page stops it`() {
        play()
        activity.get().setContent { PebblesTheme { PebblesTestHarness {} } }
        pass(1)
        assertFalse(machines.engines.last.isPlaying)
    }

    /** The page stays composed while it slides away: the voice must not go on under the Path. */
    @Test
    fun `back stops it at once, before the page is gone`() {
        play()
        compose.onNodeWithContentDescription(app.getString(R.string.profile_back_a11y)).performClick()
        assertEquals(1, backs)
        assertFalse(machines.engines.last.isPlaying)
        assertEquals(VoicePlayerState.Ready, state)
    }

    @Test
    fun `opening Edit moment stops it`() {
        play()
        compose.onNodeWithContentDescription(app.getString(R.string.more_actions_a11y)).performClick()
        compose.onNodeWithText(app.getString(R.string.edit_moment)).performClick()
        pass(1)
        assertEquals(1, edits)
        assertEquals(VoicePlayerState.Ready, state)
    }

    @Test
    fun `sharing from the menu stops it and offers the pebble's link`() {
        val pebble = UiFixtures.momentPebble()
        service.moments = mapOf("m1" to voiceOnly().copy(pebble = pebble).withSharing(MomentSharing.of(MomentAudience.PUBLIC)))
        viewModel.retry()
        pass(1)
        play()

        compose.onNodeWithContentDescription(app.getString(R.string.more_actions_a11y)).performClick()
        compose.onNodeWithText(app.getString(R.string.pebble_share)).performClick()
        pass(1)

        assertEquals(VoicePlayerState.Ready, state)
        val chooser = requireNotNull(shadowOf(app).nextStartedActivity) { "no chooser" }
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = requireNotNull(chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(SharedPebbleLink.url(pebble.id), send.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `Make it a pebble stops it`() {
        play()
        compose.onNodeWithText(app.getString(R.string.complete_cta)).performScrollTo().performClick()
        pass(1)
        assertEquals(VoicePlayerState.Ready, state)
    }

    private fun askToDelete() {
        compose.onNodeWithContentDescription(app.getString(R.string.more_actions_a11y)).performClick()
        compose.onNodeWithText(app.getString(R.string.action_delete)).performClick()
        pass(1)
    }

    private fun cancelDelete() {
        compose.onNodeWithText(app.getString(R.string.action_cancel)).performClick()
        pass(1)
    }

    @Test
    fun `the delete dialog opening stops it, and cancelled, play works again`() {
        play()
        askToDelete()
        assertEquals(VoicePlayerState.Ready, state)
        cancelDelete()
        assertEquals("nothing plays by itself", VoicePlayerState.Ready, state)
        play()
        assertEquals("the copy it has is played again", 1, machines.fetcher.urls.size)
    }

    @Test
    fun `the delete dialog opening over a load, and cancelled, leaves a play key that loads again`() {
        machines.fetcher.gate = CompletableDeferred()
        key(R.string.voice_key_play).performClick()
        pass(1)
        assertEquals(VoicePlayerState.Loading, state)
        askToDelete()
        assertEquals(VoicePlayerState.Idle, state)
        machines.fetcher.gate = null
        cancelDelete()
        assertEquals(VoicePlayerState.Idle, state)
        play()
        assertEquals(2, machines.fetcher.urls.size)
    }
}
