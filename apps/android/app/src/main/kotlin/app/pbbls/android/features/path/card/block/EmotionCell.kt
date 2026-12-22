package app.pbbls.android.features.path.card.block

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.features.path.card.block.logic.PebbleBlockCell
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent

/**
 * The block's emotion cell, [width] wide inside: its label, and the emotion's name in the emotion's ink. A name with a
 * word wider than the cell (« émerveillement » at a large font) is set smaller rather than split.
 */
@Composable
internal fun EmotionCell(
    content: PebbleBlockContent,
    ink: Color,
    pulp: PulpPalette,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val words = rememberCellWords(PebbleBlockCell.EMOTION, content)
    val valueDensity =
        remember(words, width, density) {
            val widest =
                words.value
                    ?.split(' ')
                    ?.maxOfOrNull {
                        measurer
                            .measure(it, SpineTypography.blockValue, softWrap = false, maxLines = 1)
                            .size.width
                    } ?: 0
            val scale = fit(with(density) { width.toPx() }, widest.toFloat())
            if (scale < 1f) Density(density.density * scale, density.fontScale) else density
        }
    BlockCellText(PebbleBlockCell.EMOTION, content, ink, pulp, modifier, valueDensity)
}
