package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import app.pbbls.android.core.ui.render.stone.Frames
import app.pbbls.android.core.ui.render.stone.StoneMotion
import kotlin.math.abs

/** One wave of the ripple: its scale, in stones, and its strength. */
data class CeremonyWave(
    val scale: Float,
    val alpha: Float,
)

/** Every animated value of the stone reveal ceremony at one instant (#1692), sampled by [act1] and [act2]. */
data class StoneCeremonyFrame(
    // The stone, while it is the hero or in flight.
    val stoneOpacity: Float = 0f,
    val stoneScale: Float = 1f,
    /** How far above the surface the stone is held, 0 to 1. */
    val lift: Float = 0f,
    /** Seconds into the birth, 0 until the contact. Null when there is none, and through Act 2. */
    val birth: Double? = null,
    val waves: List<CeremonyWave> = emptyList(),
    /** How far the glint's band has crossed; null when it does not. */
    val sweep: Float? = null,
    val sparkScale: Float = 0f,
    val sparkRotation: Float = 0f,
    val sparkAlpha: Float = 0f,
    /** The flight, eased: 0 at the centre, 1 at the day. */
    val flight: Float = 0f,
    /** The week's own stone, once landed. */
    val cellStoneOpacity: Float = 0f,
    val nameOpacity: Float = 0f,
    /** The karma line, or the calm sentence. */
    val karmaOpacity: Float = 0f,
    /** 1 puts the words under the hero, 0 at their rest. */
    val textDrop: Float = 1f,
    val buttonOpacity: Float = 0f,
    /**
     * The quiet link under Continue: in at the pause, then out as the link above Continue comes in, so the two always
     * add up to 1 through Act 2.
     */
    val supportUnderContinue: Float = 0f,
    /** Record another, and the quiet link above Continue. */
    val actionsOpacity: Float = 0f,
    val dayOpacity: List<Float> = List(DAYS) { 0f },
    /** The header, then the rows. */
    val rowOpacity: List<Float> = List(ROWS) { 0f },
    /** How far under its place each still is, in dp. */
    val rowRise: List<Float> = List(ROWS) { 0f },
) {
    companion object {
        const val DAYS = 7
        const val ROWS = 4
    }
}

private const val ROW_RISE = 6f

private val Fall = CubicBezierEasing(0.5f, 0f, 0.9f, 0.6f)
private val Out = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)

/**
 * Act 1 at [time] seconds from the first frame, held on the pause from there on. `heroReach[k]` is how far hero wave `k`
 * travels, in stone widths.
 */
fun StoneCeremonyTimeline.act1(
    time: Double,
    heroReach: List<Float>,
): StoneCeremonyFrame {
    val t = time.coerceIn(0.0, pause)
    val button = Out.at(share(t, continueIn, continueFade))
    val support = if (quiet) button else 0f
    if (mode != StoneCeremonyMode.FULL) {
        // No words at the pause: they arrive with Act 2.
        return StoneCeremonyFrame(
            stoneOpacity = Out.at(share(t, 0.0, contact)),
            buttonOpacity = button,
            supportUnderContinue = support,
        )
    }
    val fall = Fall.at(share(t, 0.0, contact))
    return StoneCeremonyFrame(
        stoneOpacity = share(t, 0.0, 0.6 * contact),
        stoneScale = (1.12f - 0.12f * fall) * dip(contact, dipDepth.toFloat(), t),
        lift = 1 - fall,
        birth = birth?.let { (t - contact).coerceIn(0.0, it) },
        waves =
            List(heroWaveCount) { k ->
                val run = CeremonyElement(contact + 0.08 + 0.11 * k, (0.70 + 0.07 * k) * tempo, StoneMotion.Wave.EASING)
                val reach = heroReach.getOrNull(k) ?: heroReach.lastOrNull() ?: 2f
                val scale =
                    listOf(
                        0f to StoneMotion.Wave.WAVE_START_SCALE,
                        StoneMotion.Wave.WAVE_RISE_AT to StoneMotion.Wave.WAVE_RISE_SCALE,
                        1f to reach,
                    )
                wave(run, t, scale)
            },
        nameOpacity = Out.at(share(t, nameIn, 0.3 * tempo)),
        karmaOpacity = Out.at(share(t, karmaIn, 0.3 * tempo)),
        buttonOpacity = button,
        supportUnderContinue = support,
    )
}

