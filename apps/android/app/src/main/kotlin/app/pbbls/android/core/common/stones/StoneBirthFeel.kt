package app.pbbls.android.core.common.stones

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor

/*
 * What the hand feels of a birth. A port of `packages/stones/src/reveal-feel.ts`: what is seen is felt, when it is seen
 * and as matter would do it, for every moment, the hard ones too. The stone's own events are read from
 * `assets/stones/births.json`, which the package writes. Change a number there, never here.
 */

/** In seconds from the birth's first image. */
data class StoneBirthFeel(
    /** In order, never two so close that they blur. */
    val taps: List<Tap>,
    val hums: List<Hum>,
) {
    /** One blow: its force, and its edge from dull to dry, 0 to 1. */
    data class Tap(
        val at: Double,
        val force: Double,
        val edge: Double,
        /** The stone's grain under the running tool: it belongs to the line, and is no event of its own. */
        val isGrain: Boolean = false,
        /** The tool as it enters a stroke. */
        val isEntry: Boolean = false,
    )

    /** Something that lasts; its forces are sampled evenly, from its first instant to its last. */
    data class Hum(
        val at: Double,
        val lasts: Double,
        val force: List<Double>,
        val edge: Double,
        /** The tool that runs in the stone. */
        val isTool: Boolean = false,
    ) {
        /** Its force [seconds] from the birth's first image, 0 outside of it. */
        fun forceAt(seconds: Double): Double =
            if (seconds < at || seconds > at + lasts || force.size < 2) 0.0 else along(force, (seconds - at) / lasts)
    }

    val isEmpty: Boolean get() = taps.isEmpty() && hums.isEmpty()
}

/** One event of the stone, where the film shows it: progresses of the film. */
@Serializable
internal sealed interface Felt {
    @Serializable
    @SerialName("tap")
    data class Blow(
        val at: Double,
        val force: Double,
        val edge: Double,
        /** On a large stone only. */
        val large: Boolean = false,
    ) : Felt

    /** Many small blows, from a force to another. */
    @Serializable
    @SerialName("crackle")
    data class Crackle(
        val from: Double,
        val to: Double,
        val count: Int,
        val force: List<Double>,
        val edge: Double,
    ) : Felt

    @Serializable
    @SerialName("hum")
    data class Lasting(
        val from: Double,
        val to: Double,
        val force: List<Double>,
        val edge: Double,
    ) : Felt

    /** The breath that clears the dust: it follows the cloud. */
    @Serializable
    @SerialName("breath")
    data class Breath(
        val from: Double,
        val to: Double,
    ) : Felt
}

/** Two blows closer than this are one to the hand. */
internal const val FEEL_FLOOR = 0.03

/** The breath is air, not weight: high and light. */
internal const val BREATH_FORCE = 0.35
internal const val BREATH_EDGE = 0.9

/** Seconds between two samples of a hum. */
private const val STEP = 0.04

private fun mix(
    a: Double,
    b: Double,
    share: Double,
) = a + (b - a) * share

private fun samples(
    lasts: Double,
    at: (Double) -> Double,
): List<Double> {
    val count = maxOf(2, ceil(lasts / STEP).toInt() + 1)
    return List(count) { at(it.toDouble() / (count - 1)).coerceIn(0.0, 1.0) }
}

/** Between the values of a list, spread evenly from 0 to 1. */
private fun along(
    values: List<Double>,
    share: Double,
): Double {
    val at = share * (values.size - 1)
    val i = minOf(values.size - 2, floor(at).toInt())
    return mix(values[i], values[i + 1], at - i)
}

/** 1 for a mark so short that it is a single blow, an eye or a dot; 0 for a line. */
private fun dryness(lasts: Double) = 1 - smoothstep(0.12, 0.28, lasts)

