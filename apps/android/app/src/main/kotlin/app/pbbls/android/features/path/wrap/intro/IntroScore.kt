package app.pbbls.android.features.path.wrap.intro

import app.pbbls.android.features.path.wrap.month.cover.CoverSweep

/**
 * The beats of each sequence of a month's intro (#1242; iOS `IntroScore`, value for value). Pure, over
 * what the views already show after their own lookups filtering, so a beat never names a row the page
 * doesn't draw. Every constant lives here; the sections' builders are extensions in the files beside it.
 */
object IntroScore {
    const val NAME_AT = 0.12
    const val YEAR_AT = 0.24

    /** The first stone. */
    const val LANDING_AT = 0.4

    /** From the first stone to one a whole turn after it. */
    const val LANDING_SPAN = 1.4

    /** The sand sets out with the first stone. It comes up slower than a stone does, so that it follows them all. */
    const val SAND_AT = LANDING_AT

    /** The sand's whole turn: the stones' own, then what the last of it takes to come up. */
    val SAND_SPAN: Double get() = CoverSweep.landing(1.0) + CoverSweep.RISE

    /** From the sand's end, which is slow and faint, to the band. */
    const val BAND_AFTER = 0.1

    // The sections (D8, iOS IntroScore+Sections).
    const val LEAD_AT = 0.16
    const val ROWS_AT = 0.32

    /** When the insights head leads tone or hours, the rest comes this much later. */
    const val INSIGHTS_SHIFT = 0.16
    const val PART_GAP = 0.09
    const val RING_SPAN = 0.45
    const val NEXT_ROW = 0.06

    // The gem (D10, iOS IntroScore+Gem).
    const val BLANK_AT = 0.32
    const val COUNT_AT = 0.4
    const val FACET_GAP = 0.045
    const val FAMILY_PAUSE = 0.22
    const val COUNT_AFTER = 0.16

    // Tone and hours (iOS IntroScore+Insights).
    const val SWEEP_AT = 0.32
    const val SWEEP_SPAN = 1.2
    const val DIAL_AT = 0.32
    const val STONES_AT = 0.52
    const val STONES_SPAN = 1.2

    // The signatures (D10, D16, D17, iOS IntroScore+Signatures).
    const val STONE_GAP = 0.05
    const val DAY_GAP = 0.035
    const val PIP_GAP = 0.045
    const val CAIRN_AFTER = 0.08
    const val MARK_GAP = 0.05
    const val NEXT_WEEK = 0.12
    const val STAMP_SPAN = 0.24
    const val NEXT_MILESTONE = 0.14
    const val SWELL_FROM = 0.15f
    const val SWELL_SHARPNESS = 0.3f

    /** When a sequence has landed: its latest beat's end. */
    fun duration(beats: List<IntroBeat>): Double = beats.maxOfOrNull { it.at + it.duration } ?: 0.0

    /**
     * The cover: the month's name; the stones landing round the ring, whatever the order given; the sand coming round
     * after them; then the band, whole. An empty day has no beat: nothing shows on it.
     */
    fun cover(
        stones: List<IntroCoverStone>,
        band: Boolean,
    ): List<IntroBeat> =
        buildList {
            add(IntroBeat(IntroKey.Kicker, 0.0, IntroMotion.RISE))
            add(IntroBeat(IntroKey.MonthName, NAME_AT, IntroMotion.RISE, IntroTick.light))
            add(IntroBeat(IntroKey.Year, YEAR_AT, IntroMotion.RISE))
            add(IntroBeat(IntroKey.Sand, SAND_AT, SAND_SPAN))
            addAll(landing(stones))
            if (band) add(IntroBeat(IntroKey.Band, SAND_AT + SAND_SPAN + BAND_AFTER, IntroMotion.RISE, IntroTick.knot))
        }

    /**
     * The stones in the order they land, each named by its rank as given. Where two land closer than the haptics can
     * tell apart, one tick says both, as firm as the firmer. A stone the phone cannot show yet has its beat, so that
     * it never comes before its turn, and no tick.
     */
    private fun landing(stones: List<IntroCoverStone>): List<IntroBeat> {
        val origin = CoverSweep.origin(stones.map { it.turn })
        val timed =
            stones
                .mapIndexed { rank, stone -> Triple(rank, stone, LANDING_AT + CoverSweep.landing(stone.turn - origin)) }
                .sortedWith(compareBy({ it.third }, { it.first }))
        val beats = mutableListOf<IntroBeat>()
        // The last beat that ticks, and how firm.
        var ticked: Pair<Int, Int>? = null
        for ((rank, stone, at) in timed) {
            var tick: IntroTick? = null
            if (stone.isSeen) {
                val last = ticked
                if (last != null && at - beats[last.first].at < IntroHaptics.FLOOR) {
                    if (stone.intensity > last.second) {
                        beats[last.first] = beats[last.first].copy(tick = IntroTick.seal(stone.intensity))
                        ticked = last.first to stone.intensity
                    }
                } else {
                    tick = IntroTick.seal(stone.intensity)
                    ticked = beats.size to stone.intensity
                }
            }
            beats += IntroBeat(IntroKey.Stone(rank), at, IntroMotion.POP, tick)
        }
        return beats
    }
}

/**
 * A stone as the cover's score needs it: its share of the turn from the foot, its intensity 1…3, and whether the phone
 * can show it.
 */
data class IntroCoverStone(
    val turn: Double,
    val intensity: Int,
    val isSeen: Boolean = true,
)
