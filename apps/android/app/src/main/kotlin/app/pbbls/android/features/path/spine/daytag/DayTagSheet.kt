package app.pbbls.android.features.path.spine.daytag

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import app.pbbls.android.features.path.objects.forms.ObjectGrainSet
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles
import app.pbbls.android.features.path.objects.forms.ObjectInsets
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.objectRaster
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

// What the four tags share: the one raster they are drawn into, the room round it, and the few strokes that are not a
// moment object's.

/** What a tag writes: the day's [words] in its face, and the face's [size]. */
internal data class TagText(
    val words: String,
    val style: TextStyle,
    val size: TextUnit,
)

/** The room a raster takes round a tag: its shadows' reach plus what its tilt turns past its frame. Lengths in dp. */
internal object DayTagRoom {
    fun room(
        width: Float,
        height: Float,
        degrees: Float,
        shadows: List<ObjectShadowLayer>,
    ): ObjectInsets {
        val radians = abs(degrees) * PI.toFloat() / 180f
        val turnedX = (width * cos(radians) + height * sin(radians) - width) / 2f + 1f
        val turnedY = (width * sin(radians) + height * cos(radians) - height) / 2f + 1f
        return ObjectShadowLayer.room(shadows, u = 1f, extra = ObjectInsets(turnedY, turnedX, turnedY, turnedX))
    }
}

/**
 * A tag's picture: a box of [width] × [height] px turned by [degrees], drawn by [build] into the tag's one raster
 * ([objectRaster], grown by [room]). Nothing here runs again until the tag's words, face or material change.
 *
 * The box keeps its size in a column narrower than it, as iOS's `fixedSize` does: a long day name at a large font stays
 * whole and centred, and the day line is only told the column's width.
 */
@Composable
internal fun TagSheet(
    width: Float,
    height: Float,
    degrees: Float,
    room: ObjectInsets,
    onDraw: () -> Unit,
    modifier: Modifier,
    build: CacheDrawScope.() -> DrawScope.() -> Unit,
) {
    val density = LocalDensity.current
    Box(
        modifier
            // Before the raster, which is grown from this size: inside it, the layer would cut what the column has no room for.
            .requiredSize(with(density) { ceil(width).toDp() }, with(density) { ceil(height).toDp() })
            .objectRaster(room)
            .graphicsLayer { rotationZ = degrees }
            .drawWithCache {
                val picture = build()
                onDrawBehind {
                    onDraw()
                    picture()
                }
            },
    )
}

/** One line of [text], never wrapped or cut. */
internal fun TextMeasurer.line(
    text: String,
    style: TextStyle,
): TextLayoutResult = measure(text, style, softWrap = false, maxLines = 1)

/**
 * The line's advance as its paragraph reports it: not the exact one, since Android rounds it up to a whole pixel and may add
 * half of one. A word set letter by letter so runs a little wider than iOS's.
 */
internal val TextLayoutResult.advance: Float get() = multiParagraph.maxIntrinsicWidth

/** This shape's outline over [size], as a path: the cut and torn tapes are all [Outline.Generic]. */
internal fun Shape.path(
    size: Size,
    density: Density,
): Path =
    when (val outline = createOutline(size, LayoutDirection.Ltr, density)) {
        is Outline.Generic -> outline.path
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
    }

/** SwiftUI's blur of σ [sigma] px as a text shadow's radius (Skia reads `σ = 0.57735 × radius + 0.5`). */
private fun blurRadius(sigma: Float): Float = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0.01f)

/** A letter's blurred copy under it: the stretched plastic's haze, or ink spread into the paper. */
internal fun bleed(
    color: Color,
    sigma: Float,
): Shadow = Shadow(color, Offset.Zero, blurRadius(sigma))

/** A grain tile laid over the scope in a tag's own [color] and [alpha], where the moment objects lay a kind's own ink. */
internal fun DrawScope.drawTagTooth(
    grain: ObjectGrainSet,
    color: Color,
    alpha: Float,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    val scale = density / ObjectGrainTiles.SCALE
    val area = size
    scale(scale, pivot = Offset.Zero) {
        drawRect(
            brush = grain.darkBrush,
            size = area / scale,
            alpha = alpha,
            colorFilter = ColorFilter.tint(color, BlendMode.SrcIn),
            blendMode = blendMode,
        )
    }
}
