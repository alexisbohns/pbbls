package app.pbbls.android.features.path.complete.ceremony

sealed interface StoneCeremonyPhase {
    /** Act 1 is running, from the first frame. */
    data class SetDown(
        val since: Double,
    ) : StoneCeremonyPhase

    /** Act 1 rests on its last frame and waits for Continue. */
    data object Paused : StoneCeremonyPhase

    /** Act 2 is running, from Continue. */
    data class ToItsDay(
        val since: Double,
    ) : StoneCeremonyPhase

    /** Everything is still. */
    data object Settled : StoneCeremonyPhase
}

/**
 * The stone reveal ceremony's clock and gates (#1692): which phase it is in, what a tap does, and the frame to draw. Never
 * changed in place, and driven by the times it is handed, in seconds on the clock of the screen's frames, so that it is
 * tested without a screen. `heroReach[k]` is how far hero wave `k` travels, in stone widths.
 */
data class StoneCeremony(
    val timeline: StoneCeremonyTimeline,
    val markedDay: Int,
    val heroReach: List<Float>,
    val phase: StoneCeremonyPhase,
) {
    fun frame(now: Double): StoneCeremonyFrame =
        when (phase) {
            is StoneCeremonyPhase.SetDown -> timeline.act1(now - phase.since, heroReach)
            StoneCeremonyPhase.Paused -> timeline.act1(timeline.pause, heroReach)
            is StoneCeremonyPhase.ToItsDay -> timeline.act2(now - phase.since, markedDay)
            StoneCeremonyPhase.Settled -> timeline.settledFrame(markedDay)
        }

    val isRunning: Boolean get() = endsAt != null

    /** The first frame's instant, while Act 1 runs. */
    val setDownAt: Double? get() = (phase as? StoneCeremonyPhase.SetDown)?.since

    /** Richer input is accepted once the layout and the actions are in. */
    fun acceptsRicherInput(now: Double): Boolean =
        when (phase) {
            is StoneCeremonyPhase.SetDown, StoneCeremonyPhase.Paused -> false
            is StoneCeremonyPhase.ToItsDay -> now - phase.since >= timeline.settled
            StoneCeremonyPhase.Settled -> true
        }

    /** When the running phase ends. Null when the ceremony is still. */
    val endsAt: Double?
        get() =
            when (phase) {
                is StoneCeremonyPhase.SetDown -> phase.since + timeline.pause
                is StoneCeremonyPhase.ToItsDay -> phase.since + timeline.still
                StoneCeremonyPhase.Paused, StoneCeremonyPhase.Settled -> null
            }

    /** On to the next rest, once the running phase is over. */
    fun ticked(now: Double): StoneCeremony = if (endsAt?.let { now >= it } == true) rested() else this

    /** The stone is falling or being born: nothing hurries it. */
    private fun isBeingBorn(now: Double): Boolean =
        phase is StoneCeremonyPhase.SetDown && timeline.birth != null && now - phase.since < timeline.rested

    /**
     * The birth cannot go on, or its owner asks for the stone: the finished stone takes its place, and the rest follows
     * from there.
     */
    fun withBirthLost(now: Double): StoneCeremony {
        if (!isBeingBorn(now) || phase !is StoneCeremonyPhase.SetDown) return this
        val finished = timeline.withoutBirth
        val since = if (now - phase.since > finished.rested) now - finished.rested else phase.since
        return copy(timeline = finished, phase = StoneCeremonyPhase.SetDown(since))
    }

    /** A tap anywhere that is not Continue skips to the next rest, but for a birth. */
    fun tappedOutside(now: Double): StoneCeremony = if (isBeingBorn(now)) this else rested()

    /**
     * Starts Act 2. Before the stone has touched down, Continue is not there to be tapped, so it only skips; during a
     * birth it does nothing.
     */
    fun tappedContinue(now: Double): StoneCeremony =
        when {
            isBeingBorn(now) -> this
            phase is StoneCeremonyPhase.Paused -> copy(phase = StoneCeremonyPhase.ToItsDay(now))
            phase is StoneCeremonyPhase.SetDown && now - phase.since >= timeline.contact ->
                copy(phase = StoneCeremonyPhase.ToItsDay(now))
            else -> rested()
        }

    private fun rested(): StoneCeremony =
        when (phase) {
            is StoneCeremonyPhase.SetDown -> copy(phase = StoneCeremonyPhase.Paused)
            is StoneCeremonyPhase.ToItsDay -> copy(phase = StoneCeremonyPhase.Settled)
            StoneCeremonyPhase.Paused, StoneCeremonyPhase.Settled -> this
        }
}
