package app.pbbls.android.core.ui.render.stone

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.Affine
import app.pbbls.android.core.ui.render.wobble.SVGTurbulence
import app.pbbls.android.core.ui.render.wobble.WobbleParams
import app.pbbls.android.core.ui.render.wobble.WobblePathFlattener
import android.graphics.Path as AndroidPath

/**
 * `MINI` for the contents and the card index (20–30 dp); `PRINT` larger. `TINY` (under ~12 dp, #1207)
 * drops the glyph and keeps the engraving's hatch at a fixed on-screen spacing, so a small heavy stone
 * never fills in solid and reads as bright. `PIP` is the bare silhouette in the spot ink (deep when low).
 */
enum class SealVariant { MINI, PRINT, TINY, PIP }

/**
 * The seal's size presets (#1207): one width per stone size, so every surface prints the same stone
 * at the same size. [CONTENTS] is the contents row (20 / 24 / 27), [MILESTONE] the month's milestones,
 * [TINY] the garland, the dial and the tiles, [PIP] a flat silhouette in a key or a tile.
 */
enum class SealSize(
    private val small: Dp,
    private val medium: Dp,
    private val large: Dp,
    val variant: SealVariant,
) {
    CONTENTS(20.dp, 24.dp, 27.dp, SealVariant.MINI),
    MILESTONE(24.dp, 28.dp, 34.dp, SealVariant.MINI),
    TINY(8.5.dp, 10.dp, 11.5.dp, SealVariant.TINY),
    PIP(8.dp, 10.5.dp, 13.dp, SealVariant.PIP),
    ;

    fun width(group: ValenceSizeGroup): Dp =
        when (group) {
            ValenceSizeGroup.SMALL -> small
            ValenceSizeGroup.MEDIUM -> medium
            ValenceSizeGroup.LARGE -> large
        }
}

/**
 * The stone as a flat print (#1122, spec §The seal): wherever it is read
 * rather than pressed. A high moment prints in relief (solid ink, the glyph
 * cut back to the paper), an even one as an open line on a pale tint, a low
 * one engraved (hatched in the deeper ink). It prints in the pebble's spot ink,
 * `primary` on Paper and `secondary` at Night; [knockout] is what the glyph
 * is cut back to, the ground unless a card sets its stock. Drawn directly: it
 * is small and flat. The caller sets the width; the height follows the
 * silhouette. Decorative.
 */
@Composable
fun StoneSeal(
    valence: Valence,
    palette: EmotionPalette?,
    glyph: PebbleGlyph?,
    knockout: Color,
    modifier: Modifier = Modifier,
    variant: SealVariant = SealVariant.MINI,
) {
    val print = rememberSealPrint(valence, palette, glyph, knockout, variant)
    Canvas(modifier.aspectRatio(print.aspectRatio)) { drawSeal(print, size.width) }
}

/** The seal at a preset [size]: its width for the stone's size, and the preset's print. */
@Composable
fun StoneSeal(
    valence: Valence,
    palette: EmotionPalette?,
    glyph: PebbleGlyph?,
    knockout: Color,
    size: SealSize,
    modifier: Modifier = Modifier,
) = StoneSeal(valence, palette, glyph, knockout, modifier.width(size.width(valence.sizeGroup)), size.variant)

/**
 * Everything a seal needs to print, resolved once, so a `Canvas` that draws many stones (the month's
 * garland, the hours dial) calls [drawSeal] without composing a `StoneSeal` per stone.
 */
@Stable
class SealPrint internal constructor(
    internal val outline: Path,
    internal val polarity: ValencePolarity,
    internal val inks: SealInks,
    internal val knockout: Color,
    internal val glyphLines: List<SealGlyphLine>,
    internal val hatch: Path?,
    internal val size: ValenceSizeGroup,
    internal val canvasAffine: Affine,
    internal val variant: SealVariant,
    internal val boxWidth: Float,
    val aspectRatio: Float,
    /** Only the rim, on the knockout: the blank and dotted ink prints (#1307). */
    internal val rimOnly: Boolean = false,
    internal val dotted: Boolean = false,
)

