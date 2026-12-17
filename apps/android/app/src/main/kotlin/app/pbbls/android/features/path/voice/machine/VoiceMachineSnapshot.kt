package app.pbbls.android.features.path.voice.machine

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.data.voice.VoiceLimits
import java.time.Instant

/** The last seconds before the cap that the machine warns about. */
private const val WARNING_SECONDS = 5

/**
 * Everything a machine draws, as one value (ports iOS `VoiceMachineSnapshot`, minus the sound level, which nothing
 * shows). A skin reads this and sends [VoiceMachineIntent]s; it holds no state of its own.
 */
@Immutable
data class VoiceMachineSnapshot(
    val phase: VoiceMachinePhase,
    /** Into the take while recording, else into the voice. */
    val elapsedMs: Int = 0,
    /** The take's length so far, or the voice's; 0 with no voice. */
    val durationMs: Int = 0,
    /** To the cap while recording, else to the end. */
    val remainingMs: Int = 0,
    val canRecord: Boolean = false,
    val canPlay: Boolean = false,
    val canStop: Boolean = false,
    val canRedo: Boolean = false,
    /** The moment's, for a skin that shows one. */
    val date: Instant? = null,
) {
    /** Whole seconds to the cap, rounded up, so 60 at the start and 0 only at the cap; 0 when not recording. */
    val secondsLeft: Int
        get() =
            if (phase == VoiceMachinePhase.RECORDING) {
                ((remainingMs + 999) / 1_000).coerceIn(0, VoiceLimits.MAX_MS / 1_000)
            } else {
                0
            }

    /** The last seconds of a take. */
    val isNearCap: Boolean get() = phase == VoiceMachinePhase.RECORDING && secondsLeft <= WARNING_SECONDS
}

/** The whole seconds into a voice and of it, as both the display and TalkBack say them; null with no voice. */
internal val VoiceMachineSnapshot.listeningSeconds: Pair<Int, Int>?
    get() {
        if (durationMs <= 0) return null
        val total = ((durationMs + 500) / 1_000).coerceAtLeast(1)
        return (elapsedMs / 1_000).coerceIn(0, total) to total
    }
