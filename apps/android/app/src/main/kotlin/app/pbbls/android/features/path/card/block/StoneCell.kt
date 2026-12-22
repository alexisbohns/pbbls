package app.pbbls.android.features.path.card.block

import android.content.res.Resources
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
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.designsystem.SpineColors
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.ui.render.stone.LitStone
import app.pbbls.android.core.ui.render.stone.prepareLitStone
import app.pbbls.android.core.ui.render.stone.rememberStonePressState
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
    palette: EmotionPalette?,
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
                    LitStone(
                        valence = valence,
                        palette = palette,
                        glyph = pebble.glyph,
                        seed = blockStoneSeed(pebble),
                        press = rememberStonePressState(),
                        width = PebbleBlockLayout.stoneSize(valence.sizeGroup, column).width,
                        rings = 0f,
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

private fun blockStoneSeed(pebble: MomentPebble): Long = UuidHash.fnv1a(pebble.id)

/**
 * Paints ahead the stone [pebble]'s block will rest in its hollow on a page [pageWidthPx] wide; nothing while the width
 * is not known (0). CPU-bound: call it off the main thread.
 */
internal fun prepareBlockStone(
    pebble: MomentPebble,
    palette: EmotionPalette?,
    colors: SpineColors,
    pageWidthPx: Int,
    density: Density,
    resources: Resources,
) {
    if (pageWidthPx <= 0) return
    val pageWidth = with(density) { pageWidthPx.toDp() }
    val columnPx = density.blockColumnPx(PebbleBlockLayout.boxWidth(pageWidth))
    val column = with(density) { columnPx.toDp() }
    // The block draws nothing then.
    if (column <= PebbleBlockLayout.CELL_PADDING * 2) return
    val valence = pebble.valence
    val width = PebbleBlockLayout.stoneSize(valence.sizeGroup, column).width
    prepareLitStone(valence, palette, pebble.glyph, blockStoneSeed(pebble), colors, width, density, resources)
}