/** Act 2 at [time] seconds from Continue. The clock stops at `still`, where this equals [settledFrame]. */
fun StoneCeremonyTimeline.act2(
    time: Double,
    markedDay: Int,
): StoneCeremonyFrame {
    val u = maxOf(time, 0.0)
    if (mode != StoneCeremonyMode.FULL) {
        val a = Out.at(share(u, 0.0, flight))
        return StoneCeremonyFrame(
            stoneOpacity = 1 - a,
            cellStoneOpacity = a,
            nameOpacity = a,
            karmaOpacity = a,
            textDrop = 0f,
            buttonOpacity = 1f,
            supportUnderContinue = if (quiet) 1 - a else 0f,
            actionsOpacity = a,
            dayOpacity = List(StoneCeremonyFrame.DAYS) { a },
            rowOpacity = List(StoneCeremonyFrame.ROWS) { a },
        )
    }
    val bump = share(u, 0.0, 0.14) * (1 - share(u, landing - 0.1, 0.1))
    val spark = landingSpark?.progress(u) ?: 0f
    // The flying stone owns the landing press until it is still, then the day's stone takes over.
    val handedOver = u >= still
    val rows = List(StoneCeremonyFrame.ROWS) { Out.at(share(u, rowIn(it), 0.3 * tempo)) }
    val actions = Out.at(share(u, actionsIn, 0.3 * tempo))
    return StoneCeremonyFrame(
        stoneOpacity = if (handedOver) 0f else 1f,
        stoneScale = (1 + 0.04f * bump) * dip(landing, 0.94f, u),
        lift = 0.7f * bump,
        waves = List(landingWaveCount) { wave(landingWave(it), u, StoneMotion.Wave.scaleFrames(size, it)) },
        sweep = landingSweep?.takeIf { it.isRunning(u) }?.progress(u),
        sparkScale = StoneMotion.piecewise(spark, StoneMotion.Spark.SCALE_FRAMES),
        sparkRotation = StoneMotion.piecewise(spark, StoneMotion.Spark.ROTATION_FRAMES),
        sparkAlpha = StoneMotion.piecewise(spark, StoneMotion.Spark.ALPHA_FRAMES),
        flight = Out.at(share(u, 0.0, flight)),
        cellStoneOpacity = if (handedOver) 1f else 0f,
        nameOpacity = 1f,
        karmaOpacity = 1f,
        textDrop = 1 - Out.at(share(u, 0.0, 1.2 * flight)),
        buttonOpacity = 1f,
        supportUnderContinue = if (quiet) 1 - actions else 0f,
        actionsOpacity = actions,
        dayOpacity =
            List(StoneCeremonyFrame.DAYS) { day ->
                when {
                    day != markedDay -> Out.at(share(u, dayIn(abs(day - markedDay)), 0.3 * tempo))
                    u >= landing -> 1f
                    else -> 0f
                }
            },
        rowOpacity = rows,
        rowRise = rows.map { ROW_RISE * (1 - it) },
    )
}

/** Act 2 once everything has come to rest. */
fun StoneCeremonyTimeline.settledFrame(markedDay: Int): StoneCeremonyFrame = act2(still, markedDay)

/**
 * How far [x] is through `start ..< start + duration`, 0 to 1. A hair under 1 counts as 1, so that a sum like 0.43 + 0.3
 * lands on its end.
 */
private fun share(
    x: Double,
    start: Double,
    duration: Double,
): Float {
    val p = (x - start) / duration
    return if (p >= 1 - 1e-9) 1f else p.coerceAtLeast(0.0).toFloat()
}

/** Exactly 0 and 1 at the ends. */
private fun Easing.at(share: Float): Float =
    when {
        share <= 0f -> 0f
        share >= 1f -> 1f
        else -> transform(share)
    }

/** The stone gives under a touch at [start], down to [depth], and springs back. */
private fun dip(
    start: Double,
    depth: Float,
    at: Double,
): Float {
    val run = CeremonyElement(start, StoneMotion.Dip.DURATION / 1000.0, StoneMotion.Dip.EASING)
    val frames =
        listOf(
            0f to 1f,
            StoneMotion.Dip.DIP_AT to depth,
            StoneMotion.Dip.OVERSHOOT_AT to StoneMotion.Dip.OVERSHOOT_SCALE,
            1f to 1f,
        )
    return StoneMotion.piecewise(run.progress(at), frames)
}

private fun wave(
    run: CeremonyElement,
    at: Double,
    scale: Frames,
): CeremonyWave {
    val p = run.progress(at)
    return CeremonyWave(StoneMotion.piecewise(p, scale), StoneMotion.piecewise(p, StoneMotion.Wave.ALPHA_FRAMES))
}
