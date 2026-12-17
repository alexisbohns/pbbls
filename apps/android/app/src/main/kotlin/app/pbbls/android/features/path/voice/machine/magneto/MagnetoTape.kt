package app.pbbls.android.features.path.voice.machine.magneto

import app.pbbls.android.core.data.voice.VoiceLimits
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot
import kotlin.math.sqrt

/**
 * How much tape sits on each reel and how far the reels have turned (ports iOS `MagnetoTape`), in the machine's
 * units. A pack's area, not its radius, follows the seconds on it, so the radius runs along a square root.
 */
internal object MagnetoTape {
    const val HUB_RADIUS = 15f
    const val FULL_RADIUS = 40f
    private const val DEGREES_PER_SECOND = 120

    fun packRadius(ms: Int): Float {
        val share = ms.coerceIn(0, VoiceLimits.MAX_MS) / VoiceLimits.MAX_MS.toFloat()
        val bare = HUB_RADIUS * HUB_RADIUS
        return sqrt(bare + share * (FULL_RADIUS * FULL_RADIUS - bare))
    }

    /** What is left: of the minute while recording, of the voice otherwise. Full with no voice. */
    fun supplyRadius(snapshot: VoiceMachineSnapshot): Float = packRadius(if (snapshot.hasTape) snapshot.remainingMs else VoiceLimits.MAX_MS)

    /** What was recorded or heard. */
    fun takeUpRadius(snapshot: VoiceMachineSnapshot): Float = packRadius(if (snapshot.hasTape) snapshot.elapsedMs else 0)

    /** A pure function of the position, so a pause holds it. */
    fun degrees(
        snapshot: VoiceMachineSnapshot,
        reduceMotion: Boolean,
    ): Float = if (reduceMotion) 0f else (snapshot.elapsedMs * DEGREES_PER_SECOND % 360_000) / 1_000f

    private val VoiceMachineSnapshot.hasTape: Boolean get() = phase == VoiceMachinePhase.RECORDING || durationMs > 0
}
