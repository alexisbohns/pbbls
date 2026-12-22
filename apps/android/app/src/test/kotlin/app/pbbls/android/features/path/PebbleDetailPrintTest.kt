package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.card.MARK_PRINT_TAG
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.FakeVoiceRepository
import app.pbbls.android.testing.LooperTimeSource
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The completion on the read page (moment objects, iOS `MarkPrint`), on the test clock and on semantics alone: the refresh
 * that brings a bare moment's pebble keeps the object in place, silent and untouchable, while the mark prints onto it, and
 * the page lands on the pebble, recto up, and the ViewModel is told it was shown; with one tick at the press, none for
 * `classic`, under reduced motion or in a crossfade; into an object first brought into view from under the fold; and after
 * leaving mid-print and coming back.
 *
 * Robolectric's legacy graphics on purpose, with no `@GraphicsMode(NATIVE)`: drawn natively, a print (frames still
 * rendering when a test ended) blanked a later pixel test in the same JVM (`DomainPostmarkPixelTest`), even with the last
 * frame flushed. Nothing here reads a pixel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi")
class PebbleDetailPrintTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val machines by lazy {
        val main = Dispatchers.Main.immediate
        FakeVoiceMachineFactory(VoiceFileStore(folder.root, main, System::currentTimeMillis), FakeVoiceRepository(), main, LooperTimeSource)
    }

    private val haptics = mutableListOf<TapHaptic>()

    @Before
    fun fullMotion() {
        motion(1f)
    }

    private fun motion(scale: Float) {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private fun snapAspect(): SnapAspectCache {
        val scope = CoroutineScope(SupervisorJob())
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return SnapAspectCache(
            urls = SnapURLCache(provider, scope, nowMillis = { 0L }),
            scope = scope,
            decoder = SnapBoundsDecoder { null },
        )
    }

    private val cta get() = context.getString(R.string.complete_cta)
    private val versoHeading
        get() = hasContentDescription(context.getString(R.string.card_verso_heading), substring = true) and isHeading()
    private val isImage = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)
    private val pageObject get() = isHeading() and isImage

    /** Reduced motion: straight to the end state, with nothing felt. */
    @Test
    fun `under reduced motion the pebble is there at once, recto up, with no tick`() {
        motion(0f)
        val vm = completedOnScreen()
        compose.mainClock.advanceTimeBy(FRAMES_MS)

        assertLanded(vm)
        assertTrue(haptics.isEmpty())
    }

    /** Past the press (720 ms), short of the landing (1200 ms): a print, not a 250 ms crossfade, is still running. */
    @Test
    fun `the mark prints through the press, ticks once and lands recto up`() {
        val vm = completedOnScreen()
        compose.mainClock.advanceTimeBy(BEFORE_THE_PRESS_MS)
        assertPrinting(vm)
        assertTrue("felt before the press", haptics.isEmpty())
        compose.mainClock.advanceTimeBy(PAST_THE_PRESS_MS - BEFORE_THE_PRESS_MS)
        assertPrinting(vm)
        assertEquals(listOf(TapHaptic.SELECTION), haptics)

        finish()

        assertLanded(vm)
        assertEquals(listOf(TapHaptic.SELECTION), haptics)
    }

    /** The pebble's object says it arrived, once: a polite live region that goes after a second. */
    @Test
    fun `the landed object is a live region for a moment`() {
        val vm = completedOnScreen()
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)
        assertLanded(vm)
        compose.onNode(pageObject).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))

        compose.mainClock.advanceTimeBy(PAST_THE_HOLD_MS)

        compose.onNode(pageObject).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
    }

    /** A chosen `classic` carries no mark: nothing presses, and its words show once, on its card. */
    @Test
    fun `a classic pebble prints with no tick and lands on its card`() {
        val vm = completedOnScreen(description = WORDS, pebble = UiFixtures.momentPebble().copy(skin = "classic"))
        compose.mainClock.advanceTimeBy(PAST_THE_PRESS_MS)
        assertPrinting(vm)

        finish()

        assertFalse(vm.completing)
        compose.onNodeWithTag(MARK_PRINT_TAG).assertDoesNotExist()
        compose.onAllNodes(hasText(WORDS)).assertCountEquals(1)
        assertTrue(haptics.isEmpty())
    }

    /** An object the view cannot hold crossfades, as under reduced motion: no tick. */
    @Test
    @Config(qualifiers = "w390dp-h260dp-xhdpi")
    fun `an object taller than the view crossfades with no tick`() {
        val vm = completedOnScreen()
        compose.mainClock.advanceTimeBy(CROSSFADED_MS)

        assertFalse(vm.completing)
        compose.onNodeWithTag(MARK_PRINT_TAG).assertDoesNotExist()
        assertTrue(haptics.isEmpty())
    }

    /**
     * A bare moment read to its call, far under the fold, its object (what the mark prints onto) scrolled off above (the
     * resume could also land there): the page scrolls the object into view and prints on it, a print still running where a
     * quarter-second crossfade would long be over.
     */
    @Test
    fun `an object scrolled off is brought into view and printed on`() {
        val vm = completedOnScreen(description = LONG_DESCRIPTION, readToTheCall = true)
        compose.mainClock.advanceTimeBy(PAST_THE_PRESS_MS)
        assertPrinting(vm)

        finish()

        assertLanded(vm)
        compose.onNode(pageObject).assertIsDisplayed()
        assertEquals(listOf(TapHaptic.SELECTION), haptics)
    }

    @Test
    fun `the page takes no touch and its menu is off while the mark prints`() {
        val vm = completedOnScreen(description = LONG_DESCRIPTION)
        compose.mainClock.advanceTimeBy(PART_WAY_MS)
        assertPrinting(vm)
        val before = objectTop()

        compose.onRoot().performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(FRAMES_MS)

        assertEquals("the page scrolled mid-print", before, objectTop(), .5f)
        compose.onNodeWithContentDescription(context.getString(R.string.more_actions_a11y)).assertIsNotEnabled()
    }

    private fun objectTop(): Float =
        compose
            .onAllNodes(isImage, useUnmergedTree = true)[0]
            .getUnclippedBoundsInRoot()
            .top.value

    /**
     * Leaving mid-print (Edit pebble, another tab) and coming back lands at rest. The screen
     * is disposed under a saveable holder, as Nav3 holds an entry, and its cancelled print
     * gets to run before the return: a write it made on its way out would reach the saved
     * state and replay the print. (`StateRestorationTester` cannot stand in: with the clock
     * held its save and restore land in one frame and nothing is disposed; with the clock
     * free the print finishes first.) A configuration change restores from a Bundle, a copy
     * no late write reaches, so this is the stricter case.
     */
    @Test
    fun `a recreation mid-print lands at rest`() {
        var shown by mutableStateOf(true)
        val vm =
            completedOnScreen { content ->
                val holder = rememberSaveableStateHolder()
                if (shown) holder.SaveableStateProvider("detail") { content() }
            }
        compose.mainClock.advanceTimeBy(PART_WAY_MS)
        assertPrinting(vm)

        compose.runOnIdle { shown = false }
        compose.mainClock.advanceTimeBy(FRAMES_MS)
        compose.waitForIdle()
        assertTrue(vm.completing)

        compose.runOnIdle { shown = true }
        // Held clock: idle applies the return, one frame composes it, then a few more run it.
        // A print replayed from 0 would still be composed here; a free clock would let a
        // replay finish and pass.
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FRAMES_MS)
        compose.onNodeWithTag(MARK_PRINT_TAG).assertDoesNotExist()

        finish()
        assertLanded(vm)
        assertTrue(haptics.isEmpty())
    }

    /** The print's end is the only thing that clears it: coming back after it prints nothing again. */
    @Test
    fun `a finished print is not replayed on return`() {
        var shown by mutableStateOf(true)
        val vm =
            completedOnScreen { content ->
                val holder = rememberSaveableStateHolder()
                if (shown) holder.SaveableStateProvider("detail") { content() }
            }
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)
        assertLanded(vm)

        compose.runOnIdle { shown = false }
        compose.mainClock.advanceTimeBy(FRAMES_MS)
        compose.runOnIdle { shown = true }
        compose.mainClock.advanceTimeBy(FRAMES_MS)

        compose.onNodeWithTag(MARK_PRINT_TAG).assertDoesNotExist()
        assertEquals(listOf(TapHaptic.SELECTION), haptics)
    }

    /** A bare moment on screen inside [host], then the resume after Complete finds its pebble; the clock is held. */
    private fun completedOnScreen(
        description: String? = null,
        voice: VoiceNote? = null,
        pebble: MomentPebble = UiFixtures.momentPebble(),
        readToTheCall: Boolean = false,
        host: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ): PebbleDetailViewModel {
        val bare = UiFixtures.momentDetail(id = "m1", description = description, pebble = null, voice = voice)
        val service = FakeMomentReadService(moments = mapOf("m1" to bare))
        val vm =
            PebbleDetailViewModel(
                service,
                FakeMomentWriteService(),
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                snapAspect(),
                machines,
                HapticsPreference(inMemorySettings()),
                PathChanges(),
                PathSeeds(),
            )
        compose.setContent {
            host {
                PebblesTheme {
                    PebblesTestHarness {
                        PebbleDetailScreen(momentId = "m1", viewModel = vm, haptics = { haptics += it })
                    }
                }
            }
        }
        compose.onNodeWithText(cta).assertExists()
        if (readToTheCall) compose.onNodeWithText(cta).performScrollTo()

        compose.mainClock.autoAdvance = false
        service.moments = mapOf("m1" to UiFixtures.momentDetail(id = "m1", description = description, voice = voice, pebble = pebble))
        // The resume after Complete: the composition's own was the first.
        compose.runOnIdle { vm.onResumed() }
        return vm
    }

    private fun finish() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /**
     * The voice's machine is on the bare page and, printing in, under the object: neither takes a press while the mark
     * prints. The keys are found in the unmerged tree, where they stay though the layers are silent, and pressed
     * where they are drawn.
     */
    @Test
    fun `while the mark prints over a bare page with a voice, no machine takes a press`() {
        val note = VoiceNote(id = "voice-1", storagePath = "user-1/voice-1/voice.m4a", durationMs = 12_000)
        val vm = completedOnScreen(voice = note)
        compose.mainClock.advanceTimeBy(PART_WAY_MS)
        assertPrinting(vm)

        val play = context.getString(R.string.voice_key_play)
        val keys =
            compose
                .onAllNodes(hasContentDescription(play, substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes()
        assertTrue("the page's machine and the pebble's are both there", keys.size >= 2)
        keys.forEach { key ->
            compose.onRoot().performTouchInput { click(key.boundsInRoot.center) }
        }
        compose.mainClock.advanceTimeBy(FRAMES_MS)
        assertEquals(VoicePlayerState.Idle, vm.player.state.value)
        assertTrue(machines.fetcher.urls.isEmpty())
    }

    /** Mid-print: the page is silent and its call to action out of reach. */
    private fun assertPrinting(vm: PebbleDetailViewModel) {
        assertTrue(vm.completing)
        compose.onNodeWithTag(MARK_PRINT_TAG).assertExists()
        compose.onNodeWithText(cta).assertDoesNotExist()
        compose.onNode(pageObject).assertDoesNotExist()
    }

    /** The pebble at rest, recto up: its object is read, its verso is not, and the bare place is gone. */
    private fun assertLanded(vm: PebbleDetailViewModel) {
        assertFalse(vm.completing)
        compose.onNodeWithTag(MARK_PRINT_TAG).assertDoesNotExist()
        compose.onNodeWithText(cta).assertDoesNotExist()
        compose.onNode(versoHeading).assertDoesNotExist()
        compose.onNode(pageObject).assertExists()
    }

    private val PebbleDetailViewModel.completing: Boolean
        get() = (uiState.value as PebbleDetailUiState.Content).completing

    private companion object {
        const val PART_WAY_MS = 300L
        const val BEFORE_THE_PRESS_MS = 500L
        const val PAST_THE_PRESS_MS = 900L
        const val CROSSFADED_MS = 600L
        const val PAST_THE_END_MS = 1_500L
        const val PAST_THE_HOLD_MS = 1_200L
        const val FRAMES_MS = 100L
        const val WORDS = "Coffee with Ana before the train."

        /** Enough words to push the call a few screens under the fold, and the object off above it. */
        val LONG_DESCRIPTION = List(60) { "A line of the moment's words, number $it." }.joinToString("\n")
    }
}