/** The tool in the stone: a blow as it enters, a grain that bites while it runs, and the last one when the sign is whole. */
private fun toolOf(clock: StoneBirthClock): StoneBirthFeel {
    val strokes = clock.strokes
    if (strokes.isEmpty()) return StoneBirthFeel(emptyList(), emptyList())
    val taps = mutableListOf<StoneBirthFeel.Tap>()
    strokes.forEachIndexed { i, (at, lasts) ->
        val dry = dryness(lasts)
        taps += StoneBirthFeel.Tap(at, mix(0.75, 1.0, dry), mix(0.6, 1.0, dry), isEntry = true)
        // The edge of the tool skips on the grain of the stone, never quite evenly.
        var bite = 0
        var t = at + 0.075
        while (t < at + lasts - 0.04) {
            taps += StoneBirthFeel.Tap(t, 0.35 + 0.25 * hash(i * 17.0 + bite++), 0.75, isGrain = true)
            t += 0.06 + 0.03 * hash(i * 31.0 + bite)
        }
    }
    taps += StoneBirthFeel.Tap(clock.closes, 0.95, 0.45)
    val cut = clock.closes - clock.begins
    var current = 0
    val grain =
        samples(cut) { share ->
            val seconds = clock.begins + share * cut
            while (current < strokes.size - 1 && strokes[current + 1].at <= seconds) current++
            // Under a short mark the grain steps back, so that its blow is heard alone.
            (0.45 + 0.3 * along(clock.pressure, share)) * mix(1.0, 0.3, dryness(strokes[current].lasts)) * mix(0.85, 1.0, share)
        }
    return StoneBirthFeel(taps, listOf(StoneBirthFeel.Hum(clock.begins, cut, grain, edge = 0.45, isTool = true)))
}

/** How much of the breath's cloud is over the stone, as the shaders draw it. */
private fun cloudAt(share: Double): Double {
    val at = mix(-1.7, 1.9, share * share * (3 - 2 * share))
    return smoothstep(-0.95, -0.1, at) * (1 - smoothstep(0.85, 1.75, at))
}

/** Two blows closer than the floor are one: the stronger. */
private fun apart(taps: List<StoneBirthFeel.Tap>): List<StoneBirthFeel.Tap> {
    val kept = mutableListOf<StoneBirthFeel.Tap>()
    for (next in taps.sortedBy { it.at }) {
        val last = kept.lastOrNull()
        when {
            last == null || next.at - last.at >= FEEL_FLOOR -> kept += next
            next.force > last.force -> kept[kept.lastIndex] = next.copy(at = last.at)
        }
    }
    return kept
}

/** The whole score of a birth of [size]. */
internal fun feelOf(
    row: BirthRow,
    clock: StoneBirthClock,
    size: StoneIntensity,
): StoneBirthFeel {
    val at = whenAt(row.course, clock)
    val tool = toolOf(clock)
    val taps = tool.taps.toMutableList()
    val hums = tool.hums.toMutableList()

    fun hum(
        from: Double,
        to: Double,
        edge: Double,
        force: (Double) -> Double,
    ) {
        val begins = at(from)
        val lasts = at(to) - begins
        hums += StoneBirthFeel.Hum(begins, lasts, samples(lasts, force), edge)
    }
    // Dust, chips and embers come from the cut: no sign, none of them.
    val until = if (clock.strokes.isEmpty()) row.course.cut.first() else Double.POSITIVE_INFINITY
    for (felt in row.felt) {
        when (felt) {
            is Felt.Blow ->
                if (felt.at < until && (!felt.large || size == StoneIntensity.LARGE)) {
                    taps += StoneBirthFeel.Tap(at(felt.at), felt.force, felt.edge)
                }

            is Felt.Crackle ->
                if (felt.from < until) {
                    val (first, last) = felt.force
                    repeat(felt.count) { i ->
                        val share = (i + 0.7 * hash(i * 7.0 + felt.count)) / felt.count
                        taps += StoneBirthFeel.Tap(at(mix(felt.from, felt.to, share)), mix(first, last, share), felt.edge)
                    }
                }

            is Felt.Lasting -> if (felt.from < until) hum(felt.from, felt.to, felt.edge) { along(felt.force, it) }

            is Felt.Breath -> if (felt.from < until) hum(felt.from, felt.to, BREATH_EDGE) { BREATH_FORCE * cloudAt(it) }
        }
    }
    return StoneBirthFeel(apart(taps), hums)
}
