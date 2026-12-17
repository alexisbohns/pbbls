package app.pbbls.android.features.path.voice.machine.magneto

import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.EMPTY
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.PAUSED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.PLAYING
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.RECORDED
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase.RECORDING
import app.pbbls.android.features.path.voice.machine.machineSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/** How much tape each reel holds and how far it has turned (ports iOS `MagnetoTapeTests`). */
class MagnetoTapeTest {
    private val close = 0.01f

    /** The square root of the hub's area plus a share of the rest, worked out here and not read from the code. */
    private fun radius(seconds: Int) = sqrt(225f + 1375f * seconds / 60f)

    private fun assertPacks(
        message: String,
        supplySeconds: Int,
        takeUpSeconds: Int,
        phase: VoiceMachinePhase,
        elapsedMs: Int = 0,
        durationMs: Int = 42_000,
    ) {
        val snapshot = machineSnapshot(phase, elapsedMs, durationMs)
        assertEquals("$message: supply", radius(supplySeconds), MagnetoTape.supplyRadius(snapshot), close)
        assertEquals("$message: take-up", radius(takeUpSeconds), MagnetoTape.takeUpRadius(snapshot), close)
    }

    @Test
    fun `a bare hub holds no tape and a full minute fills the reel`() {
        assertEquals(15f, MagnetoTape.packRadius(0), close)
        assertEquals(40f, MagnetoTape.packRadius(60_000), close)
        assertEquals("out of range is clamped", 15f, MagnetoTape.packRadius(-3_000), close)
        assertEquals("out of range is clamped", 40f, MagnetoTape.packRadius(90_000), close)
    }

    @Test
    fun `a pack's area grows with the seconds on it, not its radius`() {
        assertEquals(23.85f, MagnetoTape.packRadius(15_000), close)
        assertEquals(28.61f, MagnetoTape.packRadius(26_000), 0.05f)
    }

    @Test
    fun `while recording the supply holds what is left of the minute`() {
        assertPacks("start", 60, 0, RECORDING, 0)
        assertPacks("8 s", 52, 8, RECORDING, 8_000)
        assertPacks("42 s", 18, 42, RECORDING, 42_000)
        assertPacks("the cap", 0, 60, RECORDING, 60_000)
    }

    @Test
    fun `a voice winds from the supply to the take-up as it plays`() {
        assertPacks("at rest", 42, 0, RECORDED)
        assertPacks("8 s in", 34, 8, PLAYING, 8_000)
        assertPacks("the end", 0, 42, PLAYING, 42_000)
        assertPacks("a full minute at rest", 60, 0, RECORDED, 0, 60_000)
    }

    @Test
    fun `with no voice the supply is full`() {
        listOf(EMPTY, VoiceMachinePhase.UNAVAILABLE, VoiceMachinePhase.DENIED).forEach { assertPacks(it.name, 60, 0, it) }
        assertPacks("loading a voice of unknown length", 60, 0, VoiceMachinePhase.LOADING, durationMs = 0)
    }

    @Test
    fun `the reels turn 120 degrees a second and hold their angle in a pause`() {
        assertEquals(300f, MagnetoTape.degrees(machineSnapshot(RECORDING, 2_500), reduceMotion = false), close)
        assertEquals(240f, MagnetoTape.degrees(machineSnapshot(PLAYING, 5_000), reduceMotion = false), close)
        assertEquals(240f, MagnetoTape.degrees(machineSnapshot(PAUSED, 5_000), reduceMotion = false), close)
        assertEquals(0f, MagnetoTape.degrees(machineSnapshot(RECORDED), reduceMotion = false), close)
    }

    @Test
    fun `reduced motion keeps the reels still`() {
        assertEquals(0f, MagnetoTape.degrees(machineSnapshot(RECORDING, 20_500), reduceMotion = true), close)
        assertEquals(0f, MagnetoTape.degrees(machineSnapshot(PLAYING, 5_300), reduceMotion = true), close)
    }
}
