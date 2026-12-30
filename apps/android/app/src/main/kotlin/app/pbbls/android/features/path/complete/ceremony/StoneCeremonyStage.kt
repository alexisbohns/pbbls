package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.drawStoneGlint
import app.pbbls.android.core.ui.render.stone.drawStoneLiftShadow
import app.pbbls.android.core.ui.render.stone.drawStoneWave
import app.pbbls.android.core.ui.render.stone.rememberGlintArt
import app.pbbls.android.core.ui.render.stone.rememberStoneOutline
import app.pbbls.android.core.ui.stones.MomentStone
import app.pbbls.android.core.ui.stones.OpenedStone

/** Where the ceremony's two landmarks are: the hero's place at the pause, and the day the stone lands on. */
@Stable
internal class StoneCeremonyPlaces {
    var stage: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    var centre: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    var cell: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    /** In the stage's own space; null until it is laid out. */
    val centreRect: Rect? get() = rectOf(centre)
    val cellRect: Rect? get() = rectOf(cell) ?: centreRect

    private fun rectOf(place: LayoutCoordinates?): Rect? {
        val stage = stage?.takeIf { it.isAttached } ?: return null
        return place?.takeIf { it.isAttached }?.let { stage.localBoundingBoxOf(it, clipBounds = false) }
    }
}

/** A birth's image is this many stones wide: a breath and a shadow reach further than the picture's. */
private const val BIRTH_EXTENT = 1.9f

/** Under a birth the hero's picture is there but not seen, so that it takes its place without a gap. */
private const val HIDDEN = 0.01f

/**
 * The stone reveal ceremony's stone (#1692), drawn over the success step: bottom to top, the hero's waves, the lift shadow,
 * the stone, its birth, its glint, the landing waves. It takes no touch, but for the birth's double tap, and is silent.
 *
 * Every resting stone is a picture drawn for its own size; one is scaled only in flight. The frame is read when things are
 * drawn: nothing is composed for it.
 */
@Composable
internal fun StoneCeremonyStage(
    state: StoneCeremonyState,
    stone: SuccessStone,
    places: StoneCeremonyPlaces,
    /** At the pause, the hero's light leans with the phone. */
    followsPhone: Boolean,
    modifier: Modifier = Modifier,
) {
    val size = stone.size
    val polarity = stone.valence.polarity
    val outline = rememberStoneOutline(size, polarity)
    val centroid =
        remember(outline, size, polarity) {
            StoneGeometry.ringGeometry(size, polarity, outline.d).frame.let { Offset(it.cx, it.cy) }
        }
    val glint = rememberGlintArt(size, polarity)
    val ripple = PebblesTheme.spine.colors.ripple
    val night = PebblesTheme.spine.colors.isNight
    val hero = StoneCeremonyLayout.heroSize(size)
    val landing = StoneCeremonyLayout.landingSize(size)
    val unitsWide = StoneGeometry.outlineBox(size).width

    /** The stone's box at this frame. */
    fun rect(frame: StoneCeremonyFrame): Rect? {
        val from = places.centreRect ?: return null
        val to = places.cellRect ?: return null
        return StoneCeremonyLayout.flightRect(from, to, frame.flight)
    }

    fun DrawScope.waves(
        frame: StoneCeremonyFrame,
        at: Rect,
    ) = translate(at.left, at.top) {
        val pxPerUnit = at.width / unitsWide
        frame.waves.filter { it.alpha > 0f }.forEach {
            drawStoneWave(outline, centroid * pxPerUnit, ripple, it.scale, it.alpha * frame.stoneOpacity, pxPerUnit)
        }
    }

    Box(modifier.clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) {
            val frame = state.frame
            val at = rect(frame) ?: return@Canvas
            // They reach for the screen's edges: trimmed to the stage. Once the flight has begun the waves are the landing's.
            if (frame.flight == 0f) clipRect { waves(frame, at) }
            held(at, frame.stoneScale) {
                drawStoneLiftShadow(outline, size, night, frame.lift, frame.stoneOpacity, at.width / unitsWide)
            }
        }
        // Both pictures are there from the first frame: it only scales and fades them.
        Held(hero, state, ::rect, opacity = { if (state.birth.isShowing) HIDDEN else StoneCeremonyLayout.heroOpacity(it.flight) }) {
            if (followsPhone && state.phase == StoneCeremonyPhase.Paused) {
                OpenedStone(stone.valence, stone.pebbleId, stone.families, stone.glyph, hero.width)
            } else {
                MomentStone(stone.valence, stone.pebbleId, stone.families, stone.glyph, hero.width)
            }
        }
        Held(landing, state, ::rect, opacity = { StoneCeremonyLayout.flightCrossfade(it.flight) }) {
            MomentStone(stone.valence, stone.pebbleId, stone.families, stone.glyph, landing.width)
        }
        Canvas(Modifier.fillMaxSize()) {
            val frame = state.frame
            val at = rect(frame) ?: return@Canvas
            state.birth.image?.let { image ->
                val side = maxOf(at.width, at.height) * BIRTH_EXTENT * frame.stoneScale
                drawImage(
                    image = image,
                    dstOffset = (at.center - Offset(side / 2, side / 2)).round(),
                    dstSize = IntSize(side.toInt(), side.toInt()),
                    alpha = frame.stoneOpacity * state.birth.opacity,
                )
            }
            if (frame.flight >= 1f && frame.stoneOpacity > 0f) {
                held(at, frame.stoneScale) {
                    drawStoneGlint(
                        outline = outline,
                        art = glint,
                        pxPerUnit = at.width / unitsWide,
                        sheenAlpha = 0f,
                        sweepAt = frame.sweep ?: 0f,
                        sparkAlpha = frame.sparkAlpha,
                        sparkScale = frame.sparkScale,
                        sparkRotation = frame.sparkRotation,
                        strength = StoneTones.glintStrength(polarity),
                    )
                }
                waves(frame, at)
            }
        }
    }
}

