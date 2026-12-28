package app.pbbls.android.core.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.model.BlankPalette
import app.pbbls.android.core.model.PebbleFrameColors
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.rememberStoneOutline

/**
 * A stone: the outline silhouette filled with [colors], and the composed
 * shape + derived glyph traced on top at one weight, down-scaled per
 * [PebbleOutlineGeometry] as the server render used to be.
 */
@Composable
fun PebbleStone(
    valence: Valence,
    glyph: PebbleGlyph?,
    colors: PebbleFrameColors,
    modifier: Modifier = Modifier,
) {
    StoneLayers(
        valence = valence,
        colors = colors,
        modifier = modifier,
    ) { scale ->
        val model = rememberStoneModel(valence, glyph) ?: return@StoneLayers
        PebbleStaticRender(
            model = model,
            cacheKey = StoneComposer.cacheKey(valence.sizeGroup, valence.polarity, glyph),
            strokeHex = colors.strokeHex,
            modifier = Modifier.fillMaxSize().scale(scale),
        )
    }
}

/** The outline's thickness on screen, whatever the stone's size: the web's 1.5 px line does not scale with the stone. */
private val BLANK_OUTLINE = 1.5.dp

/**
 * A moment that is not a pebble yet (R4), as the web's `BlankStone`: the medium neutral silhouette with nothing carved,
 * a faint wash inside an opaque outline. Without the outline, the wash alone is barely there on the ground. The colours are
 * [BlankPalette]'s, the same in light and dark.
 */
@Composable
fun BlankStone(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.moment_blank_a11y)
    val outline = rememberStoneOutline(ValenceSizeGroup.MEDIUM, ValencePolarity.NEUTRAL)
    val box = StoneGeometry.outlineBox(ValenceSizeGroup.MEDIUM)
    Box(modifier.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.aspectRatio(box.width / box.height)) {
            val pxPerUnit = size.width / box.width
            // In the outline's units, so that the scale below brings it back to the screen's.
            val line = Stroke(BLANK_OUTLINE.toPx() / pxPerUnit, join = StrokeJoin.Round)
            scale(pxPerUnit, Offset.Zero) {
                drawPath(outline.path, BlankPalette.surface)
                drawPath(outline.path, BlankPalette.primary, style = line)
            }
        }
    }
}

/** The filled silhouette, with [carving] traced on top. */
@Composable
private fun StoneLayers(
    valence: Valence,
    colors: PebbleFrameColors,
    modifier: Modifier,
    carving: @Composable (scale: Float) -> Unit,
) {
    val sizeGroup = valence.sizeGroup
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.aspectRatio(PebbleOutlineGeometry.aspectRatio(sizeGroup)),
            contentAlignment = Alignment.Center,
        ) {
            PebbleOutlineBackdrop(
                sizeGroup = sizeGroup,
                polarity = valence.polarity,
                fillHex = colors.fillHex,
                fillOpacity = colors.fillOpacity,
                modifier = Modifier.fillMaxSize(),
            )
            carving(PebbleOutlineGeometry.pebbleScale(sizeGroup))
        }
    }
}
