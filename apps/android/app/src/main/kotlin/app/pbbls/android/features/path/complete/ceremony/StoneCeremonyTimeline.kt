package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.animation.core.Easing
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.StoneMotion

/** How much of the ceremony runs. Battery saver wins over reduced motion. */
enum class StoneCeremonyMode {
    FULL,
    REDUCED_MOTION,
    LOW_POWER,
    ;

    companion object {
        fun resolve(
            reduceMotion: Boolean,
            lowPower: Boolean,
        ): StoneCeremonyMode =
            when {
                lowPower -> LOW_POWER
                reduceMotion -> REDUCED_MOTION
                else -> FULL
            }
    }
}

/** One thing that moves: when it starts, how long it lasts, in seconds, and its easing. */
internal class CeremonyElement(
    val delay: Double,
    val duration: Double,
    private val easing: Easing,
) {
    val end: Double get() = delay + duration

    fun isRunning(at: Double): Boolean = at > delay && at < end

    /** Its eased progress: exactly 0 before it starts and 1 from its end. */
    fun progress(at: Double): Float =
        when {
            at <= delay -> 0f
            at >= end -> 1f
            else -> easing.transform(((at - delay) / duration).toFloat())
        }
}

/**
 * The stone reveal ceremony's beats (#1692), in seconds: iOS's `StoneCeremonyTimeline`, number for number. Act 1 runs from
 * the first frame; Act 2 from Continue. A [quiet] valence (high distress) runs every beat 1.25 times slower, with fewer
 * waves and no spark; its birth keeps its own pace. Pure arithmetic, so the choreography is tested without a screen.
 *
 * [birth] is how long the stone takes to be born, from the contact on; null when it is set down finished.
 */
@ConsistentCopyVisibility
data class StoneCeremonyTimeline private constructor(
    val size: ValenceSizeGroup,
    val polarity: ValencePolarity,
    val quiet: Boolean,
    val mode: StoneCeremonyMode,
    val birth: Double?,
) {
    /** The same ceremony, with the finished stone. */
    val withoutBirth: StoneCeremonyTimeline get() = copy(birth = null)

    private val isFull get() = mode == StoneCeremonyMode.FULL

    val tempo: Double get() = if (quiet) 1.25 else 1.0

    // Act 1

    /** The full contact, or the end of the fade in the other modes. */
    val contact: Double
        get() =
            tempo *
                when (mode) {
                    StoneCeremonyMode.FULL ->
                        when (polarity) {
                            ValencePolarity.LOWLIGHT -> 0.42
                            ValencePolarity.NEUTRAL -> 0.32
                            ValencePolarity.HIGHLIGHT -> 0.28
                        }
                    StoneCeremonyMode.REDUCED_MOTION -> 0.25
                    StoneCeremonyMode.LOW_POWER -> 0.20
                }

    /** The beat the words come after: the end of the birth, or a breath once the stone is down. */
    val rested: Double get() = if (isFull) contact + (birth ?: (tempo * 0.52)) else contact
    val nameIn: Double get() = if (isFull) rested + tempo * 0.10 else rested
    val karmaIn: Double get() = if (isFull) rested + tempo * 0.19 else rested

    val continueIn: Double
        get() =
            when (mode) {
                StoneCeremonyMode.FULL -> rested + tempo * 0.26
                StoneCeremonyMode.REDUCED_MOTION -> tempo * 0.40
                StoneCeremonyMode.LOW_POWER -> tempo * 0.20
            }

    val continueFade: Double get() = tempo * (if (mode == StoneCeremonyMode.LOW_POWER) 0.20 else 0.30)

    /** Where Act 1 rests. */
    val pause: Double
        get() =
            when (mode) {
                StoneCeremonyMode.FULL -> rested + tempo * 0.56
                StoneCeremonyMode.REDUCED_MOTION -> tempo * 0.70
                StoneCeremonyMode.LOW_POWER -> tempo * 0.40
            }

    // Act 2

    val flight: Double
        get() =
            when (mode) {
                StoneCeremonyMode.FULL -> tempo * 0.38
                StoneCeremonyMode.REDUCED_MOTION -> tempo * 0.25
                StoneCeremonyMode.LOW_POWER -> tempo * 0.20
            }

    /** The stone lands the instant its flight ends. */
    val landing: Double get() = flight

    /** [offset] is the distance from the marked day, at least 1. */
    fun dayIn(offset: Int): Double = if (isFull) landing + tempo * (0.05 + 0.06 * (offset - 1)) else 0.0

    /** Index 0 is the "Make it richer" header. */
    fun rowIn(index: Int): Double = if (isFull) landing + tempo * (0.20 + 0.06 * index) else 0.0

    val actionsIn: Double get() = if (isFull) landing + tempo * 0.48 else 0.0

    /** The layout and the actions are in: richer input is accepted from here. */
    val settled: Double get() = if (isFull) actionsIn + tempo * 0.30 else flight

    /** When the last landing wave, sweep or spark has ended, so that the clock can stop on a still frame. */
    val still: Double
        get() {
            if (!isFull) return flight
            val waves = List(landingWaveCount) { landingWave(it).end }
            return (waves + listOfNotNull(settled, landingSweep?.end, landingSpark?.end)).max()
        }

    // The landing press, in seconds from Continue

    /** Landing wave [k]: the press's wave at twice its speed, from the landing. */
    internal fun landingWave(k: Int): CeremonyElement =
        CeremonyElement(
            delay = landing + StoneMotion.Wave.delay(k) / MS * 0.5,
            duration = StoneMotion.Wave.duration(k) / MS * 0.5,
            easing = StoneMotion.Wave.EASING,
        )

    internal val landingSweep: CeremonyElement?
        get() =
            CeremonyElement(landing + StoneMotion.Sweep.DELAY / MS, StoneMotion.Sweep.DURATION / MS, StoneMotion.Sweep.EASING)
                .takeIf { isFull && !quiet }

    /** The gem's spark, which a quiet stone does not get. */
    internal val landingSpark: CeremonyElement?
        get() =
            CeremonyElement(landing + StoneMotion.Spark.DELAY / MS, StoneMotion.Spark.DURATION / MS, StoneMotion.Spark.EASING)
                .takeIf { isFull && !quiet && polarity == ValencePolarity.HIGHLIGHT }

    // Tables

    val heroWaveCount: Int
        get() =
            when {
                !isFull -> 0
                quiet -> 1
                else -> 2
            }
    val landingWaveCount: Int get() = if (isFull && !quiet) 2 else 0

    /** How far the stone dips under the touch, halved toward 1 when quiet. */
    val dipDepth: Double
        get() {
            val bySize =
                when (size) {
                    ValenceSizeGroup.SMALL -> 0.95
                    ValenceSizeGroup.MEDIUM -> 0.94
                    ValenceSizeGroup.LARGE -> 0.92
                }
            val depth = bySize - if (polarity == ValencePolarity.LOWLIGHT) 0.01 else 0.0
            return if (quiet) 1 - (1 - depth) / 2 else depth
        }

    companion object {
        private const val MS = 1000.0

        /** The calm modes play no birth. */
        fun of(
            size: ValenceSizeGroup,
            polarity: ValencePolarity,
            quiet: Boolean,
            mode: StoneCeremonyMode,
            birth: Double? = null,
        ) = StoneCeremonyTimeline(size, polarity, quiet, mode, birth.takeIf { mode == StoneCeremonyMode.FULL })

        fun of(
            valence: Valence,
            mode: StoneCeremonyMode,
            birth: Double? = null,
        ) = of(valence.sizeGroup, valence.polarity, valence.quietSuccess, mode, birth)
    }
}
