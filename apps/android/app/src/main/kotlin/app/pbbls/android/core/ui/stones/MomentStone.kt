package app.pbbls.android.core.ui.stones

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.BlankStone
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.stoneBox
import kotlin.math.roundToInt

/**
 * A moment's stone (#1899), as the web's `MomentStone`: its pebble's, or the blank stone while it is not a pebble yet
 * (null [pebbleId], R4).
 *
 * [families] are the emotions' (`EmotionPaletteService.familiesOf`). Null, they are not known yet: the matter follows
 * them, so a grey silhouette holds the place and no picture is asked for. Empty, the pebble has none: a grey stone.
 *
 * [width] is the outline's, and its longest side should be a whole dp (`StoneGeometry.widthFor`): pictures are asked for
 * at whole sizes. The shadow falls past the box: no parent may clip it, or fade it in a layer of its own. [scale] is read
 * when the stone is drawn, never in composition.
 *
 * Silent, the blank stone's own label included: whoever shows it says what it is.
 */
@Composable
fun MomentStone(
    valence: Valence,
    pebbleId: String?,
    families: List<String>?,
    glyph: PebbleGlyph?,
    width: Dp,
    modifier: Modifier = Modifier,
    scale: () -> Float = { 1f },
) {
    val size = valence.sizeGroup
    if (pebbleId == null) {
        Box(modifier.stoneBox(size, width).scaledBy(scale).clearAndSetSemantics {}) { BlankStone(Modifier.fillMaxSize()) }
        return
    }
    if (families == null) {
        GreySilhouette(size, valence.polarity, width, modifier, scale)
        return
    }
    val displayed = StoneGeometry.longestSide(size, width).value.roundToInt()
    val inputs =
        remember(valence, pebbleId, families, glyph, displayed) {
            StoneInputs(
                positiveness = valence.positiveness,
                intensity = valence.intensity,
                families = families,
                strokes = glyph?.strokes.orEmpty().map { SignStroke(it.d, it.width) },
                pebbleId = pebbleId,
                displayed = displayed,
            )
        }
    StonePictureImage(inputs, size, valence.polarity, width, modifier, scale)
}
