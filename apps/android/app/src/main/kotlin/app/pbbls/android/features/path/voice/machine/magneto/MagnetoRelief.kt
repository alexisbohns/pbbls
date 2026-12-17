package app.pbbls.android.features.path.voice.machine.magneto

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/** Skia reads a `BlurMaskFilter` radius as `σ = 0.57735 × radius + 0.5`, in pixels, and refuses a radius of 0. */
private const val SKIA_SIGMA_PER_RADIUS = 0.57735f
private const val SKIA_SIGMA_OFFSET = 0.5f
private const val MIN_BLUR_RADIUS_PX = 0.01f

/**
 * A still part of the machine, [width] by [height] units at [x], [y]. It is drawn once into a texture of its own,
 * [margin] wider on each side for its shadows, so nothing under the turning reels is drawn again, or blurred again,
 * with them. [onDraw] works in the machine's units, one to a dp, from the part's own corner.
 */
@Composable
internal fun MagnetoPart(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    modifier: Modifier = Modifier,
    margin: Float = 0f,
    onDraw: DrawScope.() -> Unit,
) {
    Spacer(
        Modifier
            .offset(x.dp, y.dp)
            .size(width.dp, height.dp)
            .requiredSize((width + margin * 2).dp, (height + margin * 2).dp)
            .then(modifier)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind { inUnits { translate(margin, margin) { onDraw() } } },
    )
}

internal fun DrawScope.inUnits(block: DrawScope.() -> Unit) = scale(density, pivot = Offset.Zero, block = block)

/** A rounded rectangle, all in units. [spread] grows it on every side and leaves the corners' radius alone, as iOS does. */
internal fun roundRect(
    width: Float,
    height: Float,
    radius: Float,
    spread: Float = 0f,
): Path =
    Path().apply {
        val bounds = Rect(Offset(-spread, -spread), Size(width + spread * 2, height + spread * 2))
        addRoundRect(RoundRect(bounds, CornerRadius(radius)))
    }

internal fun circle(
    radius: Float,
    center: Offset = Offset.Zero,
): Path = Path().apply { addOval(Rect(center, radius)) }

/** A CSS `box-shadow`: [shape] moved and blurred. A CSS blur is twice the Gaussian's σ. */
internal fun DrawScope.cast(
    shape: Path,
    color: Color,
    x: Float = 0f,
    y: Float = 0f,
    blur: Float = 0f,
) {
    if (blur == 0f) {
        translate(x, y) { drawPath(shape, color) }
    } else {
        drawBlurred(shape, color, Offset(x, y), sigma = blur / 2)
    }
}

/** A CSS inset `box-shadow`: everything outside [shape], moved and blurred, seen only inside it. */
internal fun DrawScope.inset(
    shape: Path,
    color: Color,
    x: Float = 0f,
    y: Float = 0f,
    blur: Float = 0f,
) {
    val outside =
        Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(shape.getBounds().inflate(blur * 2 + 8f))
            addPath(shape)
        }
    clipPath(shape) { cast(outside, color, x, y, blur) }
}

/** Blurs in pixels, at no canvas scale, so the σ means the same whatever draws it. */
private fun DrawScope.drawBlurred(
    shape: Path,
    color: Color,
    offset: Offset,
    sigma: Float,
) {
    val px = density
    val moved = android.graphics.Path(shape.asAndroidPath())
    moved.transform(
        android.graphics.Matrix().apply {
            setScale(px, px)
            preTranslate(offset.x, offset.y)
        },
    )
    val radius = ((sigma * px - SKIA_SIGMA_OFFSET) / SKIA_SIGMA_PER_RADIUS).coerceAtLeast(MIN_BLUR_RADIUS_PX)
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        }
    scale(1 / px, pivot = Offset.Zero) {
        drawIntoCanvas { it.nativeCanvas.drawPath(moved, paint) }
    }
}
