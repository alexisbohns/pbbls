package app.pbbls.android

import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyHapticPlaying

private const val TAG = "ceremony-lab"

/** A hum is a train of ticks this far apart, in seconds. */
private const val TRAIN = 0.045

/** A phone takes only so many blows at once: a score is handed over by pieces this long, in seconds. */
private const val PIECE = 0.9

/**
 * The other way to feel a ceremony, for the lab to compare (#1692): the phone's own blows (`PRIMITIVE_…`), crisp but with no
 * hum between them. The app plays `StoneCeremonyVibrator`.
 */
class CeremonyBlows(
    private val vibrator: Vibrator,
) : StoneCeremonyHapticPlaying {
    private class Blow(
        val at: Double,
        val primitive: Int,
        val force: Double,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val touch = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()

    private fun now() = System.nanoTime() / 1e9

    override fun play(
        score: StoneBirthFeel,
        begin: Double,
    ) {
        stop()
        val elapsed = now() - begin
        val blows = (taps(score) + trains(score)).filter { it.at >= elapsed }.sortedBy { it.at }
        for ((piece, those) in blows.groupBy { (it.at / PIECE).toInt() }) {
            handler.postDelayed({ hand(those, begin) }, ((piece * PIECE - elapsed) * 1000).toLong().coerceAtLeast(0))
        }
    }

    private fun taps(score: StoneBirthFeel) =
        score.taps.map {
            val primitive = if (it.edge >= 0.5) Composition.PRIMITIVE_CLICK else Composition.PRIMITIVE_THUD
            Blow(it.at, primitive, it.force)
        }

    /** Clear of the taps, which would push them back. */
    private fun trains(score: StoneBirthFeel) =
        score.hums.flatMap { hum ->
            List((hum.lasts / TRAIN).toInt()) { i ->
                val at = i * TRAIN
                val force = hum.force[(at / hum.lasts * (hum.force.size - 1)).toInt()]
                Blow(hum.at + at, Composition.PRIMITIVE_LOW_TICK, force)
            }.filter { tick -> tick.force > 0.02 && score.taps.none { tick.at in it.at - TRAIN..it.at + TRAIN * 2 } }
        }

    private fun hand(
        blows: List<Blow>,
        begin: Double,
    ) {
        val composition = VibrationEffect.startComposition()
        // Each is placed from the end of the one before.
        var end = now()
        for (blow in blows) {
            val lasts = vibrator.getPrimitiveDurations(blow.primitive).single() / 1000.0
            val wait = (begin + blow.at - end).coerceAtLeast(0.0)
            composition.addPrimitive(blow.primitive, blow.force.toFloat().coerceIn(0f, 1f), (wait * 1000).toInt())
            end += wait + lasts
        }
        try {
            vibrator.vibrate(composition.compose(), touch)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "the phone refuses these blows", e)
        }
    }

    override fun stop() {
        handler.removeCallbacksAndMessages(null)
        vibrator.cancel()
    }
}

@Composable
fun rememberCeremonyBlows(): CeremonyBlows {
    val context = LocalContext.current
    return remember(context) { CeremonyBlows(context.getSystemService(VibratorManager::class.java).defaultVibrator) }
}