@Composable
fun rememberSealPrint(
    valence: Valence,
    palette: EmotionPalette?,
    glyph: PebbleGlyph?,
    knockout: Color,
    variant: SealVariant = SealVariant.MINI,
    glyphPlacement: SealGlyphPlacement = SealGlyphPlacement.STONE,
): SealPrint {
    val colors = PebblesTheme.spine.colors
    val blank = palette == null
    val size = valence.sizeGroup
    val polarity = stonePolarity(valence.polarity, blank)
    // A moment with no emotion yet prints as a blank, uncarved river pebble; the small prints carry no glyph.
    val carved = if (blank || variant == SealVariant.TINY || variant == SealVariant.PIP) null else glyph
    val outline = rememberStoneOutline(size, polarity)
    val stone = remember(palette) { palette?.toStonePalette() ?: BLANK_STONE_PALETTE }
    val night = colors.isNight
    val inks =
        remember(stone, night, colors.ground, knockout) {
            val spot = StoneTones.spot(stone, night)
            val deep = StoneTones.deep(stone, colors.ground, night)
            SealInks(
                spot = spot,
                deep = deep,
                tint = StoneTones.mixOklab(spot, NEUTRAL_TINT, knockout),
                wash = StoneTones.mixOklab(deep, LOWLIGHT_WASH, knockout),
            )
        }
    val glyphLines =
        remember(carved, size, polarity, glyphPlacement) {
            carved
                ?.let {
                    when (glyphPlacement) {
                        SealGlyphPlacement.STONE -> sealGlyphLines(it, size, polarity)
                        SealGlyphPlacement.OUTLINE_BOX -> sealBoxGlyphLines(it, size)
                    }
                }.orEmpty()
        }
    val hatch = remember(size, polarity) { if (polarity == ValencePolarity.LOWLIGHT) hatchPath(size, HATCH_STEP.toFloat()) else null }
    val canvasAffine = remember(size, polarity) { StoneGeometry.canvasTransform(size, polarity) }
    val box = StoneGeometry.outlineBox(size)
    return remember(outline, polarity, inks, knockout, glyphLines, hatch, canvasAffine, variant) {
        SealPrint(outline.path, polarity, inks, knockout, glyphLines, hatch, size, canvasAffine, variant, box.width, box.width / box.height)
    }
}

/**
 * Where a seal's glyph sits. [STONE] is the slot of the seal's own engine canvas ([StoneGeometry.glyphZone], at the seal's stroke weights);
 * [OUTLINE_BOX] is iOS's ink stamp's: the strokes merged, 56 % of the outline box's shorter side, centred in it, stroked
 * at exactly the carve of [SealInkWeights]. Use it with those weights.
 */
enum class SealGlyphPlacement { STONE, OUTLINE_BOX }

/**
 * How an ink seal prints (#1307): the Spine's three prints, plus the board's blank rim (a moment,
 * a quiet month) and its dotted rim (a month still to come).
 */
enum class InkPrint(
    internal val polarity: ValencePolarity,
) {
    RELIEF(ValencePolarity.HIGHLIGHT),
    OPEN(ValencePolarity.NEUTRAL),
    ENGRAVED(ValencePolarity.LOWLIGHT),
    BLANK(ValencePolarity.NEUTRAL),
    DOTTED(ValencePolarity.NEUTRAL),
}

/** The print for a valence's polarity, in ink. */
val ValencePolarity.inkPrint: InkPrint
    get() =
        when (this) {
            ValencePolarity.HIGHLIGHT -> InkPrint.RELIEF
            ValencePolarity.NEUTRAL -> InkPrint.OPEN
            ValencePolarity.LOWLIGHT -> InkPrint.ENGRAVED
        }

