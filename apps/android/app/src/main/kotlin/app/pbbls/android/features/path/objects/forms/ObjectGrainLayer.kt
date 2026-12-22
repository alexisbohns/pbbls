package app.pbbls.android.features.path.objects.forms

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.features.path.objects.logic.ObjectGrain

/** The ink [kind]'s tile is laid in, before the night's dim: the board's `--grain`, `--fibre` and `--kraft` colour. */
fun grainInk(kind: ObjectGrain): Color =
    when (kind) {
        ObjectGrain.PAPER -> ObjectMaterials.GRAIN_INK
        ObjectGrain.FIBRE -> ObjectMaterials.FIBRE_INK
        ObjectGrain.KRAFT -> ObjectMaterials.KRAFT_INK
        ObjectGrain.PLASTIC -> ObjectMaterials.PLASTIC_INK
    }

/**
 * A kind's tiles as a draw reads them: the dark tile and, for kraft, the light hairs', each held as a repeating
 * shader made once, so a draw never allocates or generates (the postmark noise rule). Remembered by
 * [rememberObjectGrain].
 */
@Immutable
class ObjectGrainSet internal constructor(
    dark: ImageBitmap,
    light: ImageBitmap?,
) {
    internal val darkBrush = ShaderBrush(ImageShader(dark, TileMode.Repeated, TileMode.Repeated))
    internal val lightBrush = light?.let { ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)) }
}

/**
 * [kind]'s tiles, asked of [ObjectGrainTiles] once in composition (a model that draws before a warm-up landed makes
 * its tile here, once); null when the tile could not be made, and the object draws flat.
 */
@Composable
fun rememberObjectGrain(kind: ObjectGrain): ObjectGrainSet? =
    remember(kind) {
        ObjectGrainTiles.tile(kind)?.let { dark -> ObjectGrainSet(dark, ObjectGrainTiles.tile(kind, ObjectGrainTiles.Pass.LIGHT)) }
    }

/**
 * Draws [kind]'s grain over the scope's bounds (or inside [clip], in the scope's coordinates): [grain]'s tile repeated
 * at the dp size iOS draws it, tinted [grainInk] (dimmed at [night], as the material under it), at the kind's opacity
 * and blend (kraft multiplies); then kraft's lighter hairs, tinted [ObjectMaterials.KRAFT_LIGHT], over that. No tile,
 * shader or brush is made here; each tint is a `ColorFilter` made per draw (two for kraft), the only allocations. Draw it
 * inside the object's one layer ([objectRaster]), over the material. [strength] scales both
 * opacities (a card lays its grain at 85 %, as iOS's `.opacity(0.85)` rides each layer, not their group).
 */
fun DrawScope.drawObjectGrain(
    kind: ObjectGrain,
    grain: ObjectGrainSet,
    clip: Path?,
    night: Boolean,
    strength: Float = 1f,
) {
    // One tile is TILE / SCALE dp on screen, as on iOS: the scale carries the tile's px to this density's.
    val scale = density / ObjectGrainTiles.SCALE
    val area = size
    val lay: DrawScope.() -> Unit = {
        scale(scale, pivot = Offset.Zero) {
            drawRect(
                brush = grain.darkBrush,
                size = area / scale,
                alpha = ObjectGrainTiles.opacity(kind) * strength,
                colorFilter = ColorFilter.tint(grainInk(kind).dimmed(night), BlendMode.SrcIn),
                blendMode = if (ObjectGrainTiles.multiplies(kind)) BlendMode.Multiply else BlendMode.SrcOver,
            )
            grain.lightBrush?.let { light ->
                drawRect(
                    brush = light,
                    size = area / scale,
                    alpha = ObjectGrainTiles.lightOpacity(kind) * strength,
                    colorFilter = ColorFilter.tint(ObjectMaterials.KRAFT_LIGHT.dimmed(night), BlendMode.SrcIn),
                )
            }
        }
    }
    if (clip == null) lay() else clipPath(clip) { lay() }
}

/**
 * A material's grain laid over it: the kind's tile in its ink, tiled, at its opacity and blend, and kraft's lighter
 * hairs over that. Hidden from TalkBack; put it inside the material's shape, in the object's one layer. Draws nothing
 * when the tile could not be made. [strength] scales its opacity ([drawObjectGrain]).
 */
@Composable
fun ObjectGrainLayer(
    kind: ObjectGrain,
    night: Boolean,
    modifier: Modifier = Modifier,
    strength: Float = 1f,
) {
    val grain = rememberObjectGrain(kind)
    Box(
        modifier
            .clearAndSetSemantics { }
            .drawBehind { if (grain != null) drawObjectGrain(kind, grain, clip = null, night = night, strength = strength) },
    )
}
