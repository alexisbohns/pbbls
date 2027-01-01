package app.pbbls.android.features.path.card.block

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.core.designsystem.objects.WaxPalette
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.features.path.card.block.logic.WaxSealGeometry
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.blurFor
import app.pbbls.android.features.path.objects.forms.drawSoftShadow

private const val TAG = "pebble-block"
private const val MAX_KEPT = 48
private const val LOAD_FACTOR = 0.75f

/**
 * The wax seals as images, rendered once per (domain, glyph, side) and kept, so the block never redraws a seal's
 * lighting (port of iOS `WaxSealImage`). A failed render is remembered as null and logged once. Safe from any thread:
 * one lock covers the cache and the render, so a seal is never drawn twice.
 */
internal object WaxSealImages {
    /** The glyph is in the key: a seal drawn before the domains load has none, and must not stand in for the one after. */
    private data class Key(
        val domainId: String,
        val strokes: List<GlyphStroke>?,
        val viewBox: String?,
        val sidePx: Int,
    )

    /** Least recently asked first, so the eldest is the one dropped. */
    private val cache =
        object : LinkedHashMap<Key, ImageBitmap?>(MAX_KEPT, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, ImageBitmap?>): Boolean = size > MAX_KEPT
        }

    /** How many seals were rendered, for tests. */
    @get:Synchronized
    var renders = 0
        private set

    @Synchronized
    fun image(
        domainId: String,
        strokes: List<GlyphStroke>?,
        viewBox: String?,
        sidePx: Int,
    ): ImageBitmap? {
        val key = Key(domainId, strokes, viewBox, sidePx)
        if (cache.containsKey(key)) return cache[key]
        renders += 1
        val image =
            runCatchingCancellable { render(key) }
                .onFailure { Log.e(TAG, "A wax seal could not be rendered; the domain shows without its seal", it) }
                .getOrNull()
        cache[key] = image
        return image
    }

    /** Empties the cache, for tests. */
    @Synchronized
    fun forget() = cache.clear()

    private fun render(key: Key): ImageBitmap {
        val bitmap = ImageBitmap(key.sidePx, key.sidePx)
        val side = key.sidePx.toFloat()
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(side, side)) {
            drawWaxSeal(UuidHash.fnv1a(key.domainId), pressedLines(key.strokes, key.viewBox))
        }
        return bitmap
    }
}

/** The points iOS's seal is drawn in: every measure below is in them, times `side / SEAL_POINTS` pixels. */
private const val SEAL_POINTS = 33f

/** The wax's margin inside its image, where its shadow falls. */
private const val WAX_INSET = 1f
private const val RIM_WIDTH = 1.5f

/** The light's offset on the pressed lines. */
private const val PRESS = 0.6f

/** The face's radius, the fillet's and the glyph's side, as shares of the seal. */
private const val FACE_SHARE = 0.34f
private const val FILLET_SHARE = 0.29f
private const val GLYPH_SHARE = 0.5f

/** The wax's shadow on the pulp. SwiftUI's shadow radius is its σ. */
private const val CAST_OPACITY = 0.45f
private const val CAST_SIGMA = 0.8f
private const val CAST_X = 0.4f
private const val CAST_Y = 0.7f

private const val SHEEN_OPACITY = 0.4f
private const val SHEEN_X_SHARE = 0.3f
private const val SHEEN_Y_SHARE = 0.24f
private const val SHEEN_RADIUS_SHARE = 0.32f

private const val WALL_WIDTH = 1.2f
private const val WALL_SIGMA = 0.5f
private const val WALL_OPACITY = 0.9f

private const val FILLET_WIDTH = 0.4f
private const val FILLET_LIT_OPACITY = 0.7f
private const val FILLET_SHADE_OPACITY = 0.8f

private const val MIN_GLYPH_STROKE = 1f

/** One stroke of a domain's glyph, parsed, in the glyph's own square of side [PressedGlyph.side]. */
private class PressedLine(
    val path: Path,
    val width: Float,
)

private class PressedGlyph(
    val lines: List<PressedLine>,
    val side: Float,
)

/** The strokes that parse, or an empty glyph: one that will not is left out of the seal, which is still poured. */
private fun pressedLines(
    strokes: List<GlyphStroke>?,
    viewBox: String?,
): PressedGlyph {
    val lines =
        strokes.orEmpty().mapNotNull { stroke ->
            runCatchingCancellable { PathParser().parsePathString(stroke.d).toPath() }
                .onFailure { logFailure(TAG, "A domain glyph stroke would not parse; its seal skips it", it, Log.WARN) }
                .getOrNull()
                ?.let { PressedLine(it, stroke.width.toFloat()) }
        }
    return PressedGlyph(lines, StoneGeometry.glyphSide(viewBox.orEmpty()))
}

