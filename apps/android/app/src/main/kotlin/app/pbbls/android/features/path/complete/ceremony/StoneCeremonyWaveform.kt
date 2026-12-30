package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.hash
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One vibration: how long each step lasts, in ms, and its amplitude, 0 to 255. */
data class CeremonyWaveform(
    val timings: List<Long>,
    val amplitudes: List<Int>,
) {
    val lasts: Long get() = timings.sum()
}

/**
 * For the phones without the blows of [StoneCeremonyTicks]: a score as the one vibration Android plays at a time (#1692): the hums and the taps together, each tap cut into the hum
 * it falls in. A waveform has no edge to give, so a dry tap is short, with a silence after it, and a dull one longer.
 *
 * The grain under the tool is left out: iOS lays it over a hum that never stops, but here it would cut the hum ten times a
 * second, and the hand would feel dots where the eye sees a line. The tool's hum swells instead, low and never evenly: a force that does not change is
 * a phone that rings.
 */
object StoneCeremonyWaveform {
    /** How often a hum's force is read again. */
    private const val STEP_MS = 20L
    private const val DRY_MS = 10.0
    private const val DULL_MS = 24.0

    /** What makes a tap stand out of a hum. */
    private const val SILENCE_MS = 14L

    /** The tool's share of the score's force, and what a grain of [GRAIN_MS] adds at most. */
    private const val TOOL = 0.18
    private const val GRAIN = 0.3
    private const val GRAIN_MS = 20.0

    /** The blow that enters a stroke belongs to the stroke. */
    private const val ENTRY = 0.6

    /** The tool lifts before it enters another stroke. */
    private const val LIFT_MS = 30L

    /** Under it, taps lost by a late start are not made up for. */
    private const val LATE_MS = 250L

    private class Pulse(
        val from: Long,
        val to: Long,
        val force: Double,
        val isEntry: Boolean,
    )

    /**
     * [score] from [elapsed] seconds on: a start that is late never delays what is still to come. A tap just missed is felt
     * at once, and a hum under way goes on from where it should be.
     *
     * [hasAmplitude] false: a motor that is only on or off, whose force is the share of each step it is on.
     */
    fun of(
        score: StoneBirthFeel,
        elapsed: Double,
        hasAmplitude: Boolean,
    ): CeremonyWaveform {
        fun ms(at: Double) = ((at - elapsed) * 1000).roundToLong()
        val taps =
            score.taps
                .filter { !it.isGrain && ms(it.at) >= -LATE_MS }
                .groupBy { maxOf(ms(it.at), 0L) }
                .map { (from, together) ->
                    val tap = together.maxBy { it.force }
                    Pulse(
                        from,
                        from + (DULL_MS - (DULL_MS - DRY_MS) * tap.edge).roundToLong(),
                        tap.force * if (tap.isEntry) ENTRY else 1.0,
                        tap.isEntry,
                    )
                }.sortedBy { it.from }
        val ends = maxOf(taps.maxOfOrNull { it.to } ?: 0L, score.hums.maxOfOrNull { ms(it.at + it.lasts) } ?: 0L)
        val steps = Steps()
        var at = 0L
        var next = 0
        while (at < ends) {
            val tap = taps.getOrNull(next)
            if (tap != null && at >= tap.from) {
                next++
                // The next tap may come before this one has ended.
                val until = minOf(tap.to, taps.getOrNull(next)?.from ?: Long.MAX_VALUE)
                if (until <= at) continue
                steps.add(until - at, tap.force)
                val quiet = minOf(until + SILENCE_MS, taps.getOrNull(next)?.from ?: Long.MAX_VALUE, maxOf(ends, until))
                if (quiet > until) steps.add(quiet - until, 0.0)
                at = quiet
                continue
            }
            val lift = tap?.takeIf { it.isEntry }?.let { it.from - LIFT_MS } ?: Long.MAX_VALUE
            val until = minOf(at + STEP_MS, if (at < lift) lift else Long.MAX_VALUE, tap?.from ?: Long.MAX_VALUE, ends)
            val middle = elapsed + (at + until) / 2000.0
            val force =
                score.hums.maxOfOrNull {
                    when {
                        !it.isTool -> it.forceAt(middle)
                        at >= lift -> 0.0
                        else -> it.forceAt(middle) * toolAt(middle)
                    }
                } ?: 0.0
            if (hasAmplitude) {
                steps.add(until - at, force)
            } else {
                val on = ((until - at) * force).roundToLong()
                steps.add(on, if (on > 0) 1.0 else 0.0)
                steps.add(until - at - on, 0.0)
            }
            at = until
        }
        return steps.waveform(hasAmplitude)
    }

    /** The share of the score's force the tool has at [seconds]. Squared: most grains are small, a few catch. */
    private fun toolAt(seconds: Double): Double = TOOL + GRAIN * hash(floor(seconds * 1000 / GRAIN_MS)).pow(2)

    /** Steps of one amplitude are one. */
    private class Steps {
        private val timings = mutableListOf<Long>()
        private val amplitudes = mutableListOf<Int>()

        fun add(
            lasts: Long,
            force: Double,
        ) {
            if (lasts <= 0) return
            val amplitude = (force * 255).roundToInt().coerceIn(0, 255)
            if (amplitudes.lastOrNull() == amplitude) {
                timings[timings.lastIndex] += lasts
            } else {
                timings += lasts
                amplitudes += amplitude
            }
        }

        fun waveform(hasAmplitude: Boolean): CeremonyWaveform {
            // Nothing is left to feel after the last step that is on.
            val last = amplitudes.indexOfLast { it > 0 }
            val kept = amplitudes.take(last + 1).map { if (hasAmplitude || it == 0) it else 255 }
            return CeremonyWaveform(timings.take(last + 1), kept)
        }
    }
}
