package app.pbbls.android.features.path.card.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.features.path.card.block.logic.PebbleBlockCell
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.card.block.logic.PebbleBlockWords

private val VALUE_GAP = 3.dp

/** The density the small-caps labels are set in: they stop growing at [PebbleBlockLayout.LABEL_MAX_FONT_SCALE]. */
@Composable
internal fun rememberLabelDensity(): Density {
    val density = LocalDensity.current
    return remember(density) {
        if (density.fontScale <= PebbleBlockLayout.LABEL_MAX_FONT_SCALE) {
            density
        } else {
            Density(density.density, PebbleBlockLayout.LABEL_MAX_FONT_SCALE)
        }
    }
}

/**
 * A question as it is drawn: the space before its "?" made unbreakable, so the mark never stands alone on a line. The
 * TalkBack label keeps the authored string.
 */
internal fun glueQuestion(text: String): String = text.replace(" ?", "\u00A0?")

/** The words a cell draws: its label, and its value or the empty block's question. */
internal class BlockCellWords(
    val label: String?,
    val value: String?,
)

@Composable
internal fun rememberCellWords(
    cell: PebbleBlockCell,
    content: PebbleBlockContent,
): BlockCellWords {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(cell, content, resources, locale) {
        BlockCellWords(
            label = PebbleBlockWords.labelRes(cell)?.let(resources::getString),
            value = PebbleBlockWords.value(cell, content, resources, locale)?.let(::glueQuestion),
        )
    }
}

/**
 * A cell's small-caps label and, under it, its value in italic: [valueInk] on a pebble, the muted ink on the empty
 * block, whose value is a question.
 */
@Composable
internal fun BlockCellText(
    cell: PebbleBlockCell,
    content: PebbleBlockContent,
    valueInk: Color,
    pulp: PulpPalette,
    modifier: Modifier = Modifier,
    valueDensity: Density = LocalDensity.current,
    valueMinHeight: Dp = 0.dp,
) {
    val words = rememberCellWords(cell, content)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(VALUE_GAP)) {
        words.label?.let { label ->
            CompositionLocalProvider(LocalDensity provides rememberLabelDensity()) {
                Text(label, style = SpineTypography.blockLabel, color = pulp.color(pulp.muted))
            }
        }
        words.value?.let { value ->
            CompositionLocalProvider(LocalDensity provides valueDensity) {
                Text(
                    text = value,
                    style = SpineTypography.blockValue,
                    color = if (content.isEmpty) pulp.color(pulp.muted) else valueInk,
                    modifier = Modifier.heightIn(min = valueMinHeight),
                )
            }
        }
    }
}
