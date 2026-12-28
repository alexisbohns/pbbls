package app.pbbls.android.features.path.card.block

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.ui.stones.MomentStone
import app.pbbls.android.core.ui.stones.stoneInputs
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.card.block.logic.PebbleBlockWords

/**
 * The block's stone cell, two rows tall: a wide oval hollow centred in it, the pebble's real stone resting in it bare,
 * with no rings. No label. On a bare moment the hollow is empty and says « Une pierre » in the muted ink.
 */
@Composable
internal fun StoneCell(
    content: PebbleBlockContent,
    pebble: MomentPebble?,
    families: List<String>?,
    pulp: PulpPalette,
    column: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(PebbleBlockLayout.oval(column)).rememberPulpHollow(PulpShape.OVAL, pulp),
            contentAlignment = Alignment.Center,
        ) {
            val valence = content.valence
            if (pebble != null && valence != null) {
                // A stone is a drawing: it is never mirrored.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    MomentStone(
                        valence = valence,
                        pebbleId = pebble.id,
                        families = families,
                        glyph = pebble.glyph,
                        width = PebbleBlockLayout.stoneSize(valence.sizeGroup, column).width,
                    )
                }
            } else {
                Text(
                    text = stringResource(PebbleBlockWords.STONE_QUESTION),
                    style = SpineTypography.blockValue,
                    color = pulp.color(pulp.muted),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * The picture [pebble]'s stone will ask for in its block, on a page [pageWidthPx] wide, to have it drawn ahead. Null when
 * there is none to ask for: the width (0) or the [families] are not known, or the page is too narrow for a block.
 */
internal fun blockStoneJob(
    pebble: MomentPebble,
    families: List<String>?,
    night: Boolean,
    pageWidthPx: Int,
    density: Density,
): StonePictureJob? {
    if (families == null || pageWidthPx <= 0) return null
    val pageWidth = with(density) { pageWidthPx.toDp() }
    val columnPx = density.blockColumnPx(PebbleBlockLayout.boxWidth(pageWidth))
    val column = with(density) { columnPx.toDp() }
    // The block draws nothing then.
    if (column <= PebbleBlockLayout.CELL_PADDING * 2) return null
    val width = PebbleBlockLayout.stoneSize(pebble.valence.sizeGroup, column).width
    return StonePictureJob(stoneInputs(pebble.valence, pebble.id, families, pebble.glyph, width), density.density, night)
}
