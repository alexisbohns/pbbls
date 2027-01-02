package app.pbbls.android.core.ui.stones

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.BlankStone
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.stoneBox
import kotlin.math.roundToInt

/**
 * What the stone of a pebble is drawn from, [width] wide. The one place that says so: what is on screen asks for its
 * picture with it, and so does whoever has a picture drawn ahead, or the two would be two pictures.
 */
fun stoneInputs(
    valence: Valence,
    pebbleId: String,
    families: List<String>,
    glyph: PebbleGlyph?,
    width: Dp,
): StoneInputs =
    StoneInputs(
        positiveness = valence.positiveness,
        intensity = valence.intensity,
        families = families,
        strokes = glyph?.strokes.orEmpty().map { SignStroke(it.d, it.width) },
        pebbleId = pebbleId,
        displayed = StoneGeometry.longestSide(valence.sizeGroup, width).value.roundToInt(),
    )

/** The picture that stone asks for: the same, but for the screen's density and theme. For whoever has it drawn ahead. */
fun stoneJob(
    valence: Valence,
    pebbleId: String,
    families: List<String>,
    glyph: PebbleGlyph?,
    width: Dp,
    density: Density,
    night: Boolean,
) = StonePictureJob(stoneInputs(valence, pebbleId, families, glyph, width), density.density, night)

/**
 * A moment's stone (#1899), as the web's `MomentStone`: its pebble's, or the blank stone while it is not a pebble yet
 * (null [pebbleId], R4).
 *
 * [families] are the emotions' (`EmotionPaletteService.familiesOf`). Null, they are not known yet: the matter follows
 * them, so a grey silhouette holds the place and no picture is asked for. Empty, the pebble has none: a grey stone.
 *
 * [width] is the outline's, and its longest side should be a whole dp (`StoneGeometry.widthFor`): pictures are asked for
 * at whole sizes. A stone whose width is animated gives as [askedWidth] the one its picture is for. The shadow falls past
 * the box: no parent may clip it, or fade it in a layer of its own. [scale] is read when the stone is drawn, never in
 * composition.
 *
 * With [hiddenUntilDrawn] a pebble's stone shows nothing until its picture ([StonePictureImage]), nor while its
 * families are not known.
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
    askedWidth: Dp = width,
    hiddenUntilDrawn: Boolean = false,
) {
    val size = valence.sizeGroup
    if (pebbleId == null) {
        Box(modifier.stoneBox(size, width).scaledBy(scale).clearAndSetSemantics {}) { BlankStone(Modifier.fillMaxSize()) }
        return
    }
    if (families == null) {
        if (hiddenUntilDrawn) {
            Box(modifier.stoneBox(size, width))
            return
        }
        GreySilhouette(size, valence.polarity, width, modifier, scale)
        return
    }
    val inputs =
        remember(valence, pebbleId, families, glyph, askedWidth) { stoneInputs(valence, pebbleId, families, glyph, askedWidth) }
    StonePictureImage(inputs, size, valence.polarity, width, modifier, scale, hiddenUntilDrawn = hiddenUntilDrawn)
}
