package app.pbbls.android.core.ui.render.stone

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.StoneMotion.Dip
import app.pbbls.android.core.ui.render.stone.StoneMotion.Rings
import app.pbbls.android.core.ui.render.stone.StoneMotion.Spark
import app.pbbls.android.core.ui.render.stone.StoneMotion.Sweep
import app.pbbls.android.core.ui.stones.MomentStone
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One stone's press, as the web's `useStonePress` plays it (#1122, spec §Press,
 * ripple, glint): the dip of the stone layer, the swell of the rings, the
 * sheen, sweep and spark of the glint. Each element is one progress
 * `Animatable` eased over its whole run — WAAPI's `element.animate(keyframes,
 * { duration, delay, easing })` eases the iteration, not each segment — and
 * the keyframe tables in [StoneMotion] map that progress to what the layers
 * read ([dipScale], [ringsScale], [sparkScale], [sparkRotation], [sparkAlpha]).
 * Every value rests where a still stone draws nothing — scale 1, alpha 0, the
 * sweep parked — and every animation is finite. The ripple is the caller's:
 * it mounts `StoneRipple` while [rippleToken] is set and hands the token back
 * through [rippleDone].
 */
@Stable
class StonePressState internal constructor(
    stillTouched: Boolean,
) {
    constructor() : this(stillTouched = false)

    val dipProgress = Animatable(0f)
    val ringsProgress = Animatable(0f)
    val sparkProgress = Animatable(0f)
    val sheen = Animatable(if (stillTouched) STILL_SHEEN else 0f)

    /** 0 parked off the stone, 1 travelled the glint's `travel`. */
    val sweep = Animatable(0f)

    val dipScale: Float
        get() = StoneMotion.piecewise(dipProgress.value, Dip.SCALE_FRAMES)

    val ringsScale: Float
        get() = StoneMotion.piecewise(ringsProgress.value, Rings.SCALE_FRAMES)

    val sparkScale: Float
        get() = StoneMotion.piecewise(sparkProgress.value, Spark.SCALE_FRAMES)

    val sparkRotation: Float
        get() = StoneMotion.piecewise(sparkProgress.value, Spark.ROTATION_FRAMES)

    val sparkAlpha: Float
        get() = StoneMotion.piecewise(sparkProgress.value, Spark.ALPHA_FRAMES)

    /** A press under reduced motion: the rings darken and a still sheen holds. */
    var touchedStill by mutableStateOf(stillTouched)
        private set

    /** Which still touch owns the hold: a second press extends it rather than cutting it. */
    private var stillGeneration = 0

    /** The live ripple, if any; a new press replaces it. */
    var rippleToken by mutableStateOf<Long?>(null)
        private set

    val isPressing: Boolean
        get() =
            dipProgress.isRunning ||
                ringsProgress.isRunning ||
                sparkProgress.isRunning ||
                sheen.isRunning ||
                sweep.isRunning

    /**
     * Plays the press. A second press while one runs restarts each element
     * (an `Animatable` cancels its previous `animateTo`). Under [reduceMotion]
     * nothing moves: the rings darken and the sheen holds, with no ripple.
     */
    suspend fun press(reduceMotion: Boolean) {
        if (reduceMotion) {
            pressStill()
            return
        }
        rippleToken = System.nanoTime()
        coroutineScope {
            launch { dipProgress.run(Dip.DURATION, Dip.EASING) }
            launch {
                delay(Rings.DELAY.toLong())
                ringsProgress.run(Rings.DURATION, Rings.EASING)
            }
            launch {
                delay(Sweep.DELAY.toLong())
                sweep.run(Sweep.DURATION, Sweep.EASING)
                sweep.snapTo(0f)
            }
            launch {
                delay(Spark.DELAY.toLong())
                sparkProgress.run(Spark.DURATION, Spark.EASING)
            }
        }
    }

    private suspend fun pressStill() {
        val mine = ++stillGeneration
        touchedStill = true
        sheen.snapTo(STILL_SHEEN)
        try {
            delay(StoneMotion.STILL_TOUCH_MS)
        } finally {
            if (mine == stillGeneration) touchedStill = false
        }
        if (mine == stillGeneration) sheen.snapTo(0f)
    }

    /** The ripple for [token] has finished; a newer token stays. */
    fun rippleDone(token: Long) {
        if (rippleToken == token) rippleToken = null
    }

    companion object {
        /** The sheen at its own opacity (`StoneRecipes.glint(size).sheen.opacity`, the same for every size). */
        private val STILL_SHEEN: Float = StoneRecipes.glint(ValenceSizeGroup.MEDIUM).sheen.opacity

        /** A stone held under reduced motion, for previews: the rings dark, the sheen still. */
        internal fun stillTouched(): StonePressState = StonePressState(stillTouched = true)

        /** One WAAPI iteration: from 0, eased over the whole [duration] to 1. */
        private suspend fun Animatable<Float, AnimationVector1D>.run(
            duration: Int,
            easing: Easing,
        ) {
            snapTo(0f)
            animateTo(1f, tween(duration, easing = easing))
        }
    }
}

@Composable
fun rememberStonePressState(): StonePressState = remember { StonePressState() }

/**
 * The pressable stone on the margin line (#1122, spec §The lit stone in
 * Compose): the rings and halo, the pebble's stone ([MomentStone]), and the
 * live glint, three layers over one box so a press can dip the stone and swell
 * the rings without redrawing it. Nothing animates on its own. Decorative: the
 * caller's hit box carries the label and the click.
 *
 * A null [pebbleId] is a moment that is not a pebble yet: a blank stone on a
 * neutral outline, whatever its valence. A null [families] is a pebble whose
 * emotions are not loaded: its grey silhouette. [width] defaults to the phone
 * width for the stone's size; its longest side has to be a whole dp
 * (`StoneGeometry.widthFor`), or its picture is stretched. The rings and halo
 * scale with the box, their strokes stay hairlines. A stone at another [width]
 * mounts its `StoneRipple` at the same width. The stone's shadow falls past
 * the box: no parent may clip it.
 */
@Composable
fun LitStone(
    valence: Valence,
    pebbleId: String?,
    families: List<String>?,
    glyph: PebbleGlyph?,
    press: StonePressState,
    modifier: Modifier = Modifier,
    width: Dp = StoneGeometry.STONE_WIDTH_DP.getValue(valence.sizeGroup).dp,
    /**
     * The halo's and the rings' strength as one group, 0…1: the Spine's 1, a month's milestone 0.45 (#1242 / iOS D16).
     * A caller that mounts a `StoneRipple` beside a quieter stone dims it by the same strength.
     */
    rings: Float = 1f,
) {
    val colors = PebblesTheme.spine.colors
    val size = valence.sizeGroup
    val polarity = stonePolarity(valence.polarity, blank = pebbleId == null)
    val outline = rememberStoneOutline(size, polarity)

    Box(modifier.stoneBox(size, width)) {
        StoneRings(
            outline = outline,
            size = size,
            polarity = polarity,
            color = if (press.touchedStill) colors.ink2 else colors.ring,
            halo = colors.halo,
            scale = { press.ringsScale },
            strength = rings,
            modifier = Modifier.fillMaxSize(),
        )
        MomentStone(
            valence = valence,
            pebbleId = pebbleId,
            families = families,
            glyph = glyph,
            width = width,
            scale = { press.dipScale },
        )
        StoneGlint(
            outline = outline,
            size = size,
            polarity = polarity,
            press = press,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * The halo filled and the rings stroked: the flat outline scaled about its
 * centroid by the ring matrices, in a layer of its own so the swell leaves the
 * stone bitmap alone. Unclipped: the halo is wider than the box.
 */
@Composable
private fun StoneRings(
    outline: StoneOutline,
    size: ValenceSizeGroup,
    polarity: ValencePolarity,
    color: Color,
    halo: Color,
    scale: () -> Float,
    strength: Float,
    modifier: Modifier,
) {
    val paths =
        remember(outline, size, polarity) {
            val geometry = StoneGeometry.ringGeometry(size, polarity, outline.d)
            RingPaths(
                rings = geometry.rings.map { outline.path.transformed(it) },
                halo = outline.path.transformed(geometry.halo),
            )
        }
    val box = StoneGeometry.outlineBox(size)
    Canvas(
        modifier.graphicsLayer {
            scaleX = scale()
            scaleY = scale()
            alpha = strength
            // The halo and rings draw past the box; an offscreen layer (alpha < 1) would clip them to it.
            // ModulateAlpha applies the alpha per draw: iOS fades the group, and the two differ only where
            // a ring crosses the halo, negligibly. Do not restore an offscreen layer.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    ) {
        val pxPerUnit = this.size.width / box.width
        val stroke = Stroke(width = RING_STROKE.toPx() / pxPerUnit)
        withTransform({ scale(pxPerUnit, pxPerUnit, Offset.Zero) }) {
            drawPath(paths.halo, halo)
            paths.rings.forEach { drawPath(it, color, style = stroke) }
        }
    }
}

private class RingPaths(
    val rings: List<Path>,
    val halo: Path,
)

/** The live glint of a press: see [drawStoneGlint]. */
@Composable
private fun StoneGlint(
    outline: StoneOutline,
    size: ValenceSizeGroup,
    polarity: ValencePolarity,
    press: StonePressState,
    modifier: Modifier,
) {
    val art = rememberGlintArt(size, polarity)
    val box = StoneGeometry.outlineBox(size)
    Canvas(modifier.alpha(StoneTones.glintStrength(polarity))) {
        if (!press.isPressing && !press.touchedStill) return@Canvas
        drawStoneGlint(
            outline = outline,
            art = art,
            pxPerUnit = this.size.width / box.width,
            sheenAlpha = press.sheen.value,
            sweepAt = press.sweep.value,
            sparkAlpha = press.sparkAlpha,
            sparkScale = press.sparkScale,
            sparkRotation = press.sparkRotation,
        )
    }
}

/** What one stone's glint is drawn with, whatever its light does. */
internal class GlintArt(
    val glint: GlintGeometry,
    val canvas: Matrix,
    val spark: Path,
    val sheenBrush: Brush,
    val sweepBrush: Brush,
)

@Composable
internal fun rememberGlintArt(
    size: ValenceSizeGroup,
    polarity: ValencePolarity,
): GlintArt =
    remember(size, polarity) {
        val glint = StoneRecipes.glint(size)
        GlintArt(
            glint = glint,
            canvas = StoneGeometry.canvasTransform(size, polarity).toComposeMatrix(),
            spark =
                try {
                    PathParser().parsePathString(glint.spark).toPath()
                } catch (e: IllegalArgumentException) {
                    Path()
                },
            sheenBrush =
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = SHEEN_PEAK),
                    1f to Color.White.copy(alpha = 0f),
                    center = Offset.Zero,
                    radius = glint.sheen.rx,
                ),
            sweepBrush =
                Brush.horizontalGradient(
                    0f to Color.White.copy(alpha = 0f),
                    0.5f to Color.White.copy(alpha = SWEEP_PEAK),
                    1f to Color.White.copy(alpha = 0f),
                    startX = glint.sweep.x,
                    endX = glint.sweep.x + glint.sweep.width,
                ),
        )
    }

/**
 * The glint, clipped to the body: a sheen ellipse, a sweep band crossing from the light, a four-point spark. Each rests
 * invisible, at 0. The caller gives it the polarity's strength.
 */
internal fun DrawScope.drawStoneGlint(
    outline: StoneOutline,
    art: GlintArt,
    pxPerUnit: Float,
    sheenAlpha: Float,
    sweepAt: Float,
    sparkAlpha: Float,
    sparkScale: Float,
    sparkRotation: Float,
    strength: Float = 1f,
) {
    val glint = art.glint
    withTransform({ scale(pxPerUnit, pxPerUnit, Offset.Zero) }) {
        clipPath(outline.path) {
            withTransform({ transform(art.canvas) }) {
                if (sheenAlpha > 0f) {
                    val sheen = glint.sheen
                    withTransform({
                        rotate(sheen.rotate, Offset(sheen.cx, sheen.cy))
                        translate(sheen.cx, sheen.cy)
                        scale(1f, sheen.ry / sheen.rx, Offset.Zero)
                    }) {
                        drawCircle(art.sheenBrush, radius = sheen.rx, center = Offset.Zero, alpha = sheenAlpha * strength)
                    }
                }
                if (sweepAt > 0f) {
                    val sweep = glint.sweep
                    withTransform({
                        rotate(sweep.rotate, Offset(sweep.cx, sweep.cy))
                        translate(sweepAt * glint.travel, 0f)
                    }) {
                        drawRect(
                            art.sweepBrush,
                            topLeft = Offset(sweep.x, sweep.y),
                            size = Size(sweep.width, sweep.height),
                            alpha = strength,
                        )
                    }
                }
                if (sparkAlpha > 0f && sparkScale > 0f) {
                    val centre = art.spark.getBounds().center
                    withTransform({
                        rotate(sparkRotation, centre)
                        scale(sparkScale, sparkScale, centre)
                    }) {
                        drawPath(art.spark, Color.White, alpha = sparkAlpha * strength)
                    }
                }
            }
        }
    }
}

private val RING_STROKE = 1.dp

/** The web's glint paints: `StoneSprite`'s sheen and sweep gradient stops. */
private const val SHEEN_PEAK = 0.75f
private const val SWEEP_PEAK = 0.72f
