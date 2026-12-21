package app.pbbls.android.features.path.objects.forms

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.LightScheme
import app.pbbls.android.core.designsystem.LocalSpineTokens
import app.pbbls.android.core.designsystem.SpineColors
import app.pbbls.android.core.designsystem.SpineTokens
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.SealGlyphPlacement
import app.pbbls.android.core.ui.render.stone.SealInkWeights
import app.pbbls.android.core.ui.render.stone.SealPrint
import app.pbbls.android.core.ui.render.stone.SealVariant
import app.pbbls.android.core.ui.render.stone.drawSeal
import app.pbbls.android.core.ui.render.stone.rememberSealPrint
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The pebble as an ink stamp cut to its silhouette: one stroke of ink on paper (port of iOS `PebbleInkStamp`). The
 * four signs: the shape is the stone's own outline (rough, soft, faceted), the colour its palette's ink, the symbol its
 * glyph carved by the recipe, and the side the recipe's ink weight (a solid relief for a luminous stone, a pale line
 * for a neutral one, a dense hatch for a dark one, as every stone print in the app). A [glyph] of null keeps the
 * silhouette, the colour and the side.
 *
 * It is `StoneSeal`'s print ([rememberSealPrint]) in a layer that is multiplied into what lies under it, so the
 * object's grain shows through the ink and a cut-out is white (what a multiply leaves). The wear is the postmark noise
 * laid over the ink in that white, as `DomainPostmark` lays paper-coloured speckles over its ink, never a `DstIn` cut
 * (HWUI refuses one inside an offscreen layer): the noise at the mark's size, a quarter of it at twice the size, turned
 * and mirrored by [PebbleMarkWear], and a gradient toward the side pressed less. The paper it is pressed on is whatever
 * lies under it: the multiply takes the ground from there, so the layer itself holds none of it.
 *
 * Its glyph is iOS's too: flat, 56 % of the outline's shorter side, centred, stroked at the carve whatever the stored
 * stroke width. Its lines are proportional to its [width] as iOS's: the carve (the glyph's and the rim's stroke) is 4.5 % of it, never
 * under a dp, and the hatch steps 5 % of it ([SealInkWeights]), so an opened object's stamp is as heavy as a Path one is.
 *
 * Hidden from TalkBack: the object reads the moment. Nothing animates; the print is drawn once into the object's layer.
 */
@Composable
fun PebbleInkStamp(
    valence: Valence,
    glyph: PebbleGlyph?,
    palette: EmotionPalette?,
    seed: Long,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val ink = rememberPebbleInk(valence, glyph, palette, seed)
    Spacer(
        modifier
            .size(PebbleMarkGeometry.frame(width, valence))
            .clearAndSetSemantics { }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val body = ink.body(w)
                val fade = ink.fade(w, h)
                val weights = SealInkWeights.forWidth(w, minCarve = 1.dp.toPx())
                val layer = multiplyPaint()
                val bounds = Rect(0f, 0f, w, h)
                onDrawBehind {
                    multiplied(bounds, layer) {
                        drawPebbleInk(ink, body, w, weights)
                        drawInkWear(ink, fade, w, h)
                    }
                }
            },
    )
}

/** The inks of a printed pebble are paper's (light scheme) in either scheme: the ink lies on a material that only dims. */
private val PAPER_INK_TOKENS = SpineTokens(SpineTypography, SpineColors.from(LightScheme, night = false))

/**
 * Everything a printed pebble draws, resolved once: the seal's print, the wear of this moment's mark and its noise.
 * Shared by the ink stamp and the postmark's centre.
 */
@Immutable
internal class PebbleInk(
    val seal: SealPrint,
    val wear: PebbleMarkWear,
    val noise: ImageBitmap,
) {
    /** The ink of the ring and the band: the stone's spot ink. */
    val spot: Color get() = seal.inks.spot

    /** The silhouette at [width] px, to bite the rim with. */
    fun body(width: Float): Path {
        val scale = width / seal.boxWidth
        return Path().apply {
            addPath(seal.outline)
            transform(Matrix().apply { scale(scale, scale) })
        }
    }

    /** The gradient of ink the light side loses, over a `width` × `height` mark. */
    fun fade(
        width: Float,
        height: Float,
    ): Brush = inkFade(wear, width, height)
}

/** The gradient of ink the side [wear] pressed less loses, over a `width` × `height` mark. */
internal fun inkFade(
    wear: PebbleMarkWear,
    width: Float,
    height: Float,
): Brush {
    val reach = max(width, height) / 2f
    val toward = Offset(cos(wear.light) * reach, sin(wear.light) * reach)
    val centre = Offset(width / 2f, height / 2f)
    return Brush.linearGradient(
        colors = listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = PebbleMarkGeometry.PRESSURE_LOSS)),
        start = centre - toward,
        end = centre + toward,
    )
}

