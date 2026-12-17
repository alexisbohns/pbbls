package app.pbbls.android.features.path.voice.machine

import app.pbbls.android.core.data.voice.VoiceLimits

/** A snapshot as the state would make it in [phase], for tests that draw or press without an engine. */
internal fun machineSnapshot(
    phase: VoiceMachinePhase,
    elapsedMs: Int = 0,
    durationMs: Int = 42_000,
    canRecord: Boolean = true,
    canRedo: Boolean = true,
): VoiceMachineSnapshot {
    val recording = phase == VoiceMachinePhase.RECORDING
    val hasVoice =
        phase !in setOf(VoiceMachinePhase.EMPTY, VoiceMachinePhase.DENIED, VoiceMachinePhase.UNAVAILABLE)
    return VoiceMachineSnapshot(
        phase = phase,
        elapsedSeconds = elapsedMs / 1_000,
        lengthMs =
            when {
                recording -> VoiceLimits.MAX_MS
                hasVoice -> durationMs
                else -> 0
            },
        canRecord = canRecord && VoiceMachineIntent.RECORD in phase.accepts,
        canPlay = VoiceMachineIntent.PLAY in phase.accepts,
        canStop = VoiceMachineIntent.STOP in phase.accepts,
        canRedo = canRedo && VoiceMachineIntent.REDO in phase.accepts,
    )
}
