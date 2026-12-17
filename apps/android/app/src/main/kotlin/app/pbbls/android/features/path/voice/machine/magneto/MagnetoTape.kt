package app.pbbls.android.features.path.voice.machine.magneto

import app.pbbls.android.core.data.voice.VoiceLimits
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

    /** What is left of [lengthMs]: the minute while recording, the voice otherwise. Full with no voice. */
    fun supplyRadius(
        lengthMs: Int,
        elapsedMs: Int,
    ): Float = packRadius(if (lengthMs > 0) lengthMs - elapsedMs else VoiceLimits.MAX_MS)

    /** What was recorded or heard. */
    fun takeUpRadius(
        lengthMs: Int,
        elapsedMs: Int,
    ): Float = packRadius(if (lengthMs > 0) elapsedMs else 0)

    /** A pure function of the position, so a pause holds it. */
    fun degrees(
        elapsedMs: Int,
        reduceMotion: Boolean,
    ): Float = if (reduceMotion) 0f else (elapsedMs * DEGREES_PER_SECOND % 360_000) / 1_000f
}