/**
 * A seal in [ink] rather than an emotion's spot ink (#1307): the achievements' marks are ink
 * wherever no emotion colours them. It keeps the polarity, unlike a palette-less [rememberSealPrint]
 * (a blank moment), and carries no glyph. Draw it with [drawSeal].
 *
 * [outline] is the silhouette it is cut on and [print] how it is inked, apart, as iOS's
 * `FlatSeal(size:outline:print:)`: the board prints a solid seal on the neutral outline for the
 * six firsts' intensities, the domains and the year's counters. It defaults to the print's own.
 */
@Composable
fun rememberInkSealPrint(
    size: ValenceSizeGroup,
    print: InkPrint,
    ink: Color,
    knockout: Color,
    variant: SealVariant = SealVariant.MINI,
    outline: ValencePolarity = print.polarity,
): SealPrint {
    val polarity = print.polarity
    val body = rememberStoneOutline(size, outline)
    val inks =
        remember(ink, knockout) {
            SealInks(
                spot = ink,
                deep = ink,
                tint = StoneTones.mixOklab(ink, NEUTRAL_TINT, knockout),
                wash = StoneTones.mixOklab(ink, LOWLIGHT_WASH, knockout),
            )
        }
    val hatch = remember(size, polarity) { if (polarity == ValencePolarity.LOWLIGHT) hatchPath(size, HATCH_STEP.toFloat()) else null }
    // The hatch is cut in the seed canvas and placed on the outline it is clipped to.
    val canvasAffine = remember(size, outline) { StoneGeometry.canvasTransform(size, outline) }
    val box = StoneGeometry.outlineBox(size)
    return remember(body, polarity, inks, knockout, hatch, canvasAffine, variant, print) {
        SealPrint(
            body.path,
            polarity,
            inks,
            knockout,
            emptyList(),
            hatch,
            size,
            canvasAffine,
            variant,
            box.width,
            box.width / box.height,
            rimOnly = print == InkPrint.BLANK || print == InkPrint.DOTTED,
            dotted = print == InkPrint.DOTTED,
        )
    }
}

/**
 * Line weights proportional to the print's width, as iOS's ink stamp carves them (#1751): a stone printed on an object
 * is a picture that scales, so its glyph, rim and hatch scale with it, where the seal's own weights are a constant
 * number of dp (a small mark read at one size). [carve] is the glyph's and the rim's stroke in px, [hatchStep] the
 * distance between two hatch lines along the edge in px; both are drawn as iOS does (the rim a [carve] inside the
 * silhouette, the hatch [HATCH_LINE_SHARE] of its step thick). Pass it to [drawSeal]; without it a seal keeps its dp
 * weights.
 */
class SealInkWeights(
    val carve: Float,
    val hatchStep: Float,
) {
    companion object {
        /** The glyph's and the rim's share of the print's width. */
        const val CARVE_SHARE = 0.045f

        /** The hatch's step as a share of the print's width. */
        const val HATCH_STEP_SHARE = 0.05f

        /** A hatch line is this share of its step thick. */
        const val HATCH_LINE_SHARE = 0.5f

        /** The weights of a print [width] px wide, the carve never under [minCarve] px (iOS: one point). */
        fun forWidth(
            width: Float,
            minCarve: Float,
        ): SealInkWeights = SealInkWeights(carve = maxOf(minCarve, CARVE_SHARE * width), hatchStep = HATCH_STEP_SHARE * width)
    }
}

/**
 * Prints [print] at the origin, [width] px wide (the height follows its aspect ratio). Move it with `withTransform`.
 * With [weights] its lines follow the print's width and the three recipes are iOS's (a relief is the solid spot with the
 * glyph cut back, a line a pale tint under a rim and the glyph, an engraving a faint wash under a hatch with the glyph
 * haloed, no rim); without, the seal's own dp weights, for every existing caller.
 */
