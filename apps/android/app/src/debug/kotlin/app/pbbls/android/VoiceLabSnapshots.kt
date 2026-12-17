package app.pbbls.android

import app.pbbls.android.core.data.voice.VoiceLimits
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot

/** The machine stopped in one [phase], at the seconds iOS's references use. For the lab and the previews. */
fun voiceMachineAt(
    phase: VoiceMachinePhase,
    elapsedMs: Int = 0,
    durationMs: Int = 42_000,
): VoiceMachineSnapshot {
    val recording = phase == VoiceMachinePhase.RECORDING
    return VoiceMachineSnapshot(
        phase = phase,
        elapsedMs = elapsedMs,
        durationMs = if (recording) elapsedMs else durationMs,
        remainingMs = if (recording) VoiceLimits.MAX_MS - elapsedMs else durationMs - elapsedMs,
        canRecord = VoiceMachineIntent.RECORD in phase.accepts,
        canPlay = VoiceMachineIntent.PLAY in phase.accepts,
        canStop = VoiceMachineIntent.STOP in phase.accepts,
        canRedo = VoiceMachineIntent.REDO in phase.accepts,
    )
}
