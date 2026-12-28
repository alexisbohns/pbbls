package app.pbbls.android.core.ui.render.stone

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineColors
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValenceSizeGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** What [PaintedLitStone] asks the painter for. */
private fun litStoneSpec(
    valence: Valence,
    palette: EmotionPalette?,
    glyph: PebbleGlyph?,
    seed: Long,
    colors: SpineColors,
) = StoneSpec(
    size = valence.sizeGroup,
    polarity = valence.polarity,
    palette = palette?.toStonePalette(),
    glyph = glyph,
    seed = seed,
    shadow = colors.shadow,
    shadowAlpha = colors.shadowAlpha,
    night = colors.isNight,
)

private fun litStoneHeightPx(
    size: ValenceSizeGroup,
    widthPx: Int,
): Int {
    val box = StoneGeometry.outlineBox(size)
    return (widthPx * box.height / box.width).roundToInt()
}

/**
 * Paints into [StoneBitmapCache] the stone a [PaintedLitStone] of these arguments will ask for, so that its first frame finds
 * it. CPU-bound: call it off the main thread.
 */
internal fun prepareLitStone(
    valence: Valence,
    palette: EmotionPalette?,
    glyph: PebbleGlyph?,
    seed: Long,
    colors: SpineColors,
    width: Dp,
    density: Density,
    resources: Resources,
) {
    val widthPx = with(density) { width.roundToPx() }
    val heightPx = litStoneHeightPx(valence.sizeGroup, widthPx)
    StoneBitmapCache.get(litStoneSpec(valence, palette, glyph, seed, colors), widthPx, heightPx, density.density, resources)
}

/**
 * The stone as it was painted before the new ones (#1899): the bitmap of [StoneBitmapCache] alone, with no rings, no
 * press and no glint. Temporary, for the places not moved to `MomentStone` yet: the objects' laid stone, the pebble
 * block's and the success step's. New code takes `MomentStone`.
 *
 * A null [palette] draws a blank river pebble in grey, uncarved, whatever its polarity. [seed] is
 * `UuidHash.fnv1a(pebble.id)`. The carved glyph line scales with [width], so a larger stone carves heavier. Its shadow
 * falls past the box: no parent may clip it.
 */
@Composable
fun PaintedLitStone(
    valence: Valence,
    palette: EmotionPalette?,
    glyph: PebbleGlyph?,
    seed: Long,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = PebblesTheme.spine.colors
    val size = valence.sizeGroup
    val polarity = stonePolarity(valence.polarity, blank = palette == null)
    val outline = rememberStoneOutline(size, polarity)
    val density = LocalDensity.current
    val resources = LocalResources.current

    // The box is a fixed dp width, so its pixel size follows from the density
    // alone: the bitmap is ready on the first frame, with no layout round trip.
    val widthPx = with(density) { width.roundToPx() }
    val heightPx = litStoneHeightPx(size, widthPx)
    val spec = remember(size, valence.polarity, palette, glyph, seed, colors) { litStoneSpec(valence, palette, glyph, seed, colors) }
    val key = remember(spec, widthPx, heightPx, density.density) { StoneBitmapCache.key(spec, widthPx, heightPx, density.density) }
    // A preview has one frame: paint it there and then. On a device the first
    // paint leaves the main thread, and the frames until it lands draw the same
    // stone painted at another size if there is one (the Path's, when its page
    // opens), scaled, and the flat placeholder only when there is none. The
    // state is keyed, so a new key starts from its own cache hit or that
    // stand-in, never from the previous stone.
    val inspection = LocalInspectionMode.current
    val shown =
        remember(key) {
            mutableStateOf(
                StoneBitmapCache.peek(key)?.let { StoneFrame(it, exact = true) }
                    ?: if (inspection) {
                        StoneFrame(StoneBitmapCache.get(spec, widthPx, heightPx, density.density, resources), exact = true)
                    } else {
                        StoneBitmapCache.largest(spec, density.density)?.let { StoneFrame(it, exact = false) }
                    },
            )
        }
    LaunchedEffect(key) {
        if (shown.value?.exact != true) {
            // CPU-bound rasterisation with nothing injectable in a composable: one of the
            // two call-site dispatchers DispatchersModule's KDoc allows.
            val exact = withContext(Dispatchers.Default) { StoneBitmapCache.get(spec, widthPx, heightPx, density.density, resources) }
            shown.value = StoneFrame(exact, exact = true)
        }
    }
    val placeholder =
        remember(polarity, palette) {
            StoneTones.bodyRamp(polarity, palette?.toStonePalette() ?: BLANK_STONE_PALETTE)[1].color
        }

    Box(modifier.stoneBox(size, width)) {
        val frame = shown.value
        if (frame != null) {
            PaintedStoneImage(frame.painted, Modifier.fillMaxSize())
        } else {
            StonePlaceholder(outline = outline, size = size, color = placeholder, modifier = Modifier.fillMaxSize())
        }
    }
}

/** What a stone draws: its painted bitmap, and whether it was painted at this stone's own size or is another size's. */
private class StoneFrame(
    val painted: PaintedStone,
    val exact: Boolean,
)

/**
 * The painted bitmap drawn with its box on this one, so its margin (the
 * shadow) paints past the box on every side. Not an `Image`: that clips to its
 * bounds, the hard edge the margin exists to remove. The bitmap knows the box
 * it was painted for (itself less its margin), and the whole bitmap is scaled
 * from that box to the layout box: nothing for the stone's own size, the
 * stone with its own margin for a stand-in painted at another.
 */
@Composable
private fun PaintedStoneImage(
    painted: PaintedStone,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val destination = paintedDestination(painted, size.width, size.height)
        drawImage(image = painted.image, dstOffset = destination.offset, dstSize = destination.size)
    }
}

/** Where a painted bitmap is drawn: its top-left, relative to the layout box's, and its size, both in px. */
internal class PaintedDestination(
    val offset: IntOffset,
    val size: IntSize,
)

/**
 * The rectangle that draws [painted] so the box it was painted for (the bitmap less its margin) lands exactly on a
 * layout box of [boxWidth] x [boxHeight] px, its margin scaled by the same factors: the identity for the stone's
 * own size, and for a stand-in painted at another size the stone grown or shrunk with its own shadow.
 */
internal fun paintedDestination(
    painted: PaintedStone,
    boxWidth: Float,
    boxHeight: Float,
): PaintedDestination {
    val margin = painted.margin
    val sx = boxWidth / (painted.image.width - margin.left - margin.right)
    val sy = boxHeight / (painted.image.height - margin.top - margin.bottom)
    return PaintedDestination(
        offset = IntOffset((-margin.left * sx).roundToInt(), (-margin.top * sy).roundToInt()),
        size = IntSize((painted.image.width * sx).roundToInt(), (painted.image.height * sy).roundToInt()),
    )
}

/** The body filled flat in the ramp's middle tone, until the painted bitmap arrives. */
@Composable
private fun StonePlaceholder(
    outline: StoneOutline,
    size: ValenceSizeGroup,
    color: Color,
    modifier: Modifier,
) {
    val box = StoneGeometry.outlineBox(size)
    Canvas(modifier) {
        val pxPerUnit = this.size.width / box.width
        withTransform({ scale(pxPerUnit, pxPerUnit, Offset.Zero) }) {
            drawPath(outline.path, color)
        }
    }
}
