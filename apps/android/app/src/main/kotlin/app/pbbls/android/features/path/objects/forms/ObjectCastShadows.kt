package app.pbbls.android.features.path.objects.forms

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import kotlin.math.abs
import kotlin.math.max

/** Skia reads a `BlurMaskFilter` radius as `σ = 0.57735 × radius + 0.5`, in pixels, and refuses a radius of 0. */
private const val SKIA_SIGMA_PER_RADIUS = 0.57735f
private const val SKIA_SIGMA_OFFSET = 0.5f
private const val MIN_BLUR_RADIUS_PX = 0.01f

/**
 * One of an object's cast shadows on the ground, in units of the object's width ([u]): its [opacity] on the scheme's
 * cast colour ([ObjectMaterials.cast]), its blur [radius] (SwiftUI's `.shadow(radius:)`: σ equals the radius, as measured on
 * iOS's renders, not half of it as a CSS blur), its offset [x], [y], and how
 * far the shape casting it is [inset] (a deep shadow is cast by a smaller sheet, the boards' negative spread). Port of
 * iOS `ObjectShadowLayer`.
 */
@Immutable
data class ObjectShadowLayer(
    val opacity: Float,
    val radius: Float,
    val x: Float = 0f,
    val y: Float,
    val inset: Float = 0f,
) {
    /**
     * A shadow this tight is a contact line, under a point at the Path's widths: drawn as an offset fill, not a blur
     * (a blur that small costs a pass and shows nothing a fill does not).
     */
    val isContact: Boolean get() = radius <= CONTACT_RADIUS

    companion object {
        const val CONTACT_RADIUS = 0.15f

        /**
         * How far a blur reaches past its shape, in radii (σ = radius, so two σ): past it a soft shadow holds 2 % of its
         * darkness, at most a few levels of 255 over the ground by day and four at night, so the raster cuts nothing that
         * shows. iOS's own room is the same two radii.
         */
        const val REACH = 2f

        /**
         * The room a raster must take round its object ([objectRaster]) so none of [layers] is clipped, plus [extra]
         * (a tilt, a part that sticks out). Leading and trailing take the larger of the two sides, so the room holds
         * under either layout direction. Never negative: a shadow that falls inside the object asks for nothing.
         */
        fun room(
            layers: List<ObjectShadowLayer>,
            u: Float,
            extra: ObjectInsets = ObjectInsets(),
        ): ObjectInsets {
            var top = 0f
            var bottom = 0f
            var side = 0f
            for (layer in layers) {
                val blur = if (layer.isContact) 0f else REACH * layer.radius
                top = max(top, blur - layer.y - layer.inset)
                bottom = max(bottom, blur + layer.y - layer.inset)
                side = max(side, blur + abs(layer.x) - layer.inset)
            }
            return ObjectInsets(
                top = top * u + extra.top,
                leading = side * u + extra.leading,
                bottom = bottom * u + extra.bottom,
                trailing = side * u + extra.trailing,
            )
        }
    }
}

/**
 * An object's cast shadows, to draw behind it: each layer is [shape] (the casting shape, in this scope's pixels) in the
 * scheme's cast colour at the layer's opacity, shrunk by its inset and moved by its offset; a soft layer is blurred
 * with a `BlurMaskFilter`, a contact layer is the same fill, sharp. [u] is one object unit in pixels. Drawn once into
 * the object's raster; nothing animates, and no blur modifier or render effect is involved.
 *
 * The inset shrinks the shape about its centre (the shape is a path, not a frame to lay out again), which is the inset
 * exactly for a rectangle and, for a rounded one, leaves its corner radii in proportion.
 */
fun DrawScope.drawObjectCastShadows(
    shape: Path,
    layers: List<ObjectShadowLayer>,
    u: Float,
    night: Boolean,
) {
    val cast = ObjectMaterials.cast(night)
    val bounds = shape.getBounds()
    drawIntoCanvas { canvas ->
        for (layer in layers) {
            val path = android.graphics.Path(shape.asAndroidPath())
            val inset = layer.inset * u
            val matrix = Matrix()
            if (inset != 0f && bounds.width > 0f && bounds.height > 0f) {
                matrix.setScale(
                    max(0f, bounds.width - 2 * inset) / bounds.width,
                    max(0f, bounds.height - 2 * inset) / bounds.height,
                    bounds.center.x,
                    bounds.center.y,
                )
            }
            matrix.postTranslate(layer.x * u, layer.y * u)
            path.transform(matrix)
            val paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = cast.copy(alpha = cast.alpha * layer.opacity).toArgb()
                    if (!layer.isContact) maskFilter = blurFor(layer.radius * u)
                }
            canvas.nativeCanvas.drawPath(path, paint)
        }
    }
}

/** The mask filter of a Gaussian blur of [sigma] pixels (SwiftUI's `.shadow(radius:)`). */
internal fun blurFor(sigma: Float): BlurMaskFilter {
    val radius = ((sigma - SKIA_SIGMA_OFFSET) / SKIA_SIGMA_PER_RADIUS).coerceAtLeast(MIN_BLUR_RADIUS_PX)
    return BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
}

/**
 * The soft shadow of one small part (a ring, an eyelet, a strand of string) in its own colour, made once (in a
 * `drawWithCache`) and drawn every frame with [drawSoftShadow]: [path] moved by [dx], [dy], blurred by [sigma] pixels, filled
 * or, with [stroke], stroked as the part is (its width, round caps and joins). SwiftUI's `.shadow(color:radius:x:y:)` on that
 * part. Holds a platform path and paint: build it where the size is known, never in a draw lambda.
 */
class SoftShadow(
    path: Path,
    color: Color,
    sigma: Float,
    dx: Float,
    dy: Float,
    stroke: Stroke? = null,
) {
    private val shape = android.graphics.Path(path.asAndroidPath()).apply { offset(dx, dy) }
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            maskFilter = blurFor(sigma)
            if (stroke != null) {
                style = Paint.Style.STROKE
                strokeWidth = stroke.width
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        }

    internal fun draw(scope: DrawScope) = scope.drawIntoCanvas { it.nativeCanvas.drawPath(shape, paint) }
}

/** Draws [shadow] (a [SoftShadow] made once): before the part it shades, inside the object's one layer. */
fun DrawScope.drawSoftShadow(shadow: SoftShadow) = shadow.draw(this)