fun DrawScope.drawSeal(
    print: SealPrint,
    width: Float,
    weights: SealInkWeights? = null,
) {
    val pxPerUnit = width / print.boxWidth
    val body = print.outline
    val inks = print.inks
    val weight = WEIGHTS.getValue(print.variant)
    withTransform({ scale(pxPerUnit, pxPerUnit, Offset.Zero) }) {
        if (print.variant == SealVariant.PIP) {
            drawPath(body, if (print.polarity == ValencePolarity.LOWLIGHT) inks.deep else inks.spot)
            return@withTransform
        }
        if (print.rimOnly) {
            drawPath(body, print.knockout)
            val dash =
                if (print.dotted) {
                    PathEffect.dashPathEffect(floatArrayOf(DOT_ON.toPx() / pxPerUnit, DOT_OFF.toPx() / pxPerUnit))
                } else {
                    null
                }
            drawPath(body, inks.spot, style = Stroke(weight.rim.toPx() / pxPerUnit, pathEffect = dash))
            return@withTransform
        }
        if (weights != null) {
            drawWeighted(print, weights, pxPerUnit)
            return@withTransform
        }
        when (print.polarity) {
            ValencePolarity.HIGHLIGHT -> {
                drawPath(body, inks.spot)
                drawPath(body, inks.spot, style = Stroke(HIGHLIGHT_RIM.toPx() / pxPerUnit))
                drawGlyph(print.glyphLines, print.knockout, weight.glyph, pxPerUnit)
            }
            ValencePolarity.NEUTRAL -> {
                drawPath(body, inks.tint)
                drawGlyph(print.glyphLines, inks.spot, weight.glyph, pxPerUnit)
                drawPath(body, inks.spot, style = Stroke(weight.rim.toPx() / pxPerUnit))
            }
            ValencePolarity.LOWLIGHT -> {
                drawPath(body, inks.wash)
                val affine = print.canvasAffine
                // The tiny print keeps its hatch a fixed distance apart on screen (45°, so the step is √2 × the gap).
                val hatch =
                    if (print.variant == SealVariant.TINY) {
                        hatchPath(print.size, TINY_HATCH_GAP.toPx() * SQRT_2 / (pxPerUnit * affine.a))
                    } else {
                        print.hatch
                    }
                if (hatch != null) {
                    clipPath(body) {
                        withTransform({ transform(affine.toComposeMatrix()) }) {
                            drawPath(
                                hatch,
                                inks.deep,
                                alpha = HATCH_ALPHA,
                                style = Stroke(weight.hatch.takeOrElse { HATCH_STROKE }.toPx() / (pxPerUnit * affine.a)),
                            )
                        }
                    }
                }
                drawGlyph(print.glyphLines, print.knockout, weight.halo, pxPerUnit)
                drawGlyph(print.glyphLines, inks.deep, weight.glyph, pxPerUnit)
                drawPath(body, inks.deep, style = Stroke(weight.rim.toPx() / pxPerUnit))
            }
        }
    }
}

/** The recipes at [weights], inside the outline-unit transform (a stroke is its px over [pxPerUnit]). */
private fun DrawScope.drawWeighted(
    print: SealPrint,
    weights: SealInkWeights,
    pxPerUnit: Float,
) {
    val body = print.outline
    val inks = print.inks
    val carve = weights.carve
    when (print.polarity) {
        ValencePolarity.HIGHLIGHT -> {
            drawPath(body, inks.spot)
            drawGlyphPx(print.glyphLines, print.knockout, carve, pxPerUnit)
        }
        ValencePolarity.NEUTRAL -> {
            drawPath(body, inks.tint)
            // Twice the carve, clipped: a rim of one carve inside the silhouette, which stays exact.
            clipPath(body) { drawPath(body, inks.spot, style = Stroke(2 * carve / pxPerUnit)) }
            drawGlyphPx(print.glyphLines, inks.spot, carve, pxPerUnit)
        }
        ValencePolarity.LOWLIGHT -> {
            drawPath(body, inks.wash)
            val affine = print.canvasAffine
            val perUnit = pxPerUnit * affine.a
            if (weights.hatchStep > 0f) {
                clipPath(body) {
                    withTransform({ transform(affine.toComposeMatrix()) }) {
                        drawPath(
                            hatchPath(print.size, weights.hatchStep / perUnit),
                            inks.deep,
                            style = Stroke(SealInkWeights.HATCH_LINE_SHARE * weights.hatchStep / perUnit),
                        )
                    }
                }
            }
            // The ground's halo: the glyph's surround cut back to it, so it reads on the hatch.
            drawGlyphPx(print.glyphLines, print.knockout, HALO_CARVES * carve, pxPerUnit)
            drawGlyphPx(print.glyphLines, inks.deep, carve, pxPerUnit)
        }
    }
}

