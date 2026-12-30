package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.hash

/** One of the phone's ready-made blows, [at] seconds from the birth's first image. */
data class CeremonyTick(
    val at: Double,
    val kind: Kind,
    val force: Double,
) {
    /** From the lightest: one grain of something that lasts, a small blow, a full one. */
    enum class Kind { GRAIN, SMALL, FULL }
}

/**
 * A score as a train of the phone's smallest blows (#1692), chosen by hand on a Pixel 8: end to end, each of another force,
 * they feel like a tool that rubs stone, where one long vibration feels like a call. A real blow takes the place of the
 * grains it falls on. The score's own grain is left out: the train has one already.
 */
object StoneCeremonyTicks {
    /** The tool runs under the score's force, never evenly: a share of it, from the first to the sum of both. */
    private const val TOOL = 0.35
    private const val GRAIN = 0.5

    /** The blow that enters a stroke belongs to the stroke. */
    private const val ENTRY = 0.6

    private const val FULL_FROM = 0.6
    private const val UNFELT = 0.02

    /** Under it, taps lost by a late start are not made up for, in seconds. */
    private const val LATE = 0.25

    /** [score] from [elapsed] seconds on. [lasts]: how long each blow is on this phone, in seconds. */
    fun of(
        score: StoneBirthFeel,
        elapsed: Double,
        lasts: (CeremonyTick.Kind) -> Double,
    ): List<CeremonyTick> {
        val grain = lasts(CeremonyTick.Kind.GRAIN)
        val taps = ArrayDeque(score.taps.filter { !it.isGrain && it.at >= elapsed - LATE })
        val ends = maxOf(score.taps.maxOfOrNull { it.at } ?: 0.0, score.hums.maxOfOrNull { it.at + it.lasts } ?: 0.0)
        val ticks = mutableListOf<CeremonyTick>()
        var at = maxOf(elapsed, 0.0)
        while (at <= ends || taps.isNotEmpty()) {
            val tap = taps.firstOrNull()
            if (tap != null && tap.at <= at + grain) {
                taps.removeFirst()
                val kind = if (tap.force >= FULL_FROM) CeremonyTick.Kind.FULL else CeremonyTick.Kind.SMALL
                val from = maxOf(at, tap.at)
                ticks += CeremonyTick(from, kind, tap.force * if (tap.isEntry) ENTRY else 1.0)
                at = from + lasts(kind)
                continue
            }
            val force =
                score.hums.maxOfOrNull { it.forceAt(at) * if (it.isTool) TOOL + GRAIN * hash(ticks.size.toDouble()) else 1.0 } ?: 0.0
            if (force > UNFELT) ticks += CeremonyTick(at, CeremonyTick.Kind.GRAIN, force)
            at += grain
        }
        return ticks
    }
}
