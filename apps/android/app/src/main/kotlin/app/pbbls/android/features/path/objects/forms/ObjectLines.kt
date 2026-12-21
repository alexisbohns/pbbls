package app.pbbls.android.features.path.objects.forms

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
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
 *
 * A text of one line that sits under an intrinsic size (a row of cells sized by `IntrinsicSize.Min`) passes [oneLineAt],
 * the size it is asked at: the parent's question comes before any layout, so its answer is held to one line of that size.
 */
fun Modifier.boundedLines(
    shown: ShownLines,
    lineHeight: Float,
    ascent: Float,
    oneLineAt: TextUnit = TextUnit.Unspecified,
): Modifier = this then BoundedLinesElement(shown, lineHeight, ascent, oneLineAt)

/**
 * [boundedLines] for a date left on the system monospace's own line (no line height set): each line is
 * [ObjectType.monoLine] tall, [ObjectType.MONO_ASCENT] is where its first baseline lies. The dates follow the phone's
 * locale, and Arabic, Persian, Japanese or Burmese digits fall to a taller face.
 */
fun Modifier.boundedMonoLines(shown: ShownLines): Modifier =
    this then BoundedLinesElement(shown, NATURAL, ObjectType.MONO_ASCENT, TextUnit.Unspecified)

/** A line height of 0 stands for the system mono's own line, which [ObjectType.monoLine] measures. */
private const val NATURAL = 0f

private data class BoundedLinesElement(
    val shown: ShownLines,
    val lineHeight: Float,
    val ascent: Float,
    val oneLineAt: TextUnit,
) : ModifierNodeElement<BoundedLinesNode>() {
    override fun create() = BoundedLinesNode(shown, lineHeight, ascent, oneLineAt)

    override fun update(node: BoundedLinesNode) {
        node.shown = shown
        node.lineHeight = lineHeight
        node.ascent = ascent
        node.oneLineAt = oneLineAt
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "boundedLines"
    }
}

private class BoundedLinesNode(
    var shown: ShownLines,
    var lineHeight: Float,
    var ascent: Float,
    var oneLineAt: TextUnit,
) : Modifier.Node(),
    LayoutModifierNode {
    private fun lineOf(size: Float): Int = if (lineHeight == NATURAL) ObjectType.monoLine(size) else ceil(lineHeight * size).toInt()

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val laid = shown.result
        val size =
            laid?.let {
                with(it.layoutInput.density) {
                    it.layoutInput.style.fontSize
                        .toPx()
                }
            } ?: 0f
        val bound = if (laid == null) placeable.height else laid.lineCount * lineOf(size)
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
        return layout(placeable.width, height, baselines) { placeable.place(0, -lift) }
    }

    /**
     * What a parent asks before the text is laid out (a row sized by `IntrinsicSize.Min`) is answered without
     * [ShownLines], whose result is the last layout's, at some other width or size: the text's own height, held to
     * one line at [oneLineAt] when the caller says the text is one.
     */
    private fun IntrinsicMeasureScope.capped(height: Int): Int =
        if (oneLineAt.isSpecified) minOf(height, lineOf(oneLineAt.toPx())) else height

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurable: IntrinsicMeasurable,
        width: Int,
    ): Int = capped(measurable.minIntrinsicHeight(width))

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurable: IntrinsicMeasurable,
        width: Int,
    ): Int = capped(measurable.maxIntrinsicHeight(width))

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = measurable.minIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = measurable.maxIntrinsicWidth(height)
}