/** The print for a pebble: the seal's, in paper's inks, cut-outs white for the multiply the mark is laid with. */
@Composable
internal fun rememberPebbleInk(
    valence: Valence,
    glyph: PebbleGlyph?,
    palette: EmotionPalette?,
    seed: Long,
): PebbleInk {
    lateinit var seal: SealPrint
    CompositionLocalProvider(LocalSpineTokens provides PAPER_INK_TOKENS) {
        seal =
            rememberSealPrint(
                valence,
                palette,
                glyph,
                knockout = Color.White,
                variant = SealVariant.PRINT,
                glyphPlacement = SealGlyphPlacement.OUTLINE_BOX,
            )
    }
    val wear = remember(seed) { PebbleMarkWear(seed) }
    val noise = remember(seed) { PebbleMarkNoise.image(seed) }
    return remember(seal, wear, noise) { PebbleInk(seal, wear, noise) }
}

/** A layer composited into what is under it by multiplying; made once, in a draw cache. */
internal fun multiplyPaint(): Paint = Paint().apply { blendMode = BlendMode.Multiply }

/** Draws [block] in a layer of [bounds] that is multiplied into the destination when it ends. */
internal inline fun DrawScope.multiplied(
    bounds: Rect,
    paint: Paint,
    block: DrawScope.() -> Unit,
) {
    drawIntoCanvas { it.saveLayer(bounds, paint) }
    block()
    drawIntoCanvas { it.restore() }
}

/** The bites a rubber stamp's rim takes: dashes of the unit, as iOS's, white over the ink. */
private val BITE_DASH = floatArrayOf(0.5f, 2.6f, 0.3f, 1.7f, 0.8f, 3.4f)
private const val BITE_WIDTH = 0.45f
private const val BITE_ALPHA = 0.75f
private const val BITE_PHASE = 2.1f

/**
 * Prints [ink] with its top-left at the origin, [width] px wide, its lines [weights] (proportional to the width, as
 * iOS's), then bites its rim: a rubber stamp's edge never prints whole. Call it inside [multiplied].
 */
internal fun DrawScope.drawPebbleInk(
    ink: PebbleInk,
    body: Path,
    width: Float,
    weights: SealInkWeights,
) {
    drawSeal(ink.seal, width, weights)
    val unit = weights.carve
    drawPath(
        path = body,
        color = Color.White.copy(alpha = BITE_ALPHA),
        style =
            Stroke(
                width = BITE_WIDTH * unit,
                cap = StrokeCap.Round,
                pathEffect =
                    PathEffect.dashPathEffect(
                        FloatArray(BITE_DASH.size) { BITE_DASH[it] * unit },
                        ink.wear.quadrant * BITE_PHASE * unit,
                    ),
            ),
    )
}

private const val BLOTCH_SCALE = 2
private const val BLOTCH_STRENGTH = 0.45f
private const val QUARTER_TURN = 90f

/**
 * The ink's texture, laid over it in white: the noise across a `width` × `height` mark (pits and a fine drift), a
 * quarter of it at twice the size and half the strength (wider blotches), turned and mirrored by the wear, and the
 * [fade] toward the side pressed less. Call it inside [multiplied], after the ink.
 */
internal fun DrawScope.drawInkWear(
    ink: PebbleInk,
    fade: Brush,
    width: Float,
    height: Float,
) = drawInkWear(ink.wear, ink.noise, fade, width, height)

/** [drawInkWear] for any ink: the [wear] and [noise] of a moment's mark, and the [fade] built for it by [inkFade]. */
internal fun DrawScope.drawInkWear(
    wear: PebbleMarkWear,
    noise: ImageBitmap,
    fade: Brush,
    width: Float,
    height: Float,
) {
    val reach = max(width, height) / 2f
    val centre = Offset(width / 2f, height / 2f)
    drawRect(brush = fade, topLeft = centre - Offset(reach, reach), size = Size(2 * reach, 2 * reach))
    withTransform({
        translate(centre.x, centre.y)
        rotate(QUARTER_TURN * wear.quarterTurns, Offset.Zero)
        if (wear.mirrored) scale(-1f, 1f, Offset.Zero)
    }) {
        val side = (2 * reach).toInt().coerceAtLeast(1)
        drawImage(noise, dstOffset = IntOffset(-side / 2, -side / 2), dstSize = IntSize(side, side))
        val blotch = BLOTCH_SCALE * side
        val dx = if (wear.quadrant % 2 == 0) -blotch / 4 else blotch / 4
        val dy = if (wear.quadrant < 2) -blotch / 4 else blotch / 4
        // Half strength: the doubled pits would read as flecks of snow, not wear.
        drawImage(
            noise,
            dstOffset = IntOffset(dx - blotch / 2, dy - blotch / 2),
            dstSize = IntSize(blotch, blotch),
            alpha = BLOTCH_STRENGTH,
        )
    }
}
