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
    val length =
        if (recording) {
            elapsedMs
        } else if (hasVoice) {
            durationMs
        } else {
            0
        }
    return VoiceMachineSnapshot(
        phase = phase,
        elapsedMs = elapsedMs,
        durationMs = length,
        remainingMs = if (recording) VoiceLimits.MAX_MS - elapsedMs else length - elapsedMs,
        canRecord = canRecord && VoiceMachineIntent.RECORD in phase.accepts,
        canPlay = VoiceMachineIntent.PLAY in phase.accepts,
        canStop = VoiceMachineIntent.STOP in phase.accepts,
        canRedo = canRedo && VoiceMachineIntent.REDO in phase.accepts,
    )
}
