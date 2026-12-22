package app.pbbls.android.features.path.card.block

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.marks.drawFlatStone
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.rememberStoneOutline
import app.pbbls.android.features.path.card.block.logic.BlockFigures
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout

private val PEBBLE = DpSize(16.dp, 7.dp)
private val MENHIR = DpSize(8.dp, 19.dp)
private val GROUND = 1.dp

/** `DolmenMark`'s stones, in its own measures: two uprights stood on end, a capstone sunk onto them. */
private const val UPRIGHT_LENGTH = 20f
private const val UPRIGHT_THICKNESS = 11f
private const val UPRIGHT_SPREAD = 13f
private const val CAP_WIDTH = 29f
private const val CAP_HEIGHT = 10f
private const val CAP_SINK = 3f
private val DOLMEN_WIDTH = maxOf(CAP_WIDTH, UPRIGHT_SPREAD + UPRIGHT_THICKNESS)
private const val DOLMEN_HEIGHT = UPRIGHT_LENGTH + CAP_HEIGHT - CAP_SINK
private const val QUARTER_TURN = 90f

/** The three figures' box, at iOS's widths, with the ground's two edges under them. */
internal val INTENSITY_FIGURES_SIZE =
    DpSize(
        PEBBLE.width + MENHIR.width + PebbleBlockLayout.FIGURE_BOX.width + PebbleBlockLayout.FIGURE_GAP * 2,
        PebbleBlockLayout.FIGURE_BOX.height + GROUND * 2,
    )

/** A lying stone's unit box and outline. */
private class FlatStone(
    val outline: Path,
    val width: Float,
    val height: Float,
)

/**
 * The intensity figures, built from the Path rail's flat stones, standing on a pressed ground line: a flat pebble (a
 * day), a menhir (a week), a dolmen (a month). The [chosen] one is in the emotion's [ink]; the others are blind, cut
 * into the pulp. Decorative.
 */
@Composable
internal fun IntensityFigures(
    chosen: ValenceSizeGroup?,
    ink: Color,
    pulp: PulpPalette,
    modifier: Modifier = Modifier,
) {
    val outline = rememberStoneOutline(ValenceSizeGroup.MEDIUM, ValencePolarity.NEUTRAL)
    val box = StoneGeometry.outlineBox(ValenceSizeGroup.MEDIUM)
    Spacer(
        modifier.size(INTENSITY_FIGURES_SIZE).drawWithCache {
            val stone = FlatStone(outline.path, box.width, box.height)
            val ground = GROUND.toPx()
            val groundY = size.height - ground * 2
            val gap = PebbleBlockLayout.FIGURE_GAP.toPx()
            val widths =
                listOf(PEBBLE.width.toPx(), MENHIR.width.toPx(), PebbleBlockLayout.FIGURE_BOX.width.toPx())
            onDrawBehind {
                // The ground, pressed: its shaded wall, then its lit edge under it.
                drawRect(pulp.color(pulp.shade), Offset(0f, groundY), Size(size.width, ground))
                drawRect(pulp.color(pulp.lip), Offset(0f, groundY + ground), Size(size.width, ground))
                var left = 0f
                BlockFigures.INTENSITY_ROW.forEachIndexed { index, group ->
                    val width = widths[index]
                    if (BlockFigures.inks(group, chosen)) {
                        figure(group, stone, left, width, groundY, ink)
                    } else {
                        engrave(pulp) { color -> figure(group, stone, left, width, groundY, color) }
                    }
                    left += width + gap
                }
            }
        },
    )
}

/** [group]'s figure in the slot from [left], [slot] px wide, its foot on [groundY]. */
private fun DrawScope.figure(
    group: ValenceSizeGroup,
    stone: FlatStone,
    left: Float,
    slot: Float,
    groundY: Float,
    color: Color,
) {
    val centre = left + slot / 2
    when (group) {
        ValenceSizeGroup.SMALL -> {
            val height = PEBBLE.height.toPx()
            lying(stone, centre, groundY - height, PEBBLE.width.toPx(), height, color)
        }
        ValenceSizeGroup.MEDIUM -> {
            val length = MENHIR.height.toPx()
            upright(stone, Offset(centre, groundY - length / 2), length, MENHIR.width.toPx(), color)
        }
        ValenceSizeGroup.LARGE -> {
            val scale =
                minOf(
                    PebbleBlockLayout.FIGURE_BOX.width.toPx() / DOLMEN_WIDTH,
                    PebbleBlockLayout.FIGURE_BOX.height.toPx() / DOLMEN_HEIGHT,
                )
            val length = UPRIGHT_LENGTH * scale
            upright(stone, Offset(centre - UPRIGHT_SPREAD * scale / 2, groundY - length / 2), length, UPRIGHT_THICKNESS * scale, color)
            upright(stone, Offset(centre + UPRIGHT_SPREAD * scale / 2, groundY - length / 2), length, UPRIGHT_THICKNESS * scale, color)
            val top = groundY - length - CAP_HEIGHT * scale + CAP_SINK * scale
            lying(stone, centre, top, CAP_WIDTH * scale, CAP_HEIGHT * scale, color)
        }
    }
}

/** A stone lying, [width] × [height] px, centred on [centreX] with its top at [top]. */
private fun DrawScope.lying(
    stone: FlatStone,
    centreX: Float,
    top: Float,
    width: Float,
    height: Float,
    color: Color,
) {
    // `drawFlatStone` centres on the scope's width: carry that centre to the figure's.
    translate(left = centreX - size.width / 2) {
        drawFlatStone(stone.outline, stone.width, stone.height, width, height, top, color, stroke = null)
    }
}

/** A stone stood on end, as `DolmenMark` turns its uprights: drawn lying, then turned a quarter about its centre. */
private fun DrawScope.upright(
    stone: FlatStone,
    centre: Offset,
    length: Float,
    thickness: Float,
    color: Color,
) {
    rotate(QUARTER_TURN, centre) { lying(stone, centre.x, centre.y - thickness / 2, length, thickness, color) }
}