/** Draws from the box's top left, scaled about its middle. */
private fun DrawScope.held(
    at: Rect,
    scale: Float,
    draw: DrawScope.() -> Unit,
) = scale(scale, at.center) { translate(at.left, at.top, draw) }

/** A stone of its own [size], carried to where the frame has it. */
@Composable
private fun Held(
    size: DpSize,
    state: StoneCeremonyState,
    rect: (StoneCeremonyFrame) -> Rect?,
    opacity: (StoneCeremonyFrame) -> Float,
    stone: @Composable () -> Unit,
) {
    Box(contentAlignment = AbsoluteAlignment.TopLeft, modifier = Modifier.fillMaxSize()) {
        Box(
            Modifier.size(size).graphicsLayer {
                val frame = state.frame
                val at = rect(frame)
                if (at == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                translationX = at.center.x - this.size.width / 2
                translationY = at.center.y - this.size.height / 2
                scaleX = frame.stoneScale * at.width / this.size.width
                scaleY = scaleX
                alpha = opacity(frame) * frame.stoneOpacity
                // The stone's shadow falls past the box, where a layer of its own would cut it.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) { stone() }
    }
}

/**
 * Two taps on the stone finish its birth at once. One does nothing: a stray finger spoils no birth. A screen reader finds
 * a button there.
 */
@Composable
internal fun StoneCeremonySkipArea(
    state: StoneCeremonyState,
    hero: DpSize,
    places: StoneCeremonyPlaces,
) {
    if (!state.birth.isShowing || !state.isRunning) return
    val label = stringResource(R.string.ceremony_skip)
    val room = Spacing.xl
    Box(contentAlignment = AbsoluteAlignment.TopLeft, modifier = Modifier.fillMaxSize()) {
        Box(
            Modifier
                .absoluteOffset {
                    val at = places.centreRect ?: return@absoluteOffset IntOffset.Zero
                    (at.topLeft - Offset(room.toPx(), room.toPx())).round()
                }.size(DpSize(hero.width + room * 2, hero.height + room * 2))
                .pointerInput(state) { detectTapGestures(onDoubleTap = { state.skipBirth() }) }
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    onClick {
                        state.skipBirth()
                        true
                    }
                },
        )
    }
}
