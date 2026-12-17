package app.pbbls.android.features.path.voice.machine.magneto

import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.EMPTY
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.PLAYING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.RECORDED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.RECORDING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.UNAVAILABLE
import app.pbbls.android.features.path.voice.machine.machineSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the magnéto shows and what its record key does (ports the magnéto half of iOS `VoiceMachineHostTests`). */
class MagnetoReadoutTest {
    private fun readout(
        phase: VoiceMachinePhase,
        elapsedMs: Int = 0,
        durationMs: Int = 42_000,
    ) = MagnetoReadout.of(machineSnapshot(phase, elapsedMs, durationMs))

    @Test
    fun `before a take the display reads the whole minute left`() {
        assertEquals(MagnetoReadout("1:00", total = null, isRecording = false, isWarning = false), readout(EMPTY))
    }

    @Test
    fun `recording reads the time left, rounded up, and warns in the last five seconds`() {
        assertEquals(MagnetoReadout("1:00", total = null, isRecording = true, isWarning = false), readout(RECORDING, 0))
        assertEquals(MagnetoReadout("0:40", total = null, isRecording = true, isWarning = false), readout(RECORDING, 20_300))
        assertEquals(MagnetoReadout("0:04", total = null, isRecording = true, isWarning = true), readout(RECORDING, 56_500))
    }

    @Test
    fun `listening reads the time into the take over its length`() {
        assertEquals(MagnetoReadout("0:21", total = "/ 0:42", isRecording = false, isWarning = false), readout(PLAYING, 21_800))
        assertEquals("0:00", readout(RECORDED).time)
        assertEquals("the length rounds to the nearest second", "/ 0:43", readout(RECORDED, 0, 42_500).total)
        assertEquals("the time never passes the length", "0:42", readout(PLAYING, 42_400, 42_400).time)
    }

    @Test
    fun `the record key records, stops its own take, and is dead otherwise`() {
        val expected =
            mapOf(EMPTY to VoiceMachineIntent.RECORD, RECORDING to VoiceMachineIntent.STOP, UNAVAILABLE to VoiceMachineIntent.RECORD)
        VoiceMachinePhase.entries.forEach { phase ->
            assertEquals(phase.name, expected[phase], machineSnapshot(phase, 1_000).recordKeyIntent)
        }
        assertNull(machineSnapshot(EMPTY, canRecord = false).recordKeyIntent)
        assertNull(machineSnapshot(UNAVAILABLE, canRecord = false).recordKeyIntent)
    }
}