/**
 * One domain's seal filling this square scope (port of iOS `WaxSealArt`): burnt-sienna wax poured with its own edge, a
 * rim raised by the press, a flat face ringed by the seal's fillet, and the glyph pressed into it, lit softly from the
 * top left corner.
 */
private fun DrawScope.drawWaxSeal(
    seed: Long,
    glyph: PressedGlyph,
) {
    val side = size.minDimension
    val unit = side / SEAL_POINTS
    val wax = Rect(Offset.Zero, size).deflate(WAX_INSET * unit)
    val outline = WaxSealGeometry.outline(seed, wax)
    val sienna = ObjectMaterials.hex(WaxPalette.SIENNA)
    val rim = ObjectMaterials.hex(WaxPalette.RIM)
    val deep = ObjectMaterials.hex(WaxPalette.DEEP)
    val sheen = ObjectMaterials.hex(WaxPalette.SHEEN)

    // The wax and its cast shadow on the pulp under it.
    drawSoftShadow(
        SoftShadow(
            path = outline,
            color = ObjectMaterials.hex(WaxPalette.CAST, CAST_OPACITY),
            sigma = CAST_SIGMA * unit,
            dx = CAST_X * unit,
            dy = CAST_Y * unit,
        ),
    )
    drawPath(outline, Brush.linearGradient(listOf(rim, sienna, deep), wax.topLeft, wax.bottomRight))
    // The rim: its lit side lighter, its shadow side deeper.
    drawPath(
        path = outline,
        brush =
            Brush.linearGradient(
                0f to rim,
                0.5f to sienna.copy(alpha = 0f),
                1f to deep,
                start = wax.topLeft,
                end = wax.bottomRight,
            ),
        style = Stroke(RIM_WIDTH * 2 * unit),
    )
    // A soft sheen on the rim's lit shoulder.
    drawPath(
        outline,
        Brush.radialGradient(
            listOf(sheen.copy(alpha = SHEEN_OPACITY), sheen.copy(alpha = 0f)),
            center = wax.topLeft + Offset(SHEEN_X_SHARE * side, SHEEN_Y_SHARE * side),
            radius = SHEEN_RADIUS_SHARE * side,
        ),
    )

    // The flat face, pressed below the rim: its wall shaded on the lit side, catching the light on the far one.
    val faceRadius = FACE_SHARE * side
    drawCircle(sienna, faceRadius)
    drawSoftRing(
        shader =
            LinearGradientShader(
                from = wax.topLeft,
                to = wax.bottomRight,
                colors = listOf(deep.copy(alpha = WALL_OPACITY), sienna.copy(alpha = 0f), rim.copy(alpha = WALL_OPACITY)),
            ),
        radius = faceRadius,
        width = WALL_WIDTH * unit,
        sigma = WALL_SIGMA * unit,
    )
    // The fillet, one fine line pressed in like the glyph.
    val press = PRESS * unit
    val half = Offset(press / 2, press / 2)
    val fillet = Stroke(FILLET_WIDTH * unit)
    drawCircle(rim.copy(alpha = FILLET_LIT_OPACITY), FILLET_SHARE * side, center - half, style = fillet)
    drawCircle(deep.copy(alpha = FILLET_SHADE_OPACITY), FILLET_SHARE * side, center + half, style = fillet)

    drawPressedGlyph(glyph, side = GLYPH_SHARE * side, press = press, unit = unit, lit = rim, shade = deep)
}

/** A ring of [radius] about the centre, its stroke softened by a blur of [sigma] pixels. */
private fun DrawScope.drawSoftRing(
    shader: Shader,
    radius: Float,
    width: Float,
    sigma: Float,
) {
    val paint =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = width
            maskFilter = blurFor(sigma)
        }
    drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, radius, paint) }
}

/** The glyph, [side] px square in the middle, pressed: a lit copy up and left, a shaded one down and right. */
private fun DrawScope.drawPressedGlyph(
    glyph: PressedGlyph,
    side: Float,
    press: Float,
    unit: Float,
    lit: Color,
    shade: Color,
) {
    val scale = side / glyph.side
    val origin = center - Offset(side / 2, side / 2)
    for ((offset, ink) in listOf(-press to lit, press to shade)) {
        for (line in glyph.lines) {
            withTransform({
                translate(origin.x + offset, origin.y + offset)
                scale(scale, scale, Offset.Zero)
            }) {
                drawPath(
                    path = line.path,
                    color = ink,
                    style =
                        Stroke(
                            width = maxOf(line.width * scale, MIN_GLYPH_STROKE * unit) / scale,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
            }
        }
    }
}
