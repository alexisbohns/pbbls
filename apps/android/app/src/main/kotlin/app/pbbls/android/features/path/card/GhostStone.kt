package app.pbbls.android.features.path.card

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.rememberStoneOutline
import app.pbbls.android.core.ui.render.stone.stoneBox

private val GHOST_WIDTH = 64.dp
private val GHOST_STROKE = 1.25.dp
private val GHOST_DASH = 4.dp

/**
 * The stone its card will carry, as a dashed outline: a medium river pebble, whatever comes. [width] is
 * the page's 64 dp and [ink] the page's third ink unless a host (the valence step's empty slot) says otherwise.
 */
@Composable
internal fun GhostStone(
    modifier: Modifier = Modifier,
    width: Dp = GHOST_WIDTH,
    ink: Color = PebblesTheme.spine.colors.ink3,
) {
    val outline = rememberStoneOutline(GHOST_SIZE, GHOST_POLARITY)
    val density = LocalDensity.current
    val dashes = remember(density) { ghostDashes(density) }
    Canvas(modifier.stoneBox(GHOST_SIZE, width = width)) { drawGhostStone(outline.path, size.width, ink, dashes) }
}

/** The ghost's silhouette: a medium river pebble, the outline [drawGhostStone] takes. */
internal val GHOST_SIZE = ValenceSizeGroup.MEDIUM
internal val GHOST_POLARITY = ValencePolarity.NEUTRAL

/**
 * The ghost's dashes in outline units, [GHOST_DASH] long on the page's [GHOST_WIDTH] ghost:
 * made once per density, and growing with the outline when the completion flies it.
 */
internal fun ghostDashes(density: Density): PathEffect {
    val unit = with(density) { GHOST_WIDTH.toPx() } / StoneGeometry.outlineBox(GHOST_SIZE).width
    val dash = with(density) { GHOST_DASH.toPx() } / unit
    return PathEffect.dashPathEffect(floatArrayOf(dash, dash))
}

/**
 * The ghost stone's dashed [outline] (the [GHOST_SIZE] outline, in outline units) at
 * [width] px from the origin, with [dashes] from [ghostDashes]: the bare page draws it in
 * its place, the completion in flight to the card's clearing. Drawn under a scale, the
 * stroke divided back to [GHOST_STROKE], so a frame of the flight allocates no path.
 */
internal fun DrawScope.drawGhostStone(
    outline: Path,
    width: Float,
    ink: Color,
    dashes: PathEffect,
    alpha: Float = 1f,
) {
    val scale = width / StoneGeometry.outlineBox(GHOST_SIZE).width
    val stroke = GHOST_STROKE.toPx() / scale
    withTransform({ scale(scale, scale, Offset.Zero) }) {
        drawPath(outline, ink, alpha = alpha, style = Stroke(width = stroke, pathEffect = dashes))
    }
}
