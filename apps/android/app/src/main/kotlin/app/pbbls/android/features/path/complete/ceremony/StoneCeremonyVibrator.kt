package app.pbbls.android.features.path.complete.ceremony

import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import app.pbbls.android.core.common.stones.StoneBirthFeel

/**
 * The stone ceremony's haptics on this phone (#1692): an act's score as a train of its smallest blows
 * ([StoneCeremonyTicks]), or as one waveform where it lacks them. `USAGE_TOUCH`, as the month intro's, so
 * Android's touch feedback setting governs it. [enabled] is Pebbles' own switch, asked at every score.
 */
class StoneCeremonyVibrator(
    private val vibrator: Vibrator?,
    private val enabled: () -> Boolean,
    /** The clock of the screen's frames. */
    private val now: () -> Double = { System.nanoTime() / 1e9 },
) : StoneCeremonyHapticPlaying {
    private val handler = Handler(Looper.getMainLooper())

    private val hasTicks by lazy { vibrator?.areAllPrimitivesSupported(*PRIMITIVES.values.toIntArray()) == true }

    /** When what plays is over: a vibration that is not ours is never cut. */
    private var ends = 0.0

    override fun play(
        score: StoneBirthFeel,
        begin: Double,
    ) {
        stop()
        if (vibrator?.hasVibrator() != true || !enabled()) return
        if (hasTicks) vibrator.playTicks(score, begin) else vibrator.playWave(score, begin)
    }

    override fun stop() {
        handler.removeCallbacksAndMessages(null)
        if (now() < ends) vibrator?.cancel()
        ends = 0.0
    }

    private fun Vibrator.playTicks(
        score: StoneBirthFeel,
        begin: Double,
    ) {
        val elapsed = now() - begin
        val ticks = StoneCeremonyTicks.of(score, elapsed) { lasts(it) }
        val last = ticks.lastOrNull() ?: return
        ends = begin + last.at + lasts(last.kind)
        for ((piece, those) in ticks.groupBy { (it.at / PIECE).toInt() }) {
            val wait = piece * PIECE - elapsed
            if (wait <= 0) hand(those, begin) else handler.postDelayed({ hand(those, begin) }, (wait * 1000).toLong())
        }
    }

    private fun Vibrator.hand(
        ticks: List<CeremonyTick>,
        begin: Double,
    ) {
        val composition = VibrationEffect.startComposition()
        // Each is placed from the end of the one before.
        var end = now()
        for (tick in ticks) {
            val wait = (begin + tick.at - end).coerceAtLeast(0.0)
            composition.addPrimitive(PRIMITIVES.getValue(tick.kind), tick.force.toFloat().coerceIn(0f, 1f), (wait * 1000).toInt())
            end += wait + lasts(tick.kind)
        }
        send(composition.compose())
    }

    private fun Vibrator.lasts(kind: CeremonyTick.Kind): Double =
        getPrimitiveDurations(PRIMITIVES.getValue(kind)).single().coerceAtLeast(SHORTEST_MS) / 1000.0

    private fun Vibrator.playWave(
        score: StoneBirthFeel,
        begin: Double,
    ) {
        val start = now()
        val wave = StoneCeremonyWaveform.of(score, elapsed = start - begin, hasAmplitudeControl())
        if (wave.timings.isEmpty()) return
        ends = start + wave.lasts / 1000.0
        send(VibrationEffect.createWaveform(wave.timings.toLongArray(), wave.amplitudes.toIntArray(), NO_REPEAT))
    }

    private fun Vibrator.send(effect: VibrationEffect) {
        try {
            vibrate(effect, TOUCH)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "ceremony haptics refused", e)
        }
    }

    private companion object {
        const val TAG = "ceremony"
        const val NO_REPEAT = -1

        /** A phone takes only so many blows at once: a score is handed over by pieces this long, in seconds. */
        const val PIECE = 0.9

        /** Some phones say 0, and a train of blows of no length would never end. */
        const val SHORTEST_MS = 5

        val PRIMITIVES =
            mapOf(
                CeremonyTick.Kind.GRAIN to Composition.PRIMITIVE_LOW_TICK,
                CeremonyTick.Kind.SMALL to Composition.PRIMITIVE_TICK,
                CeremonyTick.Kind.FULL to Composition.PRIMITIVE_CLICK,
            )
        val TOUCH: VibrationAttributes = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()
    }
}

/** [enabled] is Pebbles' switch, read live. */
@Composable
fun rememberStoneCeremonyVibrator(enabled: () -> Boolean): StoneCeremonyVibrator {
    val context = LocalContext.current
    val isEnabled by rememberUpdatedState(enabled)
    return remember(context) {
        StoneCeremonyVibrator(context.getSystemService(VibratorManager::class.java)?.defaultVibrator, { isEnabled() })
    }
}
