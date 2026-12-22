package app.pbbls.android.features.path.objects.forms

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** How many equal steps lie between an object's text floor and its size. */
private const val STEPS = 16

/**
 * An object's text that gives way to its width the way SwiftUI's `minimumScaleFactor` does: it keeps its full [size] when
 * it fits, and otherwise shrinks, never under [minScale] of [size] (then it truncates).
 *
 * `TextAutoSize.StepBased(min, max)` only tries `min + k * step`, so with a step that does not divide `max - min` it
 * stops below `max` even with room to spare (98 % of the size, seen on the telegram's header). Here the step divides
 * the span into [steps] equal parts, so the grid lands on [size], and `max` is half a step past it so that float error
 * in the last candidate (`min + steps * step`, a hair under or over [size]) does not drop it: the largest size drawn is
 * [size] to within a millionth, never visibly more.
 */
fun objectAutoSize(
    size: TextUnit,
    minScale: Float,
    steps: Int = STEPS,
): TextAutoSize {
    val grid = AutoSizeGrid.of(size.value, minScale, steps)
    return TextAutoSize.StepBased(minFontSize = grid.min.sp, maxFontSize = grid.max.sp, stepSize = grid.step.sp)
}

/** The sizes [objectAutoSize] offers, in sp: `min + k * step` up to [max]. */
internal class AutoSizeGrid(
    val min: Float,
    val max: Float,
    val step: Float,
) {
    companion object {
        fun of(
            size: Float,
            minScale: Float,
            steps: Int,
        ): AutoSizeGrid {
            val min = size * minScale
            val step = (size - min) / steps
            return AutoSizeGrid(min, size + step / 2f, step)
        }
    }
}
