package app.pbbls.android.features.path.complete.ceremony

import android.os.VibrationAttributes
import android.os.VibrationEffect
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
 * The stone ceremony's haptics on this phone (#1692): an act's score as one waveform. `USAGE_TOUCH`, as the month intro's, so
 * Android's touch feedback setting governs it. [enabled] is Pebbles' own switch, asked at every score.
 */
class StoneCeremonyVibrator(
    private val vibrator: Vibrator?,
    private val enabled: () -> Boolean,
    /** The clock of the screen's frames. */
    private val now: () -> Double = { System.nanoTime() / 1e9 },
) : StoneCeremonyHapticPlaying {
    /** When what plays is over: a vibration that is not ours is never cut. */
    private var ends = 0.0

    override fun play(
        score: StoneBirthFeel,
        begin: Double,
    ) {
        if (vibrator?.hasVibrator() != true || !enabled()) return stop()
        val start = now()
        val hasAmplitude = vibrator.hasAmplitudeControl()
        val wave = StoneCeremonyWaveform.of(score, elapsed = start - begin, hasAmplitude)
        if (wave.timings.isEmpty()) return stop()
        try {
            val amplitudes = wave.amplitudes.toIntArray()
            vibrator.vibrate(VibrationEffect.createWaveform(wave.timings.toLongArray(), amplitudes, NO_REPEAT), TOUCH)
            ends = start + wave.lasts / 1000.0
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "ceremony haptics refused", e)
        }
    }

    override fun stop() {
        if (now() < ends) vibrator?.cancel()
        ends = 0.0
    }

    private companion object {
        const val TAG = "ceremony"
        const val NO_REPEAT = -1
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
