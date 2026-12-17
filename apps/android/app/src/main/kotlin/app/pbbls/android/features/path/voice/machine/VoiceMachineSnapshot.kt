package app.pbbls.android.features.path.voice.machine

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.data.voice.VoiceLimits
import app.pbbls.android.features.path.voice.VoiceTimeFormat
import java.time.Instant

/** The last seconds before the cap that the machine warns about. */
private const val WARNING_SECONDS = 5

/**
 * Everything a machine shows that holds for a second or more (ports iOS `VoiceMachineSnapshot`, minus the sound level,
 * which nothing shows). A skin reads this and sends [VoiceMachineIntent]s; it holds no state of its own. The exact
 * position, which changes with every frame, is beside it: [VoiceMachineState.elapsedMs].
 */
@Immutable
data class VoiceMachineSnapshot(
    val phase: VoiceMachinePhase,
    /** Whole seconds into the take while recording, else into the voice. */
    val elapsedSeconds: Int = 0,
    /** The whole minute while recording, else the voice's length; 0 with no voice. */
    val lengthMs: Int = 0,
    val canRecord: Boolean = false,
    val canPlay: Boolean = false,
    val canStop: Boolean = false,
    val canRedo: Boolean = false,
    /** The moment's, for a skin that shows one. */
    val date: Instant? = null,
) {
    /** Whole seconds to the cap, so 60 at the start and 0 only at the cap; 0 when not recording. */
    val secondsLeft: Int
        get() =
            if (phase == VoiceMachinePhase.RECORDING) {
                (VoiceLimits.MAX_MS / 1_000 - elapsedSeconds).coerceAtLeast(0)
            } else {
                0
            }

    /** The last seconds of a take. */
    val isNearCap: Boolean get() = phase == VoiceMachinePhase.RECORDING && secondsLeft <= WARNING_SECONDS
}

/** The whole seconds into a voice and of it, as both the display and TalkBack say them; null with no voice. */
internal val VoiceMachineSnapshot.listeningSeconds: Pair<Int, Int>?
    get() {
        if (lengthMs <= 0) return null
        val total = VoiceTimeFormat.nearestSeconds(lengthMs)
        return elapsedSeconds.coerceIn(0, total) to total
    }
