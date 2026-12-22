package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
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
import androidx.test.platform.app.InstrumentationRegistry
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
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.card.MARK_PRINT_TAG
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
import app.pbbls.android.features.path.card.block.WaxSealImages
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServices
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    /** With TalkBack on, focus moves to the block's stone, which says once that the pebble arrived. */
    @Test
    @Config(qualifiers = "fr-rFR-w390dp-h800dp-xhdpi")
    fun `the landed block takes TalkBack to its stone and says so for a moment`() {
        touchExploration()
        val vm = completedOnScreen()
        compose.onNodeWithText("Émotion", substring = true, useUnmergedTree = true).assertExists()
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)
        assertLanded(vm)

        compose.onAllNodes(hasContentDescription("?", substring = true)).assertCountEquals(0)
        val stone = compose.onNode(announced)
        stone.assertIsFocused()
        stone.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNode(pageObject).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))

        compose.mainClock.advanceTimeBy(PAST_THE_HOLD_MS)

        compose.onNode(announced).assertDoesNotExist()
        compose.onAllNodes(liveRegion).assertCountEquals(0)
    }

    /** The stone keeps the focus it was given: a node that stops being focusable sends it to the top (Back). */
    @Test
    fun `after the hold the stone keeps TalkBack's focus, outside touch mode too`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        touchExploration()
        completedOnScreen()
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)
        compose.onNode(announced).assertIsFocused()

        compose.mainClock.advanceTimeBy(PAST_THE_HOLD_MS)

        compose.onNode(announced).assertDoesNotExist()
        compose.onAllNodes(liveRegion).assertCountEquals(0)
        compose.onNodeWithContentDescription(context.getString(R.string.profile_back_a11y)).assertIsNotFocused()
        compose.onNode(isFocused()).assert(hasAnyAncestor(hasTestTag(PEBBLE_BLOCK_TAG)))
    }

    /** The empty box is under the print as it was at rest, and takes no tap there. */
    @Test
    fun `a tap on the empty block mid-print opens nothing`() {
        var opened = 0
        val vm = completedOnScreen(onComplete = { opened++ })
        compose.mainClock.advanceTimeBy(PART_WAY_MS)
        assertPrinting(vm)

        // Both boxes are silent: found in the unmerged tree, the bare one first, and pressed where it is drawn.
        val empty = compose.onAllNodes(hasTestTag(PEBBLE_BLOCK_TAG), useUnmergedTree = true).fetchSemanticsNodes().first()
        compose.onRoot().performTouchInput { click(empty.boundsInRoot.center) }
        compose.mainClock.advanceTimeBy(FRAMES_MS)

        assertEquals(0, opened)
    }

    /** Without TalkBack nothing is focused, so the page is not scrolled away from the object. */
    @Test
    fun `without TalkBack the landed block is said but takes no focus, and the page stays`() {
        val vm = completedOnScreen()
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)
        assertLanded(vm)

        compose.onNode(announced).assertExists()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
        assertEquals(0f, scrolled(), 0f)
    }

    @Test
    fun `a classic pebble's landing is said by the block, not by its title`() {
        val vm = completedOnScreen(pebble = UiFixtures.momentPebble().copy(skin = "classic"))
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)

        assertFalse(vm.completing)
        compose.onAllNodes(liveRegion).assertCountEquals(1)
        compose.onNode(announced).assertExists()
    }

    @Test
    fun `under reduced motion the landing is said the same way`() {
        motion(0f)
        val vm = completedOnScreen()
        compose.mainClock.advanceTimeBy(FRAMES_MS)
        assertLanded(vm)

        compose.onNode(announced).assertExists()
    }

    private val liveRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    /** The stone's cell while it says that the pebble arrived. */
    private val announced
        get() = hasContentDescription("${context.getString(R.string.pebble_block_announce)}. ", substring = true)

    private fun touchExploration() {
        shadowOf(context.getSystemService(AccessibilityManager::class.java)).setTouchExplorationEnabled(true)
    }

    private fun scrolled(): Float =
        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()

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

    /** A drag that began before the pebble arrived has no hit on the print's own consumption: the scroll itself is off. */
    @Test
    fun `a finger already dragging when the print starts stops scrolling`() {
        val vm =
            completedOnScreen(description = LONG_DESCRIPTION) {
                compose.onRoot().performTouchInput {
                    down(center)
                    moveBy(Offset(0f, -FIRST_DRAG_PX))
                }
            }
        compose.mainClock.advanceTimeBy(PART_WAY_MS)
        assertPrinting(vm)
        val before = objectTop()

        repeat(5) { compose.onRoot().performTouchInput { moveBy(Offset(0f, -MORE_DRAG_PX)) } }
        compose.mainClock.advanceTimeBy(FRAMES_MS)

        assertEquals("the page scrolled mid-print", before, objectTop(), .5f)
        compose.onRoot().performTouchInput { up() }
    }

    @Test
    fun `the page scrolls again once the print has landed`() {
        val vm = completedOnScreen(description = LONG_DESCRIPTION)
        finish()
        assertLanded(vm)
        val before = objectTop()

        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()

        assertTrue("the page stayed put after the print", objectTop() < before)
    }

    /** Sharing sits with the menu, off while the mark prints (iOS: Share is in the disabled menu). */
    @Test
    fun `share is off while the mark prints`() {
        val share = hasContentDescription(context.getString(R.string.pebble_share_a11y))
        val vm = completedOnScreen(pebble = UiFixtures.momentPebble().copy(visibility = Visibility.PUBLIC))
        compose.mainClock.advanceTimeBy(PART_WAY_MS)
        assertPrinting(vm)
        compose.onNode(share).assertIsNotEnabled()

        finish()

        compose.onNode(share).assertIsEnabled()
    }

    /** Opened on the verso by the stone, the print lands recto up all the same; the next press turns the card. */
    @Test
    fun `a page asked for the verso lands recto up, and a new press turns it`() {
        var request by mutableIntStateOf(0)
        val vm = completedOnScreen(face = { CardFace.VERSO }, faceRequest = { request })
        finish()
        assertLanded(vm)

        compose.runOnIdle { request = 1 }
        compose.waitForIdle()

        compose.onNode(versoHeading).assertExists()
    }

    /** The object's top: the unsealed one, first of the two, read in the unmerged tree as the print is silent. */
    private fun objectTop(): Float =
        compose
            .onAllNodes(pageObject, useUnmergedTree = true)[0]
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
            completedOnScreen(
                host = { content ->
                    val holder = rememberSaveableStateHolder()
                    if (shown) holder.SaveableStateProvider("detail") { content() }
                },
            )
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
        compose.onNode(announced).assertExists()
        assertTrue(haptics.isEmpty())
    }

    /** The print's end is the only thing that clears it: coming back after it prints nothing again. */
    @Test
    fun `a finished print is not replayed on return`() {
        var shown by mutableStateOf(true)
        val vm =
            completedOnScreen(
                host = { content ->
                    val holder = rememberSaveableStateHolder()
                    if (shown) holder.SaveableStateProvider("detail") { content() }
                },
            )
        compose.mainClock.advanceTimeBy(PAST_THE_END_MS)
        assertLanded(vm)

        compose.runOnIdle { shown = false }
        compose.mainClock.advanceTimeBy(FRAMES_MS)
        compose.runOnIdle { shown = true }
        compose.mainClock.advanceTimeBy(FRAMES_MS)

        compose.onNodeWithTag(MARK_PRINT_TAG).assertDoesNotExist()
        assertEquals(listOf(TapHaptic.SELECTION), haptics)
    }

    /** The screen tells the ViewModel the block's seal size, so the seals are made before the page shows. */
    @Test
    fun `the page's seals cost no render when the block asks`() {
        WaxSealImages.forget()
        val domain = Domain("domain-1", "health", "Health", "Health", listOf(GlyphStroke("M 40,160 L 160,40", 6.0)), "0 0 200 200")
        val reference = FakeReferenceDataService(domains = listOf(domain))
        val moment = UiFixtures.momentDetail(id = "m1", pebble = UiFixtures.momentPebble())
        val vm =
            PebbleDetailViewModel(
                FakeMomentReadService(moments = mapOf("m1" to moment)),
                FakeMomentWriteService(),
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                snapAspect(),
                machines,
                HapticsPreference(inMemorySettings()),
                PathChanges(),
                PathSeeds(),
                reference,
                Dispatchers.Main.immediate,
            )
        val before = WaxSealImages.renders
        var atPublish: Int? = null
        CoroutineScope(Dispatchers.Unconfined).launch {
            vm.uiState.first { it is PebbleDetailUiState.Content }
            atPublish = WaxSealImages.renders - before
        }

        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(FakeServices(referenceData = reference)) {
                    PebbleDetailScreen(momentId = "m1", viewModel = vm)
                }
            }
        }
        compose.onNodeWithTag(PEBBLE_BLOCK_TAG, useUnmergedTree = true).assertExists()
        compose.waitForIdle()

        assertEquals("made before the page showed", 1, atPublish)
        assertEquals("the block made another", 1, WaxSealImages.renders - before)
    }

    /** A bare moment on screen inside [host], then the resume after Complete finds its pebble; the clock is held. */
    private fun completedOnScreen(
        description: String? = null,
        voice: VoiceNote? = null,
        pebble: MomentPebble = UiFixtures.momentPebble(),
        readToTheCall: Boolean = false,
        face: () -> CardFace = { CardFace.RECTO },
        faceRequest: () -> Int = { 0 },
        onComplete: () -> Unit = {},
        host: @Composable (@Composable () -> Unit) -> Unit = { it() },
        /** Run on the page at rest, just before the pebble arrives. */
        beforeCompletion: () -> Unit = {},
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
                FakeReferenceDataService(),
                Dispatchers.Main.immediate,
            )
        compose.setContent {
            host {
                PebblesTheme {
                    PebblesTestHarness {
                        PebbleDetailScreen(
                            momentId = "m1",
                            viewModel = vm,
                            requestedFace = face(),
                            faceRequest = faceRequest(),
                            onCompleteRequested = onComplete,
                            haptics = { haptics += it },
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(cta).assertExists()
        if (readToTheCall) compose.onNodeWithText(cta).performScrollTo()

        beforeCompletion()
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

    /** The pebble at rest, recto up: its object is read, its verso is not, and the bare page's call is gone. */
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
        const val FIRST_DRAG_PX = 120f
        const val MORE_DRAG_PX = 60f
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
