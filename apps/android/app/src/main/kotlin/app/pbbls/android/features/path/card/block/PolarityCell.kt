package app.pbbls.android.features.path.card.block

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.features.path.card.block.logic.BlockFigures
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout

private val LINE_WIDTH = 1.6.dp
private val DOT_RADIUS = 2.2.dp

/** The three curves' box: each [PebbleBlockLayout.CURVE_PITCH] under the one above. */
internal val POLARITY_CURVES_SIZE =
    DpSize(
        PebbleBlockLayout.CURVE.width,
        PebbleBlockLayout.CURVE_PITCH * (BlockFigures.POLARITY_STACK.size - 1) + PebbleBlockLayout.CURVE.height,
    )

/** One curve's line, and the neutral's dot. */
private class Curve(
    val polarity: ValencePolarity,
    val line: Path,
    val dot: Offset?,
)

/**
 * The three polarity curves, top to bottom: a smooth bell (positive), a flat line with a centre dot (neutral), a sharp
 * V (negative). The [chosen] one is in the emotion's [ink]; the others are blind, cut into the pulp. Decorative.
 */
@Composable
internal fun PolarityCurves(
    chosen: ValencePolarity?,
    ink: Color,
    pulp: PulpPalette,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier.size(POLARITY_CURVES_SIZE).drawWithCache {
            val curve = Offset(PebbleBlockLayout.CURVE.width.toPx(), PebbleBlockLayout.CURVE.height.toPx())
            val pitch = PebbleBlockLayout.CURVE_PITCH.toPx()
            val lineWidth = LINE_WIDTH.toPx()
            val dotRadius = DOT_RADIUS.toPx()
            val stroke = Stroke(lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val curves =
                BlockFigures.POLARITY_STACK.mapIndexed { index, polarity ->
                    val top = index * pitch
                    curve(polarity, Rect(0f, top, curve.x, top + curve.y), lineWidth)
                }
            onDrawBehind {
                curves.forEach { one ->
                    if (BlockFigures.inks(one.polarity, chosen)) {
                        drawCurve(one, ink, stroke, dotRadius)
                    } else {
                        engrave(pulp) { color -> drawCurve(one, color, stroke, dotRadius) }
                    }
                }
            }
        },
    )
}

private fun DrawScope.drawCurve(
    curve: Curve,
    color: Color,
    stroke: Stroke,
    dotRadius: Float,
) {
    drawPath(curve.line, color, style = stroke)
    curve.dot?.let { drawCircle(color, dotRadius, it) }
}

/** [polarity]'s curve in [box], inset for a stroke of [lineWidth] px (iOS `PolarityCurves.curve`). */
private fun curve(
    polarity: ValencePolarity,
    box: Rect,
    lineWidth: Float,
): Curve {
    val left = box.left + lineWidth / 2
    val right = box.right - lineWidth / 2
    val width = right - left
    val top = box.top + lineWidth
    val bottom = box.bottom - lineWidth
    val middle = box.center.x
    val path = Path()
    var dot: Offset? = null
    when (polarity) {
        ValencePolarity.HIGHLIGHT -> {
            // A smooth bell on a flat foot.
            val foot = bottom - 0.15f * (bottom - top)
            path.moveTo(left, foot)
            path.lineTo(left + 0.12f * width, foot)
            path.cubicTo(left + 0.3f * width, foot, left + 0.34f * width, top, middle, top)
            path.cubicTo(right - 0.34f * width, top, right - 0.3f * width, foot, right - 0.12f * width, foot)
            path.lineTo(right, foot)
        }
        ValencePolarity.NEUTRAL -> {
            path.moveTo(left, box.center.y)
            path.lineTo(right, box.center.y)
            dot = box.center
        }
        ValencePolarity.LOWLIGHT -> {
            // A flat line that drops to a sharp V.
            val shoulder = top + 0.15f * (bottom - top)
            path.moveTo(left, shoulder)
            path.lineTo(middle - 0.17f * width, shoulder)
            path.lineTo(middle, bottom)
            path.lineTo(middle + 0.17f * width, shoulder)
            path.lineTo(right, shoulder)
        }
    }
    return Curve(polarity, path, dot)
}
