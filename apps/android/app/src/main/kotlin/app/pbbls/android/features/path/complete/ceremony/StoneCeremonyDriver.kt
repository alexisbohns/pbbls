package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pbbls.android.core.common.stones.StoneBirthFeel

/** What the ceremony's driver asks of the haptics; the tests stand in a spy. */
interface StoneCeremonyHapticPlaying {
    /** Plays [score] from [begin], the instant the frames count from, in seconds on their clock. It replaces what plays. */
    fun play(
        score: StoneBirthFeel,
        begin: Double,
    )

    fun stop()
}

/**
 * Runs the ceremony's state machine and its haptics together (#1692), as iOS's: the screen hands it the clock and the
 * taps, and it plays each act's score at the instant that act's frames start. A skip is silent, but for that of a birth.
 */
@Stable
class StoneCeremonyDriver(
    ceremony: StoneCeremony,
    /** What is felt of the birth. */
    private val feel: StoneBirthFeel?,
    private val haptics: StoneCeremonyHapticPlaying,
) {
    var ceremony by mutableStateOf(ceremony)
        private set

    /** Set by [close]: a late tap plays nothing. */
    private var isClosed = false

    /** The first frame: Act 1 plays. A ceremony found again at rest plays nothing. */
    fun start() {
        val begin = ceremony.setDownAt
        if (!isClosed && begin != null) haptics.play(StoneCeremonyScore.act1(ceremony.timeline, feel), begin)
    }

    /** The birth stopped short: its haptics with it. */
    fun loseBirth(now: Double) {
        if (isClosed || ceremony.timeline.birth == null) return
        ceremony = ceremony.withBirthLost(now)
        if (ceremony.timeline.birth == null) haptics.stop()
    }

    /** Its owner asks for the finished stone. It appears, and the words come: nothing is left to wait for. */
    fun skipBirth(now: Double) {
        val since = ceremony.setDownAt
        if (isClosed || since == null || ceremony.timeline.birth == null) return
        loseBirth(now)
        if (ceremony.timeline.birth != null) return
        // A stone still falling lands as any other.
        if (now - since < ceremony.timeline.contact) {
            haptics.play(StoneCeremonyScore.act1(ceremony.timeline), since)
        } else {
            haptics.play(StoneCeremonyScore.skip(), now)
        }
    }

    fun tick(now: Double) {
        if (!isClosed) ceremony = ceremony.ticked(now)
    }

    /** A tap that is not Continue skips to the next rest, and silences the act it skips. */
    fun tapOutside(now: Double) {
        if (isClosed) return
        val before = ceremony.phase
        ceremony = ceremony.tappedOutside(now)
        // A tap may change nothing: a birth is not skipped.
        if (ceremony.phase != before) haptics.stop()
    }

    /** Continue ends Act 1's score and starts Act 2's; a tap that only skips is silent. */
    fun tapContinue(now: Double) {
        if (isClosed) return
        val before = ceremony.phase
        ceremony = ceremony.tappedContinue(now)
        if (ceremony.phase == before) return
        haptics.stop()
        if (ceremony.phase is StoneCeremonyPhase.ToItsDay) haptics.play(StoneCeremonyScore.act2(ceremony.timeline), now)
    }

    fun close() {
        isClosed = true
        haptics.stop()
    }
}
