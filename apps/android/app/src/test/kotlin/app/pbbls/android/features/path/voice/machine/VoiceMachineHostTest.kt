package app.pbbls.android.features.path.voice.machine

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration.Companion.milliseconds

/** What the host owes every machine: TalkBack, haptics, the width, and a clock that stops with the tape. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-w411dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceMachineHostTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val sent = mutableListOf<VoiceMachineIntent>()

    private val engineTime = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + engineTime)
    private val machines by lazy { FakeVoiceMachineFactory(engineTime, folder.root) }
    private val recorder by lazy { machines.recorder(scope) }
    private val player by lazy { machines.player(scope) }
    private val haptics = mutableListOf<TapHaptic>()

    @After
    fun tearDown() = scope.cancel()

    private fun show(
        widthDp: Int = 400,
        snapshot: () -> VoiceMachineSnapshot,
    ) = compose.setContent {
        PebblesTheme { Box(Modifier.width(widthDp.dp)) { VoiceMachine(snapshot, onIntent = { sent += it }, reduceMotion = false) } }
    }

    /** What TalkBack stops on, in its order. */
    private fun buttons(): List<SemanticsNode> =
        compose
            .onAllNodes(hasClickAction())
            .fetchSemanticsNodes()
            .sortedBy { it.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f }

    private fun spoken() =
        buttons().map { node ->
            assertEquals(Role.Button, node.config[SemanticsProperties.Role])
            node.config[SemanticsProperties.ContentDescription].single()
        }

    // ---- TalkBack ----

    @Test
    fun `one button per key that does something, with its time, in the drawn order`() {
        var snapshot by mutableStateOf(machineSnapshot(VoiceMachinePhase.EMPTY))
        show { snapshot }
        assertEquals(listOf("Record"), spoken())

        snapshot = machineSnapshot(VoiceMachinePhase.RECORDING, 20_400)
        compose.waitForIdle()
        assertEquals(listOf("Stop, 40 seconds left"), spoken())

        snapshot = machineSnapshot(VoiceMachinePhase.PLAYING, 21_800)
        compose.waitForIdle()
        assertEquals(listOf("Stop", "Pause, 21 seconds of 42 seconds", "Record again"), spoken())

        snapshot = machineSnapshot(VoiceMachinePhase.UPLOAD_FAILED)
        compose.waitForIdle()
        assertEquals(listOf("Play, 0 seconds of 42 seconds", "Record again"), spoken())

        snapshot = machineSnapshot(VoiceMachinePhase.DENIED)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), spoken())
    }

    @Test
    fun `the focus stays on a key when its action changes`() {
        var snapshot by mutableStateOf(machineSnapshot(VoiceMachinePhase.EMPTY))
        show { snapshot }
        val record = buttons().single()
        snapshot = machineSnapshot(VoiceMachinePhase.RECORDING, 1_000)
        compose.waitForIdle()
        val stop = buttons().single()
        assertEquals(record.id, stop.id)
        assertEquals(record.boundsInRoot, stop.boundsInRoot)

        snapshot = machineSnapshot(VoiceMachinePhase.PLAYING, 1_000)
        compose.waitForIdle()
        val (_, pause) = buttons()
        snapshot = machineSnapshot(VoiceMachinePhase.PAUSED, 1_000)
        compose.waitForIdle()
        assertEquals(pause.id, buttons()[1].id)
    }

    @Test
    fun `TalkBack's double tap does what a finger does`() {
        show { machineSnapshot(VoiceMachinePhase.PAUSED, 5_000) }
        compose.onNodeWithContentDescription("Stop").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("Play", substring = true).performClick()
        compose.onNodeWithContentDescription("Record again").performClick()
        assertEquals(listOf(VoiceMachineIntent.STOP, VoiceMachineIntent.PLAY, VoiceMachineIntent.REDO), sent)
    }

    // ---- The width ----

    @Test
    fun `it shrinks to nine tenths at most and never grows`() {
        assertEquals(1f, machineScale(393.dp), 0f)
        assertEquals(320f / 340f, machineScale(320.dp), 1e-4f)
        assertEquals(0.9f, machineScale(250.dp), 0f)
        assertEquals(1f, machineScale(900.dp), 0f)
    }

    @Test
    fun `at its smallest every key still answers anywhere in 48 dp`() {
        var snapshot by mutableStateOf(machineSnapshot(VoiceMachinePhase.PLAYING, 5_000))
        show(widthDp = 306) { snapshot }
        pressCorners(listOf(VoiceMachineIntent.STOP, VoiceMachineIntent.PAUSE, VoiceMachineIntent.REDO))

        // The fourth key is the record key, live in other phases.
        snapshot = machineSnapshot(VoiceMachinePhase.EMPTY)
        compose.waitForIdle()
        pressCorners(listOf(VoiceMachineIntent.RECORD))
        snapshot = machineSnapshot(VoiceMachinePhase.RECORDING, 5_000)
        compose.waitForIdle()
        pressCorners(listOf(VoiceMachineIntent.STOP))
    }

    private fun pressCorners(expected: List<VoiceMachineIntent>) {
        val bounds = buttons().map { it.boundsInRoot }
        assertEquals(expected.size, bounds.size)
        bounds.zip(expected).forEach { (target, intent) ->
            assertTrue("$intent is ${target.size} px at 2 px a dp", target.width >= 96f && target.height >= 96f)
            val corners =
                listOf(target.left + 1, target.right - 1).flatMap { x -> listOf(target.top + 1, target.bottom - 1).map { Offset(x, it) } }
            (corners + target.center).forEach { point ->
                sent.clear()
                compose.onRoot().performTouchInput { click(point) }
                assertEquals("$intent at $point", listOf(intent), sent)
            }
        }
    }

    @Test
    fun `the digits belong to the object and not to the font scale`() {
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                PebblesTheme {
                    VoiceMachine({ machineSnapshot(VoiceMachinePhase.RECORDING, 20_000) }, {}, reduceMotion = false)
                }
            }
        }

        fun pixels() =
            compose
                .onRoot()
                .captureToImage()
                .toPixelMap()
                .buffer
                .copyOf()
        val plain = pixels()
        assertTrue("something is drawn", plain.toSet().size > 100)
        fontScale = 2f
        compose.waitForIdle()
        assertArrayEquals(plain, pixels())
    }

    // ---- Haptics, over the real state ----

    private fun showHost(
        lifecycle: Lifecycle.State = Lifecycle.State.RESUMED,
        source: VoiceMachineSource = VoiceMachineSource(),
    ): VoiceMachineState {
        val state = VoiceMachineState(recorder, player, source)
        val owner =
            object : LifecycleOwner {
                private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = lifecycle }
                override val lifecycle: Lifecycle get() = registry
            }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                PebblesTheme { VoiceMachineHost(state, onHaptic = { haptics += it }) }
            }
        }
        return state
    }

    @Test
    fun `one haptic for what was done, none for a dead key or a dropped intent`() {
        compose.mainClock.autoAdvance = false
        val state = showHost()
        compose.mainClock.advanceTimeByFrame()
        // The play key, dead with no voice, then the record key above it: the drawn keys, at 2 px a dp.
        compose.onRoot().performTouchInput { click(Offset(250 * 2f, 164 * 2f)) }
        assertEquals(emptyList<TapHaptic>(), haptics)

        compose.onRoot().performTouchInput { click(Offset(250 * 2f, 108 * 2f)) }
        compose.mainClock.advanceTimeBy(100)
        assertEquals(VoiceMachinePhase.RECORDING, state.snapshot.phase)
        assertEquals(listOf(TapHaptic.ADVANCE), haptics)

        // The take is gone before the screen knows: the press is dropped, in silence.
        recorder.discard()
        compose.onNodeWithContentDescription("Stop", substring = true).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(TapHaptic.ADVANCE), haptics)
    }

    // ---- The clock ----

    @Test
    fun `frames move the tape while it runs, and stop with it`() {
        compose.mainClock.autoAdvance = false
        val state = showHost()
        compose.mainClock.advanceTimeByFrame()
        state.send(VoiceMachineIntent.RECORD)
        compose.mainClock.advanceTimeBy(500)
        val running = state.snapshot.elapsedMs
        assertTrue("$running ms after 500", running in 400..500)

        machines.capture.recordedMs = 5_000
        engineTime.scheduler.advanceTimeBy(5_000.milliseconds)
        state.send(VoiceMachineIntent.STOP)
        compose.mainClock.advanceTimeBy(500)
        assertEquals(machineSnapshot(VoiceMachinePhase.RECORDED, durationMs = 5_000), state.snapshot)
        // A loop still asking for frames would never let the rule go idle.
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun `at rest nothing reads the snapshot again`() {
        var reads = 0
        val resting = machineSnapshot(VoiceMachinePhase.RECORDED)
        show {
            reads += 1
            resting
        }
        compose.waitForIdle()
        val settled = reads
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(settled, reads)
    }

    @Test
    fun `a screen that is not in front asks for no frame`() {
        compose.mainClock.autoAdvance = false
        val state = showHost(lifecycle = Lifecycle.State.STARTED)
        compose.mainClock.advanceTimeByFrame()
        state.send(VoiceMachineIntent.RECORD)
        compose.mainClock.advanceTimeBy(500)
        assertEquals(0, state.snapshot.elapsedMs)
        engineTime.scheduler.advanceTimeBy(2_100.milliseconds)
        compose.mainClock.advanceTimeBy(100)
        assertEquals("the recorder's own seconds still show", 2_000, state.snapshot.elapsedMs)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }
}
