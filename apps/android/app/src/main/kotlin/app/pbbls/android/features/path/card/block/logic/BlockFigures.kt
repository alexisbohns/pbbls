package app.pbbls.android.features.path.card.block.logic

import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup

/**
 * Which figure of a cell gets ink: the chosen one, and only it. The polarity curves stack positive on top, the
 * intensity row reads day, week, month. Mirrors iOS `BlockFigures`.
 */
object BlockFigures {
    val POLARITY_STACK: List<ValencePolarity> =
        listOf(ValencePolarity.HIGHLIGHT, ValencePolarity.NEUTRAL, ValencePolarity.LOWLIGHT)

    val INTENSITY_ROW: List<ValenceSizeGroup> =
        listOf(ValenceSizeGroup.SMALL, ValenceSizeGroup.MEDIUM, ValenceSizeGroup.LARGE)

    /** True when [figure] is the chosen one; nothing inks when nothing is chosen. */
    fun <T> inks(
        figure: T,
        chosen: T?,
    ): Boolean = figure == chosen
}
