package app.pbbls.android.features.path.objects.forms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.LitStone
import app.pbbls.android.core.ui.render.stone.StonePressState

/**
 * The real stone laid on an object (port of iOS `LaidStone`): the lit stone ([LitStone]) with its own painted contact
 * and cast shadows, and nothing else, so no rings and no halo (`rings = 0`: they are not part of the stone), no press,
 * no ripple. Never pinned, clipped or stuck. Framed as [PebbleMarkGeometry.frame] says ([width] wide); the shadow falls
 * past the frame, so a parent must not clip it. Cost: the stone is the bitmap cache's, painted once per (stone, size,
 * density) and reused; no timer, no animation.
 *
 * Always laid left to right: a physical picture never mirrors, and the lit stone sits at its leading edge with
 * asymmetric shadow margins, so a right-to-left layout would shift it.
 */
@Composable
fun LaidStone(
    valence: Valence,
    glyph: PebbleGlyph?,
    palette: EmotionPalette?,
    seed: Long,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        LitStone(
            valence = valence,
            palette = palette,
            glyph = glyph,
            seed = seed,
            press = remember { StonePressState() },
            modifier = modifier,
            width = width,
            rings = 0f,
        )
    }
}
