package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.designsystem.RevealMotion
import app.pbbls.android.features.path.wrap.intro.IntroScore
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sign

/**
 * The month's stones land one after the other, clockwise as its days lie, and the sand follows them round at their own
 * pace, so that it never overtakes one nor falls behind. It starts by the first stone, which has the eye, and comes up
 * softly out of the paper: no edge of it, where it starts or where it goes, may be seen. Places are shares of a turn
 * from where the sand starts; times are seconds.
 */
object CoverSweep {
    /** How long the sand takes to come up at a place. The stones run on meanwhile, which makes its edge soft. */
    internal const val RISE = 0.35

    /** Where it starts, the sand thins out to nothing over this share, until it has come round to it. */
    private const val TAPER = 0.3

    /** How far before the first stone it starts. */
    private const val BEFORE = 0.05

    /** The days of the longest month, and one: the 31st stops short of the foot. */
    private const val DAYS_ROUND = 32.0

    /** Where the sand starts, in turns from the foot: it can be a little before it. */
    fun origin(turns: List<Double>): Double = (turns.minOrNull() ?: 0.0) - BEFORE

    /**
     * When, in seconds from the first stone, one at [place] lands: at the pace of a whole turn, however late in the
     * month the first was.
     */
    fun landing(place: Double): Double = IntroScore.LANDING_SPAN * RevealMotion.easeInOutInverse(min(place, 1.0) - BEFORE)

    /**
     * Where a stone sits on the turn. In a crowded month a stone of the 1st may be pushed back over the foot, and one of
     * the 31st past it: they still come first and last.
     */
    fun turn(
        day: Int,
        seat: ClothSeat,
    ): Double {
        val middle = ClothSand.MONTH_SIDE / 2
        val angle = (atan2(seat.y - middle, seat.x - middle) - PI / 2) / (2 * PI)
        val own = day / DAYS_ROUND
        val apart = angle - own
        // To the nearest turn, a half away from zero, as iOS rounds.
        val turns = sign(apart) * floor(abs(apart) + 0.5)
        return RevealMotion.clamp(own + apart - turns)
    }

    /** How much of the sand shows at [place], [elapsed] seconds after it set out. */
    fun shown(
        place: Double,
        elapsed: Double,
    ): Double {
        // Where the sand ends is where it started: what comes up there fills the start in.
        val end = risen(1.0, elapsed)
        val shown = minOf(risen(place, elapsed), place / TAPER + end, 1.0)
        // Eased at both ends, or the eye finds the line where a straight slope begins.
        return shown * shown * (3 - 2 * shown)
    }

    private fun risen(
        place: Double,
        elapsed: Double,
    ): Double = RevealMotion.clamp((elapsed - landing(place)) / RISE)
}