private const val HALO_CARVES = 2.4f

/** Line weights: the glyph, the glyph's knock-out halo, the rim. */
private class SealWeights(
    val glyph: Dp,
    val halo: Dp,
    val rim: Dp,
    // Unspecified, not HATCH_STROKE: WEIGHTS is initialised before the constants below it, so a
    // default read here would be 0 dp. Resolved where the hatch is drawn.
    val hatch: Dp = Dp.Unspecified,
)

private val WEIGHTS: Map<SealVariant, SealWeights> =
    mapOf(
        SealVariant.MINI to SealWeights(glyph = 1.dp, halo = 2.6.dp, rim = 1.1.dp),
        SealVariant.PRINT to SealWeights(glyph = 1.4.dp, halo = 3.6.dp, rim = 1.3.dp),
        SealVariant.TINY to SealWeights(glyph = 0.dp, halo = 0.dp, rim = 0.7.dp, hatch = 0.6.dp),
        SealVariant.PIP to SealWeights(glyph = 0.dp, halo = 0.dp, rim = 0.dp),
    )

internal class SealInks(
    val spot: Color,
    val deep: Color,
    val tint: Color,
    val wash: Color,
)

/** A glyph stroke's cut line in outline units, with its width relative to the engine's. */
internal class SealGlyphLine(
    val path: Path,
    val weightScale: Float,
)

private val HIGHLIGHT_RIM = 1.dp
private val HATCH_STROKE = 0.8.dp
private const val HATCH_ALPHA = 0.85f
private const val HATCH_STEP = 30
private const val HATCH_BLEED = 20
private const val NEUTRAL_TINT = 0.15f
private val TINY_HATCH_GAP = 2.4.dp
private const val SQRT_2 = 1.4142135f
private const val LOWLIGHT_WASH = 0.09f

// The board's `stroke-dasharray="1.6 1.7"`: the dotted rim of a month still to come (#1307).
private val DOT_ON = 1.6.dp
private val DOT_OFF = 1.7.dp

/** The engine draws strokes at this width; a thinner glyph stroke keeps its proportion. */
private const val ENGINE_STROKE_WIDTH = 6.0

/** The glyph's share of the outline box's shorter side in an ink stamp, as iOS's `PebbleMarkGeometry.glyphShare`. */
private const val BOX_GLYPH_SHARE = 0.56f

/**
 * Glyph units → outline units for an ink stamp (iOS `PebbleMarkGeometry.glyph`): a square of 0.56 × the outline box's
 * shorter side, centred in the box.
 */
internal fun sealBoxGlyphPlacement(
    size: ValenceSizeGroup,
    viewBoxSide: Float,
): Affine {
    val box = StoneGeometry.outlineBox(size)
    val side = BOX_GLYPH_SHARE * minOf(box.width, box.height)
    val scale = side / viewBoxSide
    return Affine(scale, 0f, 0f, scale, (box.width - side) / 2f, (box.height - side) / 2f)
}

/**
 * An ink stamp's glyph: each stroke as its own path as drawn, flat (iOS parses the strokes plain, with no hand-cut),
 * placed by [sealBoxGlyphPlacement]. The stored stroke width is ignored: every stroke prints at the carve, so
 * [SealGlyphLine.weightScale] is 1.
 */
internal fun sealBoxGlyphLines(
    glyph: PebbleGlyph,
    size: ValenceSizeGroup,
): List<SealGlyphLine> {
    val place = sealBoxGlyphPlacement(size, StoneGeometry.glyphSide(glyph.viewBox))
    return glyph.strokes.mapNotNull { stroke ->
        val parsed =
            try {
                PathParser().parsePathString(stroke.d).toPath()
            } catch (e: IllegalArgumentException) {
                logFailure("objects", "A glyph stroke would not parse; the ink stamp skips it", e, Log.WARN)
                return@mapNotNull null
            }
        SealGlyphLine(parsed.transformed(place), weightScale = 1f)
    }
}

