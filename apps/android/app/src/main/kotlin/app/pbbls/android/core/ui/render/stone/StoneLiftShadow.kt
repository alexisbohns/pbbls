package app.pbbls.android.core.ui.render.stone

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import app.pbbls.android.core.model.ValenceSizeGroup

/** The stone's far shadow as the flat stone had it, in px of a phone stone; its blur is in canvas units. */
private val FAR = Offset(3.86f, 6.95f)
private const val FAR_BLUR = 15f

private val PaperShadow = Color(red = 0x1D, green = 0x1B, blue = 0x16)
private const val PAPER_ALPHA = 0.30f
private const val NIGHT_ALPHA = 0.62f

/** Skia reads a `BlurMaskFilter` radius as `σ = 0.57735 × radius + 0.5`. */
private const val SIGMA_PER_RADIUS = 0.57735f

/**
 * The second, far shadow of a stone that is held [lift] above the ground (#1692), 0 to 1, a port of iOS's
 * `paintLiftShadow`: further, softer and stronger as it rises, nothing at 0. Drawn under the stone, whose picture has its
 * own shadow, from the outline's top left at [pxPerUnit]. It falls past the box.
 */
internal fun DrawScope.drawStoneLiftShadow(
    outline: StoneOutline,
    size: ValenceSizeGroup,
    night: Boolean,
    lift: Float,
    alpha: Float,
    pxPerUnit: Float,
) {
    if (lift <= 0f || alpha <= 0f) return
    val away = FAR * ((1 + lift) * StoneGeometry.unitsPerPx(size))
    val sigma = FAR_BLUR * (1 + 1.2f * lift) * StoneGeometry.canvasScale(size)
    val colour = if (night) Color.Black else PaperShadow
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colour.copy(alpha = (if (night) NIGHT_ALPHA else PAPER_ALPHA) * 0.5f * lift * alpha).toArgb()
            maskFilter = BlurMaskFilter((sigma - 0.5f) / SIGMA_PER_RADIUS, BlurMaskFilter.Blur.NORMAL)
        }
    withTransform({
        scale(pxPerUnit, pxPerUnit, Offset.Zero)
        translate(away.x, away.y)
    }) {
        drawIntoCanvas { it.nativeCanvas.drawPath(outline.path.asAndroidPath(), paint) }
    }
}
