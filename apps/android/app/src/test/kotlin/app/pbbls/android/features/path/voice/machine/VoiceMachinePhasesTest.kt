package app.pbbls.android.features.path.voice.machine

import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.model.AttachedVoice.UploadState
import app.pbbls.android.core.model.RecordedVoice
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.PAUSE
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.PLAY
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.RECORD
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.REDO
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.RETRY_UPLOAD
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent.STOP
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.DENIED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.EMPTY
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.FINISHED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.LOADING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.PAUSED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.PLAYING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.RECORDED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.RECORDING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.UNAVAILABLE
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.UPLOADING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.UPLOAD_FAILED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The phase table and what each phase accepts (ports iOS `VoiceMachinePhaseLogicTests` and the host's key rules). */
class VoiceMachinePhasesTest {
    private val take = VoiceRecorderState.Finished(RecordedVoice(File("take.m4a"), 4_000))
    private val recording = VoiceRecorderState.Recording(3)

    private val player = VoicePlayerState.Idle
    private val ready = VoicePlayerState.Ready

    private class Row(
        val name: String,
        val expected: VoiceMachinePhase,
        val recorder: VoiceRecorderState? = VoiceRecorderState.Idle,
        val player: VoicePlayerState = VoicePlayerState.Idle,
        val upload: UploadState? = null,
        val hasVoice: Boolean = false,
        val playedToEnd: Boolean = false,
    )

    private val rows =
        listOf(
            Row("denied beats everything", DENIED, VoiceRecorderState.Denied, VoicePlayerState.Playing, UploadState.FAILED, true),
            Row("failed recorder reads unavailable", UNAVAILABLE, VoiceRecorderState.Failed),
            Row("failed recorder beats an upload", UNAVAILABLE, VoiceRecorderState.Failed, player, UploadState.UPLOADING, true),
            Row("recording", RECORDING, recording),
            Row("recording beats a playing player", RECORDING, recording, VoicePlayerState.Playing, null, true),
            Row("recording beats an upload", RECORDING, recording, player, UploadState.FAILED, true),
            Row("upload failed", UPLOAD_FAILED, player = ready, upload = UploadState.FAILED, hasVoice = true),
            Row("upload failed with a player at rest", UPLOAD_FAILED, upload = UploadState.FAILED, hasVoice = true),
            Row("uploading", UPLOADING, player = ready, upload = UploadState.UPLOADING, hasVoice = true),
            Row("uploading beats loading", UPLOADING, player = VoicePlayerState.Loading, upload = UploadState.UPLOADING, hasVoice = true),
            Row("player loading", LOADING, player = VoicePlayerState.Loading, hasVoice = true),
            Row("player unavailable", UNAVAILABLE, player = VoicePlayerState.Unavailable, hasVoice = true),
            Row("player playing", PLAYING, player = VoicePlayerState.Playing, hasVoice = true),
            Row("player paused", PAUSED, player = VoicePlayerState.Paused, hasVoice = true),
            Row("playing beats a failed upload", PLAYING, player = VoicePlayerState.Playing, upload = UploadState.FAILED, hasVoice = true),
            Row("playing beats an upload", PLAYING, player = VoicePlayerState.Playing, upload = UploadState.UPLOADING, hasVoice = true),
            Row("paused beats a failed upload", PAUSED, player = VoicePlayerState.Paused, upload = UploadState.FAILED, hasVoice = true),
            Row("ready after playing to the end", FINISHED, player = ready, hasVoice = true, playedToEnd = true),
            Row("uploaded is no phase", FINISHED, player = ready, upload = UploadState.UPLOADED, hasVoice = true, playedToEnd = true),
            Row("ready, not played to the end", RECORDED, player = ready, hasVoice = true),
            Row("uploaded falls through to recorded", RECORDED, player = ready, upload = UploadState.UPLOADED, hasVoice = true),
            Row("a saved voice, nothing loaded", RECORDED, hasVoice = true),
            Row("no recorder, a saved voice", RECORDED, recorder = null, hasVoice = true),
            Row("a take just finished, whatever the caller says", RECORDED, take),
            Row("nothing loaded ignores played to the end", RECORDED, hasVoice = true, playedToEnd = true),
            Row(
                "upload failed beats played to the end",
                UPLOAD_FAILED,
                player = ready,
                upload = UploadState.FAILED,
                hasVoice = true,
                playedToEnd = true,
            ),
            Row("a take played to the end", FINISHED, take, ready, playedToEnd = true),
            Row("played to the end with nothing to play", EMPTY, player = ready, playedToEnd = true),
            Row("everything idle, no voice", EMPTY),
            Row("no recorder and no voice", EMPTY, recorder = null),
            Row("nothing but an uploaded flag", EMPTY, upload = UploadState.UPLOADED),
        )

    @Test
    fun `the phase follows the table, first match wins`() {
        rows.forEach { row ->
            assertEquals(row.name, row.expected, voiceMachinePhase(row.recorder, row.player, row.upload, row.playedToEnd, row.hasVoice))
        }
        assertEquals("every phase is reached", VoiceMachinePhase.entries.toSet(), rows.map { it.expected }.toSet())
    }

    @Test
    fun `each phase accepts exactly its intents`() {
        val expected =
            mapOf(
                EMPTY to setOf(RECORD),
                RECORDING to setOf(STOP),
                RECORDED to setOf(PLAY, REDO),
                FINISHED to setOf(PLAY, REDO),
                PLAYING to setOf(PAUSE, STOP, REDO),
                PAUSED to setOf(PLAY, STOP, REDO),
                UPLOADING to setOf(PLAY, REDO),
                UPLOAD_FAILED to setOf(RETRY_UPLOAD, PLAY, REDO),
                UNAVAILABLE to setOf(RECORD, PLAY, REDO),
                LOADING to emptySet(),
                DENIED to emptySet(),
            )
        assertEquals(expected, VoiceMachinePhase.entries.associateWith { it.accepts })
    }

    @Test
    fun `the tape moves only while recording or playing`() {
        assertEquals(setOf(RECORDING, PLAYING), VoiceMachinePhase.entries.filter { it.isMoving }.toSet())
    }

    // ---- The keys on offer ----

    private fun keys(snapshot: VoiceMachineSnapshot) = snapshot.keys.map { it.slot to it.intent }

    @Test
    fun `the keys on offer follow the phase, in the drawn order`() {
        val (record, play, redo) = VoiceMachineSlot.entries
        assertEquals(listOf(record to RECORD), keys(machineSnapshot(EMPTY)))
        assertEquals(listOf(record to STOP), keys(machineSnapshot(RECORDING, 20_000)))
        assertEquals(listOf(play to PLAY, redo to REDO), keys(machineSnapshot(RECORDED)))
        assertEquals(listOf(record to STOP, play to PAUSE, redo to REDO), keys(machineSnapshot(PLAYING, 21_000)))
        assertEquals(listOf(record to STOP, play to PLAY, redo to REDO), keys(machineSnapshot(PAUSED, 21_000)))
        assertEquals(listOf(record to RECORD, redo to REDO), keys(machineSnapshot(UNAVAILABLE)))
        assertEquals(
            "a voice that would not play can be tried again",
            listOf(record to RECORD, play to PLAY, redo to REDO),
            keys(machineSnapshot(UNAVAILABLE, canPlay = true)),
        )
        assertEquals(emptyList<Any>(), keys(machineSnapshot(DENIED)))
        assertEquals(emptyList<Any>(), keys(machineSnapshot(LOADING)))
    }

    @Test
    fun `retry is the screen's button, never a key`() {
        assertEquals(listOf(PLAY, REDO), machineSnapshot(UPLOAD_FAILED).keys.map { it.intent })
    }

    @Test
    fun `what the context cannot do is not offered`() {
        assertEquals(listOf(PLAY), machineSnapshot(RECORDED, canRedo = false).keys.map { it.intent })
        assertEquals(listOf(REDO), machineSnapshot(UNAVAILABLE, canRecord = false).keys.map { it.intent })
    }

    // ---- The seconds left ----

    @Test
    fun `seconds left round up, and the last five warn`() {
        assertEquals(60, machineSnapshot(RECORDING, 0).secondsLeft)
        assertEquals(6, machineSnapshot(RECORDING, 54_200).secondsLeft)
        assertFalse(machineSnapshot(RECORDING, 54_200).isNearCap)
        assertEquals(5, machineSnapshot(RECORDING, 55_000).secondsLeft)
        assertTrue(machineSnapshot(RECORDING, 55_000).isNearCap)
        assertEquals(1, machineSnapshot(RECORDING, 59_900).secondsLeft)
        assertEquals(0, machineSnapshot(RECORDING, 60_000).secondsLeft)
        assertEquals(0, machineSnapshot(PLAYING, 40_000).secondsLeft)
        assertFalse(machineSnapshot(PLAYING, 40_000).isNearCap)
    }
}
