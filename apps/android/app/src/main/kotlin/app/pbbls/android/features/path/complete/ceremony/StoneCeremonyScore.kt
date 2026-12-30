package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.StoneBirthFeel.Hum
import app.pbbls.android.core.common.stones.StoneBirthFeel.Tap
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup

/**
 * What each act of the stone ceremony makes the hand feel (#1692), iOS's `StoneCeremonyScore`. What is seen is felt,
 * whatever the moment: a hard one weighs as much as a good one. The birth's own part comes from the package.
 */
object StoneCeremonyScore {
    val SILENCE = StoneBirthFeel(taps = emptyList(), hums = emptyList())

    /** An image of the birth is asked for, drawn, then shown: about two frames. */
    const val IMAGE_DELAY = 0.03

    /** Act 1, from the first frame: the stone meets the ground with its weight, then its birth. */
    fun act1(
        t: StoneCeremonyTimeline,
        feel: StoneBirthFeel? = null,
    ): StoneBirthFeel {
        if (t.mode != StoneCeremonyMode.FULL) return StoneBirthFeel(listOf(Tap(t.contact, 0.50, 0.40)), emptyList())
        val force = bySize(t.size, 0.80, 0.90, 1.00)
        val edge =
            when (t.polarity) {
                ValencePolarity.LOWLIGHT -> 0.25
                ValencePolarity.NEUTRAL -> 0.45
                ValencePolarity.HIGHLIGHT -> 0.80
            }
        val landing = listOf(Tap(t.contact, force, edge), Tap(t.contact + 0.070, force * 0.45, edge - 0.10))
        val weight = Hum(t.contact, lasts = 0.16, force = listOf(force * 0.8, force * 0.3, 0.0), edge = 0.10)
        val begins = t.contact + IMAGE_DELAY
        val born = feel?.takeIf { t.birth != null } ?: SILENCE
        return StoneBirthFeel(
            taps = landing + born.taps.map { it.copy(at = begins + it.at) },
            hums = listOf(weight) + born.hums.map { it.copy(at = begins + it.at) },
        )
    }

    /** Act 2, from Continue: the tap on the button, and the stone landing on its day. */
    fun act2(t: StoneCeremonyTimeline): StoneBirthFeel {
        val press = Tap(0.0, 0.45, 0.45)
        val landing = Tap(t.landing, bySize(t.size, 0.70, 0.80, 0.90), 0.50).takeIf { t.mode == StoneCeremonyMode.FULL }
        return StoneBirthFeel(listOfNotNull(press, landing), emptyList())
    }

    /** The stone is finished at once: one blow for all the tool had left to do. */
    fun skip(): StoneBirthFeel = StoneBirthFeel(listOf(Tap(0.0, 0.80, 0.45)), emptyList())

    private fun bySize(
        size: ValenceSizeGroup,
        small: Double,
        medium: Double,
        large: Double,
    ): Double =
        when (size) {
            ValenceSizeGroup.SMALL -> small
            ValenceSizeGroup.MEDIUM -> medium
            ValenceSizeGroup.LARGE -> large
        }
}
