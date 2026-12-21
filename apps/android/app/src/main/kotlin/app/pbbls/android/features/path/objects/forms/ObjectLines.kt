package app.pbbls.android.features.path.objects.forms

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import app.pbbls.android.core.designsystem.objects.ObjectType
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * What a text laid out, handed from its `onTextLayout` (called inside the text's own measure) to [boundedLines] in the same
 * pass. Not state: nothing observes it, nothing recomposes from it.
 */
class ShownLines {
    var result: TextLayoutResult? = null
}

/**
 * A text held to the lines it really shows, whatever script it is in. The object's hand and its caps have no glyphs for
 * Arabic, Hebrew, Thai, Japanese or Burmese: those runs fall to a system face whose line is taller, and a Compose line
 * height does not hold it, so the text's box grows (up to 5.7 units on a tag) and pushes what follows, or out of the
 * object. iOS moves it by a tenth of a unit.
 *
 * The box is cut to [ShownLines.result]'s `lineCount` lines of `ceil(lineHeight * size)` pixels each, `size` being the
 * font size the text was laid out with (autosize included): a Latin text, whose lines are already that tall, is untouched to
 * the pixel. What the taller face added is taken off the top first, so the first baseline stays where the object's own
 * font puts it (`ascent` of its size) and no glyph is cut at the top or runs into the line above; what is left over falls
 * below the last line and is not clipped (the box does not clip), only no longer counted. The first and last baselines are
 * forwarded, so a row can still align on them.
 *
 * [lineHeight] and [ascent] are the object's own font's, as multiples of its size ([ObjectType.HAND_ASCENT] and
 * [ObjectType.CAPS_ASCENT] for the ascents).
 */
fun Modifier.boundedLines(
    shown: ShownLines,
    lineHeight: Float,
    ascent: Float,
): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val laid = shown.result
        val size =
            laid?.let {
                with(it.layoutInput.density) {
                    it.layoutInput.style.fontSize
                        .toPx()
                }
            } ?: 0f
        val bound = if (laid == null) placeable.height else laid.lineCount * ceil(lineHeight * size).toInt()
        val height = minOf(placeable.height, bound)
        val over = placeable.height - height
        val first = placeable[FirstBaseline]
        // The taller face's extra is taken off the top first, so the baseline stays where the object's own font puts it.
        val lift =
            if (over == 0 || first == AlignmentLine.Unspecified) {
                0
            } else {
                (first - (ascent * size).roundToInt()).coerceIn(0, over)
            }
        val baselines = HashMap<AlignmentLine, Int>(2)
        if (first != AlignmentLine.Unspecified) baselines[FirstBaseline] = first - lift
        val last = placeable[LastBaseline]
        if (last != AlignmentLine.Unspecified) baselines[LastBaseline] = last - lift
        layout(placeable.width, height, baselines) { placeable.place(0, -lift) }
    }
