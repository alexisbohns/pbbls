package app.pbbls.android.features.path.voice.machine

import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.model.AttachedVoice.UploadState
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.PAUSE
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.PLAY
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.RECORD
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.REDO
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.RETRY_UPLOAD
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.STOP
import app.pbbls.android.testing.FakeVoiceMachineFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * [VoiceMachineState] over the real recorder and player on virtual time (ports iOS `VoiceMachineModelTests` minus the
 * sound level and seeking). [Rig.frameAt] plays the host's frame clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceMachineStateTest {
    @get:Rule
    val folder = TemporaryFolder()

    private inner class Rig(
        private val test: TestScope,
        withRecorder: Boolean = true,
        source: VoiceMachineSource = VoiceMachineSource(),
    ) {
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val machines = FakeVoiceMachineFactory(dispatcher, folder.root)
        val recorder = machines.recorder(scope)
        val player = machines.player(scope)
        var firstPlays = 0
        var retries = 0

        /** What the player was doing when the host was told of a redo. */
        val redos = mutableListOf<VoicePlayerState>()
        val machine =
            VoiceMachineState(
                recorder = recorder.takeIf { withRecorder },
                player = player,
                source = source,
                onFirstPlay = { firstPlays += 1 },
                onRedo = { redos += player.state.value },
                onRetryUpload = { retries += 1 },
            )
        val snapshot get() = machine.snapshot
        val engine get() = machines.engines.last

        init {
            scope.launch { machine.observe() }
            test.runCurrent()
        }

        fun send(intent: VoiceMachineIntent) = machine.send(intent).also { test.runCurrent() }

        fun advance(ms: Int) {
            test.advanceTimeBy(ms.milliseconds)
            test.runCurrent()
        }

        fun frameAt(ms: Int) = machine.onFrame(ms.milliseconds.inWholeNanoseconds)

        fun loadVoice() {
            player.load(folder.newFile())
            test.runCurrent()
            assertEquals(VoicePlayerState.Ready, player.state.value)
        }
    }

    private fun machineTest(
        withRecorder: Boolean = true,
        source: VoiceMachineSource = VoiceMachineSource(),
        block: suspend TestScope.(Rig) -> Unit,
    ) = runTest {
        val rig = Rig(this, withRecorder, source)
        try {
            block(rig)
        } finally {
            rig.scope.cancel()
        }
    }

    private val kept = VoiceMachineSource(keptDurationMs = 10_000)

    // ---- Recording ----

    @Test
    fun `the elapsed time runs between the recorder's seconds and never reaches the next`() =
        machineTest { rig ->
            assertTrue(rig.send(RECORD))
            rig.advance(20_000)

            rig.frameAt(500)
            assertEquals(VoiceMachinePhase.RECORDING, rig.snapshot.phase)
            assertEquals(20_000, rig.machine.elapsedMs)

            rig.frameAt(900)
            assertEquals(20_400, rig.machine.elapsedMs)
            assertEquals(machineSnapshot(VoiceMachinePhase.RECORDING, 20_400), rig.snapshot)

            rig.frameAt(2_200)
            assertEquals(20_999, rig.machine.elapsedMs)
        }

    @Test
    fun `the snapshot is one object until a second passes`() {
        machineTest { rig ->
            rig.send(RECORD)
            rig.frameAt(0)
            val first = rig.snapshot
            rig.frameAt(900)
            assertEquals(900, rig.machine.elapsedMs)
            assertSame(first, rig.snapshot)
            rig.advance(1_000)
            assertEquals(1, rig.snapshot.elapsedSeconds)
        }
        machineTest(withRecorder = false, source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            rig.engine.position = 2_500
            rig.advance(100)
            val first = rig.snapshot
            rig.engine.position = 2_600
            rig.advance(100)
            rig.frameAt(0)
            assertEquals(2_600, rig.machine.elapsedMs)
            assertSame("the player's ticks too", first, rig.snapshot)
        }
    }

    @Test
    fun `with no frames the recorder's own seconds still show`() =
        machineTest { rig ->
            rig.send(RECORD)
            rig.frameAt(100)
            rig.frameAt(700)
            assertEquals(600, rig.machine.elapsedMs)
            rig.advance(3_000)
            assertEquals(3_000, rig.machine.elapsedMs)
        }

    @Test
    fun `the cap ends the take, a full minute long`() =
        machineTest { rig ->
            rig.machines.setUpCapture = { recordedMs = 60_000 }
            rig.machines.capture.recordedMs = 60_000
            rig.send(RECORD)
            rig.advance(60_000)
            assertEquals(
                machineSnapshot(VoiceMachinePhase.RECORDED, durationMs = 60_000),
                rig.snapshot,
            )
        }

    @Test
    fun `record while recording is dropped`() =
        machineTest { rig ->
            rig.send(RECORD)
            assertFalse(rig.snapshot.canRecord)
            assertFalse(rig.send(RECORD))
            assertEquals(1, rig.machines.capture.beginCalls)
        }

    @Test
    fun `stop while recording ends the take and leaves the player alone`() =
        machineTest { rig ->
            rig.send(RECORD)
            rig.advance(5_000)
            assertTrue(rig.snapshot.canStop)
            assertTrue(rig.send(STOP))
            assertEquals(VoiceMachinePhase.RECORDED, rig.snapshot.phase)
            assertEquals(5_000, rig.snapshot.lengthMs)
            assertEquals(VoicePlayerState.Idle, rig.player.state.value)
        }

    @Test
    fun `a refused microphone kills every key until it is allowed`() =
        machineTest { rig ->
            rig.recorder.denied()
            runCurrent()
            assertEquals(VoiceMachinePhase.DENIED, rig.snapshot.phase)
            assertFalse(rig.send(RECORD))
            rig.recorder.allowed()
            runCurrent()
            assertTrue(rig.send(RECORD))
            assertEquals(VoiceMachinePhase.RECORDING, rig.snapshot.phase)
        }

    @Test
    fun `the host may take the record key over, to ask for the microphone`() =
        runTest {
            val rig = Rig(this)
            var asked = 0
            val machine = VoiceMachineState(rig.recorder, rig.player, onRecord = { asked += 1 })
            assertTrue(machine.send(RECORD))
            runCurrent()
            assertEquals(1, asked)
            assertEquals(VoiceRecorderState.Idle, rig.recorder.state.value)
            rig.scope.cancel()
        }

    // ---- Listening ----

    @Test
    fun `a kept voice reads recorded, with its length`() =
        machineTest(withRecorder = false, source = VoiceMachineSource(keptDurationMs = 12_000)) { rig ->
            rig.loadVoice()
            assertEquals(machineSnapshot(VoiceMachinePhase.RECORDED, durationMs = 12_000), rig.snapshot)
        }

    @Test
    fun `playing to the end reads finished, and playing again clears it`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            assertEquals(VoiceMachinePhase.PLAYING, rig.snapshot.phase)
            rig.engine.finish()
            runCurrent()
            assertEquals(VoiceMachinePhase.FINISHED, rig.snapshot.phase)
            assertEquals(0, rig.machine.elapsedMs)

            rig.send(PLAY)
            assertEquals(VoiceMachinePhase.PLAYING, rig.snapshot.phase)
            rig.send(STOP)
            assertEquals(VoiceMachinePhase.RECORDED, rig.snapshot.phase)
        }

    @Test
    fun `the player's progress turns into the elapsed time, smoothed between its ticks`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            rig.engine.position = 2_500
            rig.advance(100)
            rig.frameAt(1_000)
            assertEquals(2_500, rig.machine.elapsedMs)
            rig.frameAt(1_060)
            assertEquals(2_560, rig.machine.elapsedMs)
        }

    @Test
    fun `a tick that comes back a little behind does not turn the reels back`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            rig.engine.position = 2_000
            rig.advance(100)
            rig.frameAt(0)
            rig.frameAt(110)
            assertEquals(2_110, rig.machine.elapsedMs)
            rig.engine.position = 2_095
            rig.advance(100)
            rig.frameAt(115)
            assertEquals(2_110, rig.machine.elapsedMs)
            rig.frameAt(145)
            assertEquals(2_125, rig.machine.elapsedMs)
        }

    @Test
    fun `a pause holds the player's position and a stop goes back to the start`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            rig.engine.position = 4_000
            rig.advance(100)
            rig.frameAt(0)
            rig.frameAt(90)
            rig.send(PAUSE)
            assertEquals(VoiceMachinePhase.PAUSED, rig.snapshot.phase)
            assertEquals(4_000, rig.machine.elapsedMs)
            rig.send(STOP)
            assertEquals(0, rig.machine.elapsedMs)
        }

    @Test
    fun `the elapsed time never passes the length`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            rig.engine.position = 9_980
            rig.advance(100)
            rig.frameAt(0)
            rig.frameAt(90)
            assertEquals(10_000, rig.machine.elapsedMs)
        }

    @Test
    fun `the first play asks the host to load, later ones do not`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            assertTrue(rig.send(PLAY))
            assertEquals(1, rig.firstPlays)
            rig.loadVoice()
            rig.send(PLAY)
            assertEquals(1, rig.firstPlays)
            assertEquals(VoicePlayerState.Playing, rig.player.state.value)
            rig.send(PAUSE)
            assertEquals(VoicePlayerState.Paused, rig.player.state.value)
        }

    // ---- A voice that could not be heard ----

    private fun TestScope.breakPlayer(rig: Rig) {
        rig.machines.engines.openError = IOException("broken")
        rig.player.load(folder.newFile())
        runCurrent()
        assertEquals(VoiceMachinePhase.UNAVAILABLE, rig.snapshot.phase)
    }

    @Test
    fun `a stored voice that would not load offers play, and play tries it again`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            breakPlayer(rig)
            assertTrue(rig.snapshot.canPlay)
            assertFalse(rig.snapshot.canRecord)

            rig.machines.engines.openError = null
            assertTrue(rig.send(PLAY))
            assertEquals(VoicePlayerState.Playing, rig.player.state.value)
            assertEquals("the host is not asked to load: the player does", 0, rig.firstPlays)
        }

    @Test
    fun `a kept take that would not play can be tried again`() =
        machineTest { rig ->
            rig.send(RECORD)
            rig.advance(5_000)
            rig.send(STOP)
            assertEquals(VoiceMachinePhase.RECORDED, rig.snapshot.phase)
            breakPlayer(rig)
            assertTrue(rig.snapshot.canPlay)
            assertTrue(rig.snapshot.canRecord)
        }

    @Test
    fun `nothing to try again offers no play`() {
        machineTest(withRecorder = false) { rig ->
            breakPlayer(rig)
            assertFalse(rig.snapshot.canPlay)
            assertFalse(rig.send(PLAY))
        }
        machineTest(source = kept) { rig ->
            rig.machines.capture.beginError = IOException("no microphone")
            rig.recorder.start()
            runCurrent()
            assertEquals(VoiceMachinePhase.UNAVAILABLE, rig.snapshot.phase)
            assertFalse("a recording that failed has nothing to play", rig.snapshot.canPlay)
            assertFalse(rig.send(PLAY))
            assertTrue(rig.snapshot.canRecord)
        }
    }

    @Test
    fun `a locked machine does not try a voice again`() =
        machineTest(withRecorder = false, source = kept) { rig ->
            breakPlayer(rig)
            rig.machine.source = kept.copy(isLocked = true)
            assertFalse(rig.snapshot.canPlay)
            assertFalse(rig.send(PLAY))
        }

    // ---- Redo, retry, and what a context cannot do ----

    @Test
    fun `redo stops the player before it tells the host`() =
        machineTest(source = kept) { rig ->
            rig.loadVoice()
            rig.send(PLAY)
            assertTrue(rig.send(REDO))
            assertEquals(listOf<VoicePlayerState>(VoicePlayerState.Ready), rig.redos)
        }

    @Test
    fun `without redo or a recorder those intents are dropped, and the keys say so`() {
        machineTest(withRecorder = false, source = kept.copy(allowsRedo = false)) { rig ->
            rig.loadVoice()
            assertFalse(rig.snapshot.canRedo)
            assertFalse(rig.send(REDO))
            assertTrue(rig.redos.isEmpty())
        }
        machineTest(withRecorder = false) { rig ->
            assertEquals(VoiceMachinePhase.EMPTY, rig.snapshot.phase)
            assertFalse(rig.snapshot.canRecord)
            assertFalse(rig.send(RECORD))
        }
    }

    @Test
    fun `a locked machine drops everything and reads every key dead`() =
        machineTest(source = kept) { rig ->
            rig.loadVoice()
            assertTrue(rig.snapshot.canPlay)
            rig.machine.source = kept.copy(isLocked = true)
            val snapshot = rig.snapshot
            assertFalse(snapshot.canPlay || snapshot.canRedo || snapshot.canStop || snapshot.canRecord)
            assertFalse(rig.send(REDO))
            assertFalse(rig.send(PLAY))
            assertTrue(rig.redos.isEmpty())
            assertEquals(VoicePlayerState.Ready, rig.player.state.value)
        }

    @Test
    fun `retry reaches the host only from a failed upload`() =
        machineTest(source = kept) { rig ->
            assertFalse(rig.send(RETRY_UPLOAD))
            rig.machine.source = kept.copy(upload = UploadState.FAILED)
            assertEquals(VoiceMachinePhase.UPLOAD_FAILED, rig.snapshot.phase)
            assertTrue(rig.send(RETRY_UPLOAD))
            assertEquals(1, rig.retries)
        }

    @Test
    fun `an intent is judged on the engines as they are, even before the machine heard of a change`() =
        machineTest { rig ->
            rig.send(RECORD)
            rig.advance(5_000)
            rig.recorder.stop()
            rig.recorder.discard()
            // Not observed yet: the snapshot still says recording.
            assertFalse(rig.machine.send(STOP))
            assertEquals(VoiceMachinePhase.EMPTY, rig.snapshot.phase)
            advanceTimeBy(1.seconds)
        }
}
