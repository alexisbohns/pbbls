package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import app.pbbls.android.core.designsystem.Spacing
import kotlin.math.roundToInt

/**
 * The success step's column (#1692), iOS's `StoneCeremonyColumn`: [stone], [text], [week] and [rows] one under the other at
 * their rest, centred. At the pause [text] is dropped under the hero by [textDrop], and [centre], the hero's place, which
 * takes no room, sits where `StoneCeremonyLayout.pauseCentreY` says. A tall [text] so raises the hero instead of running
 * under Continue.
 *
 * [regionHeight] is the height the page shows in, and [regionTop] how far below its top the column starts. The page does
 * not scroll during the ceremony, so the two stay aligned. [textDrop] is read when things are placed, never in composition.
 */
@Composable
internal fun StoneCeremonyColumn(
    regionHeight: Dp,
    regionTop: Dp,
    hero: DpSize,
    textDrop: () -> Float,
    modifier: Modifier = Modifier,
    /** The landed stone, when there is no week to land in. */
    stone: @Composable () -> Unit,
    text: @Composable () -> Unit,
    week: @Composable () -> Unit,
    rows: @Composable () -> Unit,
    centre: @Composable () -> Unit,
) {
    Layout(contents = listOf(stone, text, week, rows, centre), modifier = modifier) { slots, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val gaps = listOf(0, Spacing.sm.roundToPx(), Spacing.sm.roundToPx(), Spacing.xl.roundToPx())
        val stacked = slots.take(gaps.size).map { slot -> slot.map { it.measure(loose) } }
        val held = slots.last().map { it.measure(loose) }
        val tops = mutableListOf<Int>()
        var bottom = 0
        stacked.forEachIndexed { i, slot ->
            if (slot.isNotEmpty() && bottom > 0) bottom += gaps[i]
            tops += bottom
            bottom += slot.maxOfOrNull { it.height } ?: 0
        }
        val textHeight = stacked[TEXT].maxOfOrNull { it.height } ?: 0
        val gap = StoneCeremonyLayout.NameGap.toPx()
        val heroHeight = hero.height.toPx()
        val centreY =
            StoneCeremonyLayout.pauseCentreY(regionHeight.toPx(), heroHeight, textHeight.toFloat(), gap) - regionTop.toPx()
        layout(constraints.maxWidth, bottom) {
            stacked.forEachIndexed { i, slot ->
                val drop = if (i == TEXT) textDrop() * (centreY + heroHeight / 2 + gap - tops[i]) else 0f
                slot.forEach { it.place((constraints.maxWidth - it.width) / 2, tops[i] + drop.roundToInt()) }
            }
            held.forEach { it.place((constraints.maxWidth - it.width) / 2, (centreY - it.height / 2f).roundToInt()) }
        }
    }
}

private const val TEXT = 1
