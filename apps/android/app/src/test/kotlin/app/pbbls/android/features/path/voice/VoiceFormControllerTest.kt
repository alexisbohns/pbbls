package app.pbbls.android.features.path.voice

import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** The rules Capture and Edit moment share for their voice: the two sheets, the questions, the permission, the save. */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceFormControllerTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Rig(
        private val test: TestScope,
    ) {
        val forms = FakeVoiceForms()
        val scope = CoroutineScope(Job() + Dispatchers.Main)
        var userId: String? = "user-1"
        var isFrozen = false
        var keeps = 0
        var asks = 0
        var refusals = 0

        /** The page is empty: a take would be a moment by itself. */
        var keepsAtOnce = false
        val keptAtOnce = mutableListOf<Boolean>()
        val controller =
            forms.controllers.create(scope, { userId }, { isFrozen }, { keepsAtOnce }, { refusals += 1 }) {
                keeps += 1
                keptAtOnce += it
            }

        init {
            scope.launch { controller.microphoneRequests.collect { asks += 1 } }
            // What their hosts do while the sheets are up.
            scope.launch { controller.recorderMachine.observe() }
            scope.launch { controller.listeningMachine.observe() }
            test.runCurrent()
        }

        val repo get() = forms.repo
        val engines get() = forms.machines.engines
        val sheet get() = controller.state.value.sheet
        val question get() = controller.state.value.question
        val stage get() = controller.state.value.stage
        val voice get() = controller.voice.value
        val pending get() = (voice as FormVoice.Pending).voice

        fun record(seconds: Int = 5) {
            forms.machines.capture.recordedMs = seconds * 1_000
            controller.recorderMachine.send(VoiceMachineIntent.RECORD)
            test.advanceTimeBy(seconds * 1_000L)
            test.runCurrent()
        }

        fun recordTake(seconds: Int = 5) {
            controller.openRecorder()
            test.runCurrent()
            record(seconds)
            controller.recorderMachine.send(VoiceMachineIntent.STOP)
            test.runCurrent()
            assertEquals(VoiceRecorderStage.REVIEW, stage)
        }

        fun keepTake(seconds: Int = 5) {
            recordTake(seconds)
            controller.keep()
            test.runCurrent()
        }
    }

    private fun voiceTest(block: suspend TestScope.(Rig) -> Unit) =
        runTest {
            val rig = Rig(this)
            // Even when the test fails: a voice left playing ticks for ever in virtual time.
            try {
                block(rig)
            } finally {
                rig.scope.cancel()
            }
        }

    private val saved = VoiceNote("old", "user-1/old/voice.m4a", 42_000)

    // ---- The recorder sheet ----

    @Test
    fun `opening the sheet records nothing until the record key is pressed`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            advanceTimeBy(5_000)
            assertEquals(VoiceSheet.RECORDER, rig.sheet)
            assertEquals(VoiceRecorderStage.READY, rig.stage)
            assertEquals(0, rig.forms.machines.capture.beginCalls)

            rig.record(3)
            assertEquals(VoiceRecorderStage.RECORDING, rig.stage)
        }

    @Test
    fun `keep hands the take over once, uploads it and closes the sheet`() =
        voiceTest { rig ->
            rig.recordTake(seconds = 17)
            val file =
                rig.forms.machines.capture.files
                    .single()
            rig.controller.keep()
            rig.controller.keep()
            runCurrent()

            assertNull(rig.sheet)
            assertEquals(1, rig.keeps)
            assertEquals(1, rig.repo.uploads.size)
            assertEquals(17_000, rig.pending.durationMs)
            assertEquals(AttachedVoice.UploadState.UPLOADED, rig.pending.state)
            assertEquals(file, rig.pending.localFile)
            assertTrue(file.exists())
        }

    @Test
    fun `while the sheet slides away the machine still shows the take and does nothing`() =
        voiceTest { rig ->
            rig.recordTake(seconds = 17)
            rig.controller.keep()
            val machine = rig.controller.recorderMachine
            assertEquals(VoiceMachinePhase.RECORDED, machine.snapshot.phase)
            assertEquals(17_000, machine.snapshot.lengthMs)
            assertEquals(VoiceRecorderStage.REVIEW, rig.stage)
            VoiceMachineIntent.entries.forEach { assertFalse("$it", machine.send(it)) }
        }

    @Test
    fun `a take kept without a user is deleted, not attached`() =
        voiceTest { rig ->
            rig.recordTake()
            rig.userId = null
            rig.controller.keep()
            runCurrent()
            assertNull(rig.voice)
            assertEquals(0, rig.keeps)
            assertTrue(rig.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `a keep during a save does nothing, and the take can still be kept after it`() =
        voiceTest { rig ->
            rig.recordTake()
            rig.controller.beginCommit()
            rig.controller.keep()
            runCurrent()
            assertNull(rig.voice)
            assertEquals(VoiceSheet.RECORDER, rig.sheet)
            assertEquals(1, rig.forms.filesOnDisk.size)

            rig.controller.abortCommit(DataError.Quota)
            rig.controller.keep()
            runCurrent()
            assertEquals(AttachedVoice.UploadState.UPLOADED, rig.pending.state)
        }

    @Test
    fun `a take a save left behind goes with the form`() =
        voiceTest { rig ->
            rig.recordTake()
            rig.controller.beginCommit()
            rig.controller.keep()
            rig.controller.release()
            runCurrent()
            assertTrue(rig.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `nothing opens while the form saves`() =
        voiceTest { rig ->
            rig.keepTake()
            rig.isFrozen = true
            rig.controller.openRecorder()
            rig.controller.openListening()
            assertNull(rig.sheet)
        }

    @Test
    fun `leaving the sheet is refused while recording, asks with a take, and is free otherwise`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            assertTrue(rig.controller.mayLeaveRecorder())

            rig.record(3)
            assertFalse(rig.controller.mayLeaveRecorder())
            assertNull("no question over a running take", rig.question)

            rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
            runCurrent()
            assertFalse(rig.controller.mayLeaveRecorder())
            assertEquals(VoiceQuestion.DISCARD_TAKE, rig.question)
            assertEquals(VoiceSheet.RECORDER, rig.sheet)

            rig.controller.dismissQuestion()
            assertNull(rig.question)
            assertEquals(1, rig.forms.filesOnDisk.size)

            rig.controller.mayLeaveRecorder()
            rig.controller.confirmQuestion()
            runCurrent()
            assertNull(rig.sheet)
            assertNull(rig.voice)
            assertTrue(rig.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `a recorder sheet on its way out records nothing, however it was closed`() =
        voiceTest { rig ->
            val closings =
                listOf<() -> Unit>(
                    rig.controller::cancelRecorder,
                    rig.controller::closeRecorder,
                    {
                        rig.record()
                        rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
                        runCurrent()
                        rig.controller.cancelRecorder()
                        rig.controller.confirmQuestion()
                    },
                )
            closings.forEach { close ->
                rig.controller.openRecorder()
                close()
                runCurrent()
                assertNull(rig.sheet)
                val begun = rig.forms.machines.capture.beginCalls
                assertFalse(rig.controller.recorderMachine.snapshot.canRecord)
                assertFalse(rig.controller.recorderMachine.send(VoiceMachineIntent.RECORD))
                advanceTimeBy(1_000)
                assertEquals(begun, rig.forms.machines.capture.beginCalls)
            }
            rig.controller.openRecorder()
            assertTrue("a sheet opened again records", rig.controller.recorderMachine.send(VoiceMachineIntent.RECORD))
        }

    @Test
    fun `a listening sheet on its way out plays nothing and asks nothing`() =
        voiceTest { rig ->
            rig.keepTake()
            rig.controller.openListening()
            rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            rig.controller.closeListening()
            assertFalse(rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY))

            // A change of the voice while no sheet is up gives no key back.
            rig.keepTake()
            assertFalse(rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY))
            assertFalse(rig.controller.listeningMachine.send(VoiceMachineIntent.REDO))
            rig.controller.askToRemove()
            assertNull(rig.question)

            rig.controller.openListening()
            assertTrue(rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY))
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.controller.player.state.value)
            rig.controller.closeListening()
        }

    @Test
    fun `the listening sheet giving way to the recorder can neither close it nor ask over it`() =
        voiceTest { rig ->
            rig.keepTake()
            rig.controller.openListening()
            rig.controller.listeningMachine.send(VoiceMachineIntent.REDO)
            rig.controller.confirmQuestion()
            rig.controller.closeListening()
            rig.controller.askToRemove()
            assertEquals(VoiceSheet.RECORDER, rig.sheet)
            assertNull(rig.question)
            assertFalse(rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY))
        }

    @Test
    fun `a double tap opens the recorder once`() =
        voiceTest { rig ->
            rig.forms.microphone.isAllowed = false
            rig.controller.openRecorder()
            rig.controller.openRecorder()
            runCurrent()
            assertEquals(1, rig.asks)
        }

    @Test
    fun `cancel throws a running take away at once and asks only for a finished one`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            rig.record(3)
            rig.controller.cancelRecorder()
            runCurrent()
            assertNull(rig.sheet)
            assertFalse(rig.forms.machines.capture.isOpen)
            assertTrue(rig.forms.filesOnDisk.isEmpty())

            rig.recordTake()
            rig.controller.cancelRecorder()
            assertEquals(VoiceQuestion.DISCARD_TAKE, rig.question)
            assertEquals(VoiceSheet.RECORDER, rig.sheet)
        }

    @Test
    fun `redo in review silences the take, throws it away and waits for the record key`() =
        voiceTest { rig ->
            rig.recordTake()
            rig.controller.recorderMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.controller.player.state.value)

            rig.controller.recorderMachine.send(VoiceMachineIntent.REDO)
            advanceTimeBy(5_000)
            assertEquals(VoiceRecorderStage.READY, rig.stage)
            assertEquals(VoicePlayerState.Idle, rig.controller.player.state.value)
            assertTrue(rig.engines.last.isReleased)
            assertTrue(rig.forms.filesOnDisk.isEmpty())
            assertEquals(VoiceMachinePhase.EMPTY, rig.controller.recorderMachine.snapshot.phase)
        }

    @Test
    fun `a finished take is loaded, so it plays at once`() =
        voiceTest { rig ->
            rig.recordTake()
            assertEquals(VoicePlayerState.Ready, rig.controller.player.state.value)
            assertEquals(rig.forms.machines.capture.files, rig.engines.files)
        }

    /** Leaving the app stops the player; if its load was still running, the next play must load again. */
    @Test
    fun `a play after a stop that cancelled the load loads the take again`() =
        voiceTest { rig ->
            val gate = CompletableDeferred<Unit>()
            rig.engines.gate = gate
            rig.recordTake()
            assertEquals(VoicePlayerState.Loading, rig.controller.player.state.value)
            rig.controller.player.stop()
            assertEquals(VoicePlayerState.Idle, rig.controller.player.state.value)

            gate.complete(Unit)
            rig.controller.recorderMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.controller.player.state.value)
            rig.controller.player.stop()
        }

    @Test
    fun `leaving the app ends and keeps the take, and pauses the voice`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            rig.record(3)
            rig.controller.onStopped()
            runCurrent()
            assertEquals(VoiceRecorderStage.REVIEW, rig.stage)
            assertEquals(1, rig.forms.filesOnDisk.size)

            rig.controller.recorderMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            rig.controller.onStopped()
            assertEquals(VoicePlayerState.Paused, rig.controller.player.state.value)
        }

    // ---- The permission ----

    @Test
    fun `opening asks for the microphone, and a yes waits for the record key`() =
        voiceTest { rig ->
            rig.forms.microphone.isAllowed = false
            rig.controller.openRecorder()
            runCurrent()
            assertEquals(1, rig.asks)
            rig.forms.microphone.isAllowed = true
            rig.controller.onMicrophoneAnswer(granted = true)
            runCurrent()
            assertEquals(VoiceRecorderStage.READY, rig.stage)
            assertEquals(0, rig.forms.machines.capture.beginCalls)

            rig.record(2)
            assertEquals("asked once", 1, rig.asks)
            assertEquals(VoiceRecorderStage.RECORDING, rig.stage)
        }

    @Test
    fun `the record key asks again when it still may not, and a yes then records`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            rig.forms.microphone.isAllowed = false
            rig.controller.recorderMachine.send(VoiceMachineIntent.RECORD)
            runCurrent()
            assertEquals(1, rig.asks)
            assertEquals(0, rig.forms.machines.capture.beginCalls)
            rig.controller.onMicrophoneAnswer(granted = true)
            runCurrent()
            assertEquals(VoiceRecorderStage.RECORDING, rig.stage)
        }

    @Test
    fun `an allowed microphone is never asked for`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            rig.record(2)
            assertEquals(0, rig.asks)
        }

    @Test
    fun `a refusal says so, and coming back with it allowed gives the record key back`() =
        voiceTest { rig ->
            rig.forms.microphone.isAllowed = false
            rig.controller.openRecorder()
            runCurrent()
            rig.controller.onMicrophoneAnswer(granted = false)
            runCurrent()
            assertEquals(VoiceRecorderStage.DENIED, rig.stage)

            rig.controller.onResumed()
            runCurrent()
            assertEquals("still refused", VoiceRecorderStage.DENIED, rig.stage)

            rig.forms.microphone.isAllowed = true
            rig.controller.onResumed()
            runCurrent()
            assertEquals(VoiceRecorderStage.READY, rig.stage)
            assertEquals(VoiceMachinePhase.EMPTY, rig.controller.recorderMachine.snapshot.phase)
            rig.record(2)
            assertEquals(VoiceRecorderStage.RECORDING, rig.stage)
        }

    @Test
    fun `an answer that comes once the sheet is gone starts nothing`() =
        voiceTest { rig ->
            rig.forms.microphone.isAllowed = false
            rig.controller.openRecorder()
            rig.controller.recorderMachine.send(VoiceMachineIntent.RECORD)
            rig.controller.cancelRecorder()
            rig.controller.onMicrophoneAnswer(granted = true)
            assertFalse(rig.controller.recorderMachine.send(VoiceMachineIntent.RECORD))
            runCurrent()
            assertEquals(0, rig.forms.machines.capture.beginCalls)
            assertNull(rig.sheet)
        }

    @Test
    fun `a phone without a microphone records nothing, and still plays and removes a saved voice`() =
        voiceTest { rig ->
            rig.forms.microphone.exists = false
            assertFalse(rig.controller.canRecord)
            rig.controller.openRecorder()
            assertNull(rig.sheet)

            rig.controller.seedExisting(saved)
            rig.controller.openListening()
            val machine = rig.controller.listeningMachine
            assertTrue(machine.snapshot.canPlay)
            assertFalse(machine.snapshot.canRedo)
        }

    // ---- The listening sheet ----

    @Test
    fun `a kept voice plays from its recording, without a download`() =
        voiceTest { rig ->
            rig.keepTake()
            rig.controller.openListening()
            rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.controller.player.state.value)
            assertEquals(rig.pending.localFile, rig.engines.files.last())
            assertTrue(rig.repo.signedUrlRequests.isEmpty())

            rig.controller.closeListening()
            assertNull(rig.sheet)
            assertTrue(rig.engines.engines.none { it.isPlaying })
        }

    @Test
    fun `a saved voice downloads on its first play, never before`() =
        voiceTest { rig ->
            rig.controller.seedExisting(saved)
            rig.controller.openListening()
            runCurrent()
            assertTrue(rig.repo.signedUrlRequests.isEmpty())
            rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(listOf(saved.storagePath), rig.repo.signedUrlRequests)
            assertEquals(VoicePlayerState.Playing, rig.controller.player.state.value)
            rig.controller.closeListening()
        }

    @Test
    fun `a voice that would not load can be tried again by opening the sheet again`() =
        voiceTest { rig ->
            rig.controller.seedExisting(saved)
            rig.controller.openListening()
            rig.forms.machines.fetcher.results += IOException("offline")
            rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.controller.player.state.value)

            rig.controller.closeListening()
            rig.controller.openListening()
            assertTrue(rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY))
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.controller.player.state.value)
            rig.controller.closeListening()
        }

    @Test
    fun `record again asks, then opens the recorder, and the old voice stays until a new one is kept`() =
        voiceTest { rig ->
            rig.keepTake()
            val first = rig.pending
            rig.controller.openListening()
            rig.controller.listeningMachine.send(VoiceMachineIntent.REDO)
            assertEquals(VoiceQuestion.RECORD_AGAIN, rig.question)
            rig.controller.dismissQuestion()
            assertEquals(VoiceSheet.LISTENING, rig.sheet)

            rig.controller.listeningMachine.send(VoiceMachineIntent.REDO)
            rig.controller.confirmQuestion()
            assertEquals(VoiceSheet.RECORDER, rig.sheet)
            rig.record()
            rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
            runCurrent()
            rig.controller.mayLeaveRecorder()
            rig.controller.confirmQuestion()
            runCurrent()
            assertEquals("a dropped redo changes nothing", first, rig.pending)

            // What plays next is the voice of the form, not the take just dropped.
            rig.controller.openListening()
            rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(first.localFile, rig.engines.files.last())
            rig.controller.closeListening()

            rig.keepTake()
            assertEquals(listOf(first.storagePath), rig.repo.deletedPaths)
            assertFalse(first.localFile!!.exists())
            assertEquals(1, rig.forms.filesOnDisk.size)
        }

    @Test
    fun `remove asks, silences the voice, then deletes its file`() =
        voiceTest { rig ->
            rig.keepTake()
            val voice = rig.pending
            rig.controller.openListening()
            rig.controller.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            rig.controller.askToRemove()
            assertEquals(VoiceQuestion.REMOVE, rig.question)
            assertTrue(rig.repo.deletedPaths.isEmpty())

            rig.controller.confirmQuestion()
            assertTrue("silent before the file goes", rig.engines.last.isReleased)
            runCurrent()
            assertNull(rig.voice)
            assertNull(rig.sheet)
            assertEquals(listOf(voice.storagePath), rig.repo.deletedPaths)
            assertTrue(rig.forms.filesOnDisk.isEmpty())
            // The sheet on its way down still shows the voice it was about.
            assertEquals(5_000, rig.controller.listeningMachine.snapshot.lengthMs)
        }

    @Test
    fun `the page may ask to remove its voice with no sheet up, and the sheet's own key only over the sheet`() =
        voiceTest { rig ->
            rig.controller.askToRemoveFromPage()
            assertNull("no voice, nothing to ask", rig.question)
            rig.keepTake()
            rig.controller.askToRemove()
            assertNull("a sheet on its way down", rig.question)

            rig.controller.askToRemoveFromPage()
            assertEquals(VoiceQuestion.REMOVE, rig.question)
            rig.controller.dismissQuestion()
            assertNotNull(rig.voice)
            assertNull(rig.question)

            rig.controller.askToRemoveFromPage()
            rig.controller.confirmQuestion()
            runCurrent()
            assertNull(rig.voice)
            assertTrue(rig.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `a failed upload blocks the save and a retry unblocks it`() =
        voiceTest { rig ->
            rig.repo.uploadResults += listOf(IOException("offline"), IOException("offline"))
            rig.keepTake()
            assertEquals(VoiceBlock.UPLOADING, rig.controller.block)
            advanceTimeBy(2_001)
            assertEquals(VoiceBlock.FAILED, rig.controller.block)
            rig.controller.openListening()
            assertEquals(VoiceMachinePhase.UPLOAD_FAILED, rig.controller.listeningMachine.snapshot.phase)

            rig.controller.retryUpload()
            runCurrent()
            assertNull(rig.controller.block)
            assertEquals(VoiceMachinePhase.RECORDED, rig.controller.listeningMachine.snapshot.phase)
        }

    /** The sheet has no line for it: it goes, and the page says why. */
    @Test
    fun `another account's Retry in the sheet closes it and tells the page`() =
        voiceTest { rig ->
            rig.repo.uploadResults += listOf(IOException("offline"), IOException("offline"))
            rig.keepTake()
            advanceTimeBy(2_001)
            rig.controller.openListening()
            val sent = rig.repo.uploads.size
            rig.userId = "user-2"
            rig.controller.retryFromSheet()
            runCurrent()
            assertEquals(sent, rig.repo.uploads.size)
            assertNull(rig.sheet)
            assertEquals(1, rig.refusals)

            rig.userId = "user-1"
            rig.controller.openListening()
            rig.controller.retryFromSheet()
            runCurrent()
            assertEquals("the sheet stays with its upload", VoiceSheet.LISTENING, rig.sheet)
            assertNull(rig.controller.block)
            assertEquals(1, rig.refusals)
        }

    // ---- The save, and a screen that goes ----

    @Test
    fun `a save turns the take into the moment's voice and clears the phone`() =
        voiceTest { rig ->
            rig.keepTake()
            val voice = rig.pending
            rig.controller.beginCommit()
            assertEquals(voice.id, rig.controller.payload?.id)
            rig.controller.completeCommit()
            runCurrent()
            assertEquals(FormVoice.Existing(VoiceNote(voice.id, voice.storagePath, voice.durationMs)), rig.voice)
            assertTrue(rig.forms.filesOnDisk.isEmpty())
            rig.controller.cancel()
            runCurrent()
            assertTrue("a saved voice is never deleted", rig.repo.deletedPaths.isEmpty())
        }

    @Test
    fun `a save refused after the screen went deletes the take nothing points at`() =
        voiceTest { rig ->
            rig.keepTake()
            val voice = rig.pending
            rig.controller.beginCommit()
            rig.controller.cancel()
            rig.controller.release()
            runCurrent()
            assertTrue("the save may still land", rig.repo.deletedPaths.isEmpty())

            rig.controller.abortCommit(DataError.Quota)
            runCurrent()
            assertEquals(listOf(voice.storagePath), rig.repo.deletedPaths)
        }

    /** No answer is not a no: the moment may exist and point at the file, so it is left to the server's sweep. */
    @Test
    fun `a save without an answer after the screen went deletes nothing in Storage`() =
        voiceTest { rig ->
            rig.keepTake()
            rig.controller.beginCommit()
            rig.controller.release()
            rig.controller.abortCommit(DataError.Network)
            runCurrent()
            assertTrue(rig.repo.deletedPaths.isEmpty())
            assertTrue(rig.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `a screen that goes keeps an uploaded voice for its draft, and drops one that never landed`() =
        voiceTest { rig ->
            rig.keepTake()
            rig.controller.release()
            runCurrent()
            assertTrue(rig.repo.deletedPaths.isEmpty())
            assertTrue("no recording stays on the phone", rig.forms.filesOnDisk.isEmpty())

            val other = Rig(this)
            other.repo.onUpload = { CompletableDeferred<Unit>().await() }
            other.keepTake()
            val path = other.pending.storagePath
            other.scope.cancel()
            other.controller.release()
            runCurrent()
            assertTrue(path in other.repo.deletedPaths)
            assertTrue(other.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `a screen that goes while a take plays silences it before its file is deleted`() =
        voiceTest { rig ->
            rig.recordTake()
            rig.controller.recorderMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            rig.controller.release()
            assertTrue(rig.engines.last.isReleased)
            assertFalse(rig.engines.last.outlivedItsFile)
            runCurrent()
            assertTrue(rig.forms.filesOnDisk.isEmpty())
        }

    @Test
    fun `a screen that goes during a take closes the microphone and deletes the file`() =
        voiceTest { rig ->
            rig.controller.openRecorder()
            rig.record(3)
            rig.controller.release()
            assertFalse(rig.forms.machines.capture.isOpen)
            runCurrent()
            assertTrue(rig.forms.filesOnDisk.isEmpty())
            assertEquals(VoiceRecorderState.Idle, rig.controller.recorder.state.value)
        }

    // ---- Kept at once ----

    @Test
    fun `a take that is a moment by itself is kept as it stops, whatever stops it`() =
        voiceTest { rig ->
            val stops =
                mapOf<String, () -> Unit>(
                    "the key" to { rig.controller.recorderMachine.send(VoiceMachineIntent.STOP) },
                    "the app leaving" to { rig.controller.onStopped() },
                    "two quick stops" to {
                        rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
                        rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
                    },
                    "a stop and a cancel" to {
                        rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
                        rig.controller.cancelRecorder()
                    },
                    "a stop and a swipe" to {
                        rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
                        if (rig.controller.mayLeaveRecorder()) rig.controller.closeRecorder()
                    },
                )
            rig.keepsAtOnce = true
            for ((how, stop) in stops) {
                rig.keptAtOnce.clear()
                val before = rig.repo.uploads.size
                rig.controller.openRecorder()
                runCurrent()
                assertTrue(how, rig.controller.state.value.keepsAtOnce)
                rig.record()
                stop()
                runCurrent()
                assertNull(how, rig.sheet)
                assertNull(how, rig.question)
                assertEquals(how, listOf(true), rig.keptAtOnce)
                assertEquals(how, before + 1, rig.repo.uploads.size)
            }
        }

    @Test
    fun `a take that joins something is reviewed first`() =
        voiceTest { rig ->
            rig.recordTake()
            assertFalse(rig.controller.state.value.keepsAtOnce)
            assertEquals(VoiceSheet.RECORDER, rig.sheet)
            assertTrue(rig.repo.uploads.isEmpty())
            rig.controller.keep()
            assertEquals(listOf(false), rig.keptAtOnce)
        }

    /** Someone was picked, or a photo came, while the sheet was up. */
    @Test
    fun `a page that is empty no more at the stop gives the review back`() =
        voiceTest { rig ->
            rig.keepsAtOnce = true
            rig.controller.openRecorder()
            runCurrent()
            rig.record()
            rig.keepsAtOnce = false
            rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
            runCurrent()
            assertEquals(VoiceRecorderStage.REVIEW, rig.stage)
            assertFalse(rig.controller.state.value.keepsAtOnce)
            assertTrue(rig.repo.uploads.isEmpty())
        }

    @Test
    fun aNoteUnderOneSecondIsThrownAway() =
        voiceTest { rig ->
            for (atOnce in listOf(true, false)) {
                rig.keepsAtOnce = atOnce
                rig.controller.openRecorder()
                runCurrent()
                rig.forms.machines.capture.recordedMs = 999
                rig.controller.recorderMachine.send(VoiceMachineIntent.RECORD)
                advanceTimeBy(900)
                rig.controller.recorderMachine.send(VoiceMachineIntent.STOP)
                runCurrent()
                assertEquals("the sheet waits for another", VoiceSheet.RECORDER, rig.sheet)
                assertEquals(VoiceRecorderStage.READY, rig.stage)
                assertNull(rig.voice)
                assertEquals(0, rig.keeps)
                assertTrue(rig.repo.uploads.isEmpty())
                assertTrue(rig.forms.filesOnDisk.isEmpty())
                rig.controller.closeRecorder()
                runCurrent()
            }
        }
}
