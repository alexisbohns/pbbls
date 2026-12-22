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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.ui.render.stone.LitStone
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
                        seed = UuidHash.fnv1a(pebble.id),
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
