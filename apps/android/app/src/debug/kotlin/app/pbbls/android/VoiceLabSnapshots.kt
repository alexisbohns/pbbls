package app.pbbls.android

import app.pbbls.android.core.data.voice.VoiceLimits
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot

/** The machine stopped in one [phase], at the seconds iOS's references use. For the lab and the previews. */
fun voiceMachineAt(
    phase: VoiceMachinePhase,
    elapsedSeconds: Int = 0,
    durationMs: Int = 42_000,
    /** An unavailable machine offers play only where there is a stored voice to try again. */
    canPlay: Boolean = phase != VoiceMachinePhase.UNAVAILABLE && VoiceMachineIntent.PLAY in phase.accepts,
): VoiceMachineSnapshot =
    VoiceMachineSnapshot(
        phase = phase,
        elapsedSeconds = elapsedSeconds,
        lengthMs = if (phase == VoiceMachinePhase.RECORDING) VoiceLimits.MAX_MS else durationMs,
        canRecord = VoiceMachineIntent.RECORD in phase.accepts,
        canPlay = canPlay,
        canStop = VoiceMachineIntent.STOP in phase.accepts,
        canRedo = VoiceMachineIntent.REDO in phase.accepts,
    )