internal fun sealGlyphLines(
    glyph: PebbleGlyph,
    size: ValenceSizeGroup,
    polarity: ValencePolarity,
): List<SealGlyphLine> {
    val side = StoneGeometry.glyphSide(glyph.viewBox)
    val place =
        StoneGeometry
            .carveTransform(size, polarity)
            .concat(StoneGeometry.glyphTransform(size, polarity, side))
    return glyph.strokes.mapNotNull { stroke ->
        glyphLine(stroke.d, side)?.let { line ->
            SealGlyphLine(
                path = line.asComposePath().transformed(place),
                weightScale = (stroke.width / ENGINE_STROKE_WIDTH).toFloat(),
            )
        }
    }
}

/** The petroglyph wobble's one noise field, the static look's seed (as `WobbleRenderer`). */
private val wobbleNoise by lazy { SVGTurbulence(WobbleParams.SEED) }

/**
 * A glyph stroke hand-cut as the web's `wobbleGlyphLine`: flattened in its
 * own box and every point displaced by the canonical noise. The straight
 * path stands in when the displacement has nothing to work on.
 */
private fun glyphLine(
    d: String,
    side: Float,
): AndroidPath? {
    val nodes =
        try {
            PathParser().parsePathString(d).toNodes()
        } catch (e: IllegalArgumentException) {
            return null
        }
    val params = WobbleParams.scaled(side.toDouble(), side.toDouble())
    val polylines = WobblePathFlattener.flatten(nodes, params.flattenStep)
    if (polylines.isEmpty()) return pathOf(d)
    val path = AndroidPath()
    polylines.forEach { polyline ->
        val points = polyline.points.map { params.displace(it, wobbleNoise) }
        points.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(p.x.toFloat(), p.y.toFloat()) else path.lineTo(p.x.toFloat(), p.y.toFloat())
        }
        // A single tap is a dot: a zero-length segment the round cap fills.
        if (points.size == 1) path.lineTo(points[0].x.toFloat(), points[0].y.toFloat())
        if (polyline.isClosed) path.close()
    }
    return path
}

/** A malformed `d` is a data condition: the stroke is skipped, the seal still prints. */
private fun pathOf(d: String): AndroidPath? =
    try {
        PathParser().parsePathString(d).toPath().asAndroidPath()
    } catch (e: IllegalArgumentException) {
        null
    }

/** 45° hatching across the canvas, [step] units apart (30 for the web's `StoneSprite.hatch`): the engraved seal's shading. */
private fun hatchPath(
    size: ValenceSizeGroup,
    step: Float,
): Path {
    val canvas = StoneGeometry.SEED_CANVAS.getValue(size)
    val w = canvas.width.toInt()
    val h = canvas.height.toInt()
    return Path().apply {
        var x = -(h + HATCH_BLEED).toFloat()
        while (x <= w) {
            moveTo(x, -HATCH_BLEED.toFloat())
            lineTo(x + h + 2 * HATCH_BLEED, (h + HATCH_BLEED).toFloat())
            x += step
        }
    }
}

/** Inside the outline-unit transform: strokes at a constant on-screen [weight], round caps and joins. */
private fun DrawScope.drawGlyph(
    lines: List<SealGlyphLine>,
    color: Color,
    weight: Dp,
    pxPerUnit: Float,
) = drawGlyphPx(lines, color, weight.toPx(), pxPerUnit)

/** As [drawGlyph], the weight in px. */
private fun DrawScope.drawGlyphPx(
    lines: List<SealGlyphLine>,
    color: Color,
    weightPx: Float,
    pxPerUnit: Float,
) {
    if (lines.isEmpty()) return
    lines.forEach { line ->
        drawPath(
            line.path,
            color,
            style =
                Stroke(
                    width = weightPx * line.weightScale / pxPerUnit,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
        )
    }
}
