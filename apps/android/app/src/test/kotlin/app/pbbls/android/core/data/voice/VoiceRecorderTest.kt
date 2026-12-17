package app.pbbls.android.core.data.voice

import app.pbbls.android.core.model.RecordedVoice
import app.pbbls.android.testing.FakeVoiceAudioFocus
import app.pbbls.android.testing.FakeVoiceCapture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Hands its work to [target], or keeps it while [isHeld], as an I/O thread busy closing the microphone. */
private class HoldingDispatcher(
    private val target: CoroutineDispatcher,
) : CoroutineDispatcher() {
    private val waiting = mutableListOf<Pair<CoroutineContext, Runnable>>()
    var isHeld = false
        set(value) {
            field = value
            if (!value) waiting.forEach { (context, block) -> target.dispatch(context, block) }.also { waiting.clear() }
        }

    override fun isDispatchNeeded(context: CoroutineContext) = isHeld || target.isDispatchNeeded(context)

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        if (isHeld) waiting += context to block else target.dispatch(context, block)
    }
}

/**
 * [VoiceRecorder], ported from the iOS suite minus the permission prompt (the host's on Android) and the sound
 * level (not shown). Every rule runs on virtual time against a fake microphone and fake audio focus.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceRecorderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private inner class Rig(
        private val test: TestScope,
        private val dispatcher: TestDispatcher = StandardTestDispatcher(test.testScheduler),
    ) {
        val log = mutableListOf<String>()
        val capture = FakeVoiceCapture(log)
        val focus = FakeVoiceAudioFocus(log)
        val io = HoldingDispatcher(dispatcher)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val directory = folder.root.resolve("voice")
        val recorder =
            VoiceRecorder(
                capture = capture,
                focus = focus,
                files = VoiceFileStore(directory, dispatcher, System::currentTimeMillis),
                scope = scope,
                io = io,
                timeSource = test.testScheduler.timeSource,
            )

        val state: VoiceRecorderState get() = recorder.state.value
        val take get() = capture.files.last()

        /** No clock, no pending work. */
        val isAtRest: Boolean get() =
            scope.coroutineContext.job.children
                .none()

        fun startRecording() {
            recorder.start()
            test.runCurrent()
            assertEquals(VoiceRecorderState.Recording(0), state)
        }

        fun finished(): RecordedVoice = (state as? VoiceRecorderState.Finished)?.voice ?: error("expected finished, got $state")

        /** Nothing open, nothing held, no clock: what every ending has to leave behind. */
        fun assertMicrophoneGivenBack() {
            assertFalse("the microphone is open", capture.isOpen)
            assertNull("audio focus is held", focus.held)
            assertTrue("work is left running", isAtRest)
        }
    }

    private fun recorderTest(block: suspend TestScope.(Rig) -> Unit) = runTest { block(Rig(this)) }

    // ---- The take and its clock ----

    @Test
    fun `it stops itself at the cap and keeps the recording`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 60_000
            rig.startRecording()

            advanceTimeBy(59.seconds)
            runCurrent()
            assertEquals(VoiceRecorderState.Recording(59), rig.state)

            advanceTimeBy(1.seconds)
            runCurrent()
            assertEquals(60_000, rig.finished().durationMs)
            assertTrue(rig.finished().file.exists())
            assertEquals(1, rig.capture.endCalls)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `the seconds count up one by one`() =
        recorderTest { rig ->
            rig.startRecording()
            advanceTimeBy(999.milliseconds)
            runCurrent()
            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(VoiceRecorderState.Recording(1), rig.state)
            advanceTimeBy(11.seconds)
            runCurrent()
            assertEquals(VoiceRecorderState.Recording(12), rig.state)
            rig.recorder.release()
        }

    @Test
    fun `the capture is handed the cap as its hard stop`() =
        recorderTest { rig ->
            rig.startRecording()
            assertEquals(60_000, rig.capture.lastMaxMs)
            rig.recorder.release()
        }

    @Test
    fun `the capture's own limit finishes the take once`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 60_040
            rig.startRecording()
            advanceTimeBy(59_990.milliseconds)
            runCurrent()

            rig.capture.endByItself(VoiceCaptureEnd.LIMIT)
            advanceTimeBy(5.seconds)
            runCurrent()

            assertEquals("clamped to the cap", 60_000, rig.finished().durationMs)
            assertEquals(1, rig.capture.endCalls)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `a limit reported late does not end the next take`() =
        recorderTest { rig ->
            rig.startRecording()
            val firstEnded = rig.capture.endOfThisTake()
            rig.recorder.stop()
            runCurrent()
            rig.startRecording()

            firstEnded(VoiceCaptureEnd.LIMIT)
            runCurrent()

            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            rig.recorder.release()
        }

    // ---- Stopping ----

    @Test
    fun `stopping keeps a recording of a second or more`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 5_300
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()

            assertEquals(RecordedVoice(rig.take, 5_300), rig.finished())
            assertTrue(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `a recording under one second is discarded with its file`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 300
            rig.startRecording()
            advanceTimeBy(300.milliseconds)
            rig.recorder.stop()
            runCurrent()

            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `a take the encoder reports broken is failed and its file goes`() =
        recorderTest { rig ->
            rig.capture.endError = RuntimeException("stop failed: -1007")
            rig.startRecording()
            advanceTimeBy(3.seconds)
            rig.recorder.stop()
            runCurrent()

            assertEquals(VoiceRecorderState.Failed, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `a broken take stopped under one second is only a short tap`() =
        recorderTest { rig ->
            // MediaRecorder refuses to stop before its first samples: two quick taps are not a failure to report.
            rig.capture.endError = RuntimeException("stop failed: -1007")
            rig.startRecording()
            advanceTimeBy(300.milliseconds)
            rig.recorder.stop()
            runCurrent()

            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `stop while idle is a no-op`() =
        recorderTest { rig ->
            rig.recorder.stop()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertTrue(rig.log.isEmpty())
        }

    // ---- Interruptions ----

    @Test
    fun `an interruption keeps what was said`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 12_000
            rig.startRecording()
            advanceTimeBy(12.seconds)
            rig.recorder.interrupt()
            runCurrent()

            assertEquals(12_000, rig.finished().durationMs)
            assertTrue(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `an interruption under one second discards`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 400
            rig.startRecording()
            rig.recorder.interrupt()
            runCurrent()

            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `losing audio focus keeps the take`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 8_000
            rig.startRecording()
            advanceTimeBy(8.seconds)
            rig.focus.lose()
            runCurrent()

            assertEquals(8_000, rig.finished().durationMs)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `an encoder error ends the take like an interruption`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 3_000
            rig.startRecording()
            advanceTimeBy(3.seconds)
            rig.capture.endByItself(VoiceCaptureEnd.ERROR)
            runCurrent()

            assertEquals(3_000, rig.finished().durationMs)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `an encoder error in the first second is a failure, whether or not the file closes`() =
        recorderTest { rig ->
            for (endError in listOf(null, RuntimeException("stop failed: -1007"))) {
                rig.capture.recordedMs = 300
                rig.capture.endError = endError
                rig.startRecording()
                advanceTimeBy(300.milliseconds)
                rig.capture.endByItself(VoiceCaptureEnd.ERROR)
                runCurrent()

                assertEquals(VoiceRecorderState.Failed, rig.state)
                assertFalse(rig.take.exists())
                rig.assertMicrophoneGivenBack()
            }
        }

    @Test
    fun `an encoder error while the microphone opens is a failure`() =
        recorderTest { rig ->
            rig.capture.recordedMs = 0
            rig.capture.duringBegin = { rig.capture.endByItself(VoiceCaptureEnd.ERROR) }
            rig.recorder.start()
            runCurrent()

            assertEquals(VoiceRecorderState.Failed, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `an interruption while idle or finished changes nothing`() =
        recorderTest { rig ->
            rig.recorder.interrupt()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)

            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            val voice = rig.finished()
            rig.recorder.interrupt()
            runCurrent()
            assertEquals(voice, rig.finished())
            assertTrue(voice.file.exists())
        }

    // ---- What does not start ----

    @Test
    fun `a begin that throws is failed, with focus back and no file`() =
        recorderTest { rig ->
            rig.capture.beginError = IOException("no microphone")
            rig.recorder.start()
            runCurrent()

            assertEquals(VoiceRecorderState.Failed, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `refused audio focus is failed and nothing begins`() =
        recorderTest { rig ->
            rig.focus.isGranted = false
            rig.recorder.start()
            runCurrent()

            assertEquals(VoiceRecorderState.Failed, rig.state)
            assertEquals(0, rig.capture.beginCalls)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `a failure can be tried again`() =
        recorderTest { rig ->
            rig.focus.isGranted = false
            rig.recorder.start()
            runCurrent()
            rig.focus.isGranted = true

            rig.startRecording()
            rig.recorder.release()
        }

    @Test
    fun `focus is asked for before the capture begins and given back after it ends`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            assertEquals(listOf("focus.request", "capture.begin", "capture.end", "focus.abandon"), rig.log)
            assertEquals(listOf(VoiceAudioFocus.Use.RECORDING), rig.focus.requests)
        }

    // ---- The permission, which is the host's ----

    @Test
    fun `a refused microphone is denied until it is allowed`() =
        recorderTest { rig ->
            rig.recorder.denied()
            assertEquals(VoiceRecorderState.Denied, rig.state)
            assertTrue(rig.log.isEmpty())

            rig.recorder.allowed()
            assertEquals(VoiceRecorderState.Idle, rig.state)
        }

    @Test
    fun `starting from denied records`() =
        recorderTest { rig ->
            rig.recorder.denied()
            rig.startRecording()
            rig.recorder.release()
        }

    @Test
    fun `allowed only leaves denied, and denied never hides a running take`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.denied()
            rig.recorder.allowed()
            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            rig.recorder.stop()
            runCurrent()
            rig.recorder.allowed()
            rig.finished()
        }

    @Test
    fun `denied over an unkept take deletes it`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            rig.recorder.denied()
            assertEquals(VoiceRecorderState.Denied, rig.state)
            assertFalse(rig.take.exists())
        }

    // ---- Discarding and starting again ----

    @Test
    fun `discard deletes the file and goes back to idle`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            rig.recorder.discard()

            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
        }

    @Test
    fun `a discarded take is never published as finished, even when everything runs at once`() =
        runTest {
            // Unconfined: the take's coroutine resumes inside the discard itself.
            val rig = Rig(this, UnconfinedTestDispatcher(testScheduler))
            val seen = mutableListOf<VoiceRecorderState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { rig.recorder.state.toList(seen) }
            rig.recorder.start()
            rig.recorder.discard()

            assertEquals(listOf(VoiceRecorderState.Idle, VoiceRecorderState.Recording(0), VoiceRecorderState.Idle), seen)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `discarding while recording closes the microphone and deletes the file`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.discard()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            runCurrent()

            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertEquals(1, rig.capture.endCalls)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `starting again deletes the previous unkept take`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            val first = rig.finished().file

            rig.recorder.start()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(first.exists())
            runCurrent()

            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            assertNotEquals(first, rig.take)
            rig.recorder.release()
        }

    @Test
    fun `starting while recording is a no-op`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.start()
            runCurrent()
            assertEquals(1, rig.capture.beginCalls)
            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            rig.recorder.release()
        }

    @Test
    fun `the recording is an m4a in the voice directory`() =
        recorderTest { rig ->
            rig.startRecording()
            assertEquals("m4a", rig.take.extension)
            assertEquals(rig.directory, rig.take.parentFile)
            rig.recorder.release()
        }

    // ---- The transitions, where the microphone opens and closes ----

    @Test
    fun `two starts in a row begin once`() =
        recorderTest { rig ->
            rig.recorder.start()
            rig.recorder.start()
            runCurrent()
            assertEquals(1, rig.capture.beginCalls)
            rig.recorder.release()
        }

    @Test
    fun `taps while the microphone opens are dropped`() =
        recorderTest { rig ->
            rig.capture.duringBegin = {
                rig.recorder.start()
                rig.recorder.stop()
            }
            rig.recorder.start()
            runCurrent()
            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            assertEquals(1, rig.capture.beginCalls)
            rig.recorder.release()
        }

    @Test
    fun `taps while the take is being written are dropped`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.capture.duringEnd = {
                rig.recorder.start()
                rig.recorder.stop()
                rig.recorder.interrupt()
            }
            rig.recorder.stop()
            runCurrent()
            rig.finished()
            assertEquals(1, rig.capture.beginCalls)
            assertEquals(1, rig.capture.endCalls)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `discarding before the microphone opens never opens it`() =
        recorderTest { rig ->
            rig.recorder.start()
            rig.recorder.discard()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertEquals(0, rig.capture.beginCalls)
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `discarding while the microphone opens closes it again`() =
        recorderTest { rig ->
            rig.capture.duringBegin = { rig.recorder.discard() }
            rig.recorder.start()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `an interruption while the microphone opens closes it again`() =
        recorderTest { rig ->
            rig.capture.duringBegin = { rig.focus.lose() }
            rig.recorder.start()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `discarding while the take is being written drops it`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.capture.duringEnd = { rig.recorder.discard() }
            rig.recorder.stop()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `starting right after a discard waits for the microphone to close`() =
        recorderTest { rig ->
            rig.startRecording()
            val first = rig.take
            rig.io.isHeld = true
            rig.recorder.discard()
            rig.recorder.start()
            runCurrent()
            assertEquals("the first take is still closing", 1, rig.focus.requests.size)

            rig.io.isHeld = false
            runCurrent()
            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            assertEquals(
                listOf("focus.request", "capture.begin", "capture.end", "focus.abandon", "focus.request", "capture.begin"),
                rig.log,
            )
            assertFalse(first.exists())
            assertTrue(rig.take.exists())
            rig.recorder.release()
        }

    // ---- Handing over ----

    @Test
    fun `handing over gives the take away once and keeps its file`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            val voice = rig.finished()

            assertEquals(voice, rig.recorder.handOver())
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertNull(rig.recorder.handOver())

            rig.recorder.discard()
            rig.startRecording()
            rig.recorder.release()
            assertTrue(voice.file.exists())
        }

    @Test
    fun `there is nothing to hand over before a take is finished`() =
        recorderTest { rig ->
            assertNull(rig.recorder.handOver())
            rig.startRecording()
            assertNull(rig.recorder.handOver())
            assertEquals(VoiceRecorderState.Recording(0), rig.state)
            rig.recorder.release()
        }

    // ---- Release ----

    @Test
    fun `release closes the microphone before it returns`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.release()

            assertTrue(rig.capture.isReleased)
            assertFalse(rig.capture.isOpen)
            assertNull(rig.focus.held)
            assertFalse(rig.take.exists())
            assertEquals(VoiceRecorderState.Idle, rig.state)
            runCurrent()
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `release after the scope is cancelled still closes the microphone`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.scope.cancel()
            rig.recorder.release()

            assertFalse(rig.capture.isOpen)
            assertNull(rig.focus.held)
            assertFalse(rig.take.exists())
            runCurrent()
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `a cancelled scope alone closes the microphone`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.scope.cancel()
            runCurrent()
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `release while the microphone opens leaves it closed`() =
        recorderTest { rig ->
            rig.capture.duringBegin = { rig.recorder.release() }
            rig.recorder.start()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `release while the take is being written deletes it`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.capture.duringEnd = { rig.recorder.release() }
            rig.recorder.stop()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertFalse(rig.take.exists())
            rig.assertMicrophoneGivenBack()
        }

    @Test
    fun `release deletes a finished take nobody took`() =
        recorderTest { rig ->
            rig.startRecording()
            rig.recorder.stop()
            runCurrent()
            rig.recorder.release()
            assertFalse(rig.take.exists())
            assertEquals(VoiceRecorderState.Idle, rig.state)
        }

    @Test
    fun `release is safe twice, and nothing starts after it`() =
        recorderTest { rig ->
            rig.recorder.release()
            rig.recorder.release()
            rig.recorder.start()
            rig.recorder.denied()
            runCurrent()
            assertEquals(VoiceRecorderState.Idle, rig.state)
            assertEquals(0, rig.capture.beginCalls)
            rig.assertMicrophoneGivenBack()
        }
}
