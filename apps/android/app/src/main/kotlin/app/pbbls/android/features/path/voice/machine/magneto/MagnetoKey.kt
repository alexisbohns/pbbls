package app.pbbls.android.features.path.voice.machine.magneto

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.MagnetoColors
import app.pbbls.android.core.designsystem.MagnetoKeyColors
import app.pbbls.android.core.designsystem.MagnetoRadii

internal enum class MagnetoGlyph { RECORD, STOP, PLAY, PAUSE, REDO }

/** The 2 × 2 block: where each key stands in the body, and how far around it a finger still counts. */
internal enum class MagnetoKeyPlace(
    column: Int,
    row: Int,
) {
    RECORD(0, 0),
    STOP(1, 0),
    PLAY(0, 1),
    REDO(1, 1),
    ;

    /** The top-left corner of the key's touch target, whose neighbours' meet it half way. */
    val x = FIRST_X + column * (KEY_WIDTH + 4f) - if (column == 0) TARGET_WIDTH - KEY_WIDTH - 2f else 2f
    val y = FIRST_Y + row * TARGET_HEIGHT - 4f

    /** The cap's own corner inside the target. */
    val capX = FIRST_X + column * (KEY_WIDTH + 4f) - x
    val capY = 4f
}

/** The first cap's corner in the body. */
private const val FIRST_X = 228f
private const val FIRST_Y = 84f

private const val KEY_WIDTH = 44f
private const val KEY_HEIGHT = 48f

/** At the smallest scale, 0.9, still 48 dp: the keys are 4 units apart, so the targets grow outwards. */
internal const val TARGET_WIDTH = 54f
internal const val TARGET_HEIGHT = 56f

private const val UP = -1f
private const val DOWN = 2f
private const val TRAVEL_MS = 70

/** SwiftUI's `.easeOut`. */
private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val SHAPE = roundRect(KEY_WIDTH, KEY_HEIGHT, MagnetoRadii.KEY)
private val CAST_SHAPE = roundRect(KEY_WIDTH, KEY_HEIGHT, MagnetoRadii.KEY, spread = -2f)

/**
 * One key (ports iOS `MagnetoKey`): a cap that stands proud on its skirt, goes down under the finger, and stays down
 * ([isLatched]) while its action is live. A dead key is dimmed and does not move. TalkBack does not see it: the host
 * speaks for the keys.
 */
@Composable
internal fun MagnetoKey(
    place: MagnetoKeyPlace,
    glyph: MagnetoGlyph,
    isLatched: Boolean,
    isEnabled: Boolean,
    reduceMotion: Boolean,
    colors: MagnetoColors,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val isDown = isEnabled && (isLatched || isPressed)
    val drop by animateFloatAsState(
        targetValue = if (isDown) DOWN else UP,
        animationSpec = if (reduceMotion) snap() else tween(TRAVEL_MS, easing = EaseOut),
        label = "key travel",
    )
    val tones =
        when (place) {
            MagnetoKeyPlace.RECORD -> if (isEnabled) colors.recordKey else colors.recordKeyDisabled
            else -> if (isEnabled) colors.creamKey else colors.creamKeyDisabled
        }
    Box(
        Modifier
            .offset(place.x.dp, place.y.dp)
            .size(TARGET_WIDTH.dp, TARGET_HEIGHT.dp)
            .clearAndSetSemantics {}
            .clickable(interactions, indication = null, enabled = isEnabled, onClick = onClick),
    ) {
        MagnetoPart(
            x = place.capX,
            y = place.capY,
            width = KEY_WIDTH,
            height = KEY_HEIGHT,
            modifier = Modifier.graphicsLayer { translationY = drop.dp.toPx() },
            margin = 20f,
        ) {
            if (isDown) drawCastsDown(tones, glows = place == MagnetoKeyPlace.RECORD) else drawCastsUp(tones)
            drawFace(tones, isDown)
            translate((KEY_WIDTH - GLYPH_BOX) / 2, (KEY_HEIGHT - GLYPH_BOX) / 2) {
                if (isLatched && glyph == MagnetoGlyph.RECORD) cast(RECORD_DOT, tones.inkGlow, blur = 3f)
                drawGlyph(glyph, tones.ink)
            }
        }
    }
}

private fun DrawScope.drawCastsUp(tones: MagnetoKeyColors) {
    cast(CAST_SHAPE, tones.cast, y = 7f, blur = 8f)
    cast(SHAPE, tones.contact, y = 4f, blur = 2f)
    cast(SHAPE, tones.skirt, y = 3f)
}

private fun DrawScope.drawCastsDown(
    tones: MagnetoKeyColors,
    glows: Boolean,
) {
    cast(SHAPE, tones.contactDown, y = 1f, blur = 1f)
    if (glows) cast(SHAPE, tones.castDown, blur = 12f) else cast(SHAPE, tones.castDown, y = 2f, blur = 3f)
}

private fun DrawScope.drawFace(
    tones: MagnetoKeyColors,
    isDown: Boolean,
) {
    drawPath(
        SHAPE,
        Brush.verticalGradient(
            0f to tones.faceTop,
            tones.faceMiddleAt to tones.faceMiddle,
            1f to tones.faceBottom,
            startY = 0f,
            endY = KEY_HEIGHT,
        ),
    )
    inset(SHAPE, if (isDown) tones.glintDown else tones.glint, y = 1f)
    inset(
        SHAPE,
        if (isDown) tones.shadeDown else tones.shade,
        y = if (isDown) -1f else -2f,
        blur = if (isDown) 2f else 3f,
    )
}

// ---- Glyphs, in a 16-unit box ----

private const val GLYPH_BOX = 16f

private val RECORD_DOT = circle(4.6f, Offset(8f, 8f))

private val PLAY_HEAD =
    Path().apply {
        moveTo(5f, 3.3f)
        cubicTo(5f, 2.7f, 5.7f, 2.3f, 6.2f, 2.6f)
        lineTo(12.8f, 6.9f)
        cubicTo(13.3f, 7.2f, 13.3f, 7.9f, 12.8f, 8.2f)
        lineTo(6.2f, 12.4f)
        cubicTo(5.7f, 12.7f, 5f, 12.3f, 5f, 11.7f)
        close()
    }

/** The long way round a 4.5-unit circle. */
private val REDO_ARC = Path().apply { addArc(Rect(Offset(8.094f, 8.16f), 4.5f), 176.9f, -308.6f) }

private val REDO_HEAD =
    Path().apply {
        moveTo(2.4f, 2.6f)
        lineTo(2.4f, 6.7f)
        lineTo(6.5f, 6.7f)
        close()
    }

private fun DrawScope.drawGlyph(
    glyph: MagnetoGlyph,
    ink: Color,
) {
    when (glyph) {
        MagnetoGlyph.RECORD -> drawPath(RECORD_DOT, ink)
        MagnetoGlyph.STOP -> drawRoundRect(ink, Offset(3.8f, 3.8f), Size(8.4f, 8.4f), CornerRadius(MagnetoRadii.STOP_GLYPH))
        MagnetoGlyph.PLAY -> drawPath(PLAY_HEAD, ink)
        MagnetoGlyph.PAUSE ->
            listOf(4f, 9.1f).forEach { drawRoundRect(ink, Offset(it, 3.4f), Size(2.9f, 9.2f), CornerRadius(MagnetoRadii.PAUSE_GLYPH)) }
        MagnetoGlyph.REDO -> {
            drawPath(REDO_ARC, ink, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(REDO_HEAD, ink)
        }
    }
}
