package app.pbbls.android.features.path.voice.machine.magneto

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.MagnetoColors
import app.pbbls.android.core.designsystem.MagnetoRadii
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot

/** The smoked window (ports iOS `MagnetoWindow`): its place in the body, and in it the reels and the tape's path. */
internal object MagnetoWindow {
    const val X = 14f
    const val Y = 14f
    const val WIDTH = 196f
    const val HEIGHT = 150f
    val SUPPLY = Offset(52f, 68f)
    val TAKE_UP = Offset(144f, 68f)

    val SHAPE = roundRect(WIDTH, HEIGHT, MagnetoRadii.WINDOW)
}

private const val HEAD_X = 87f
private const val HEAD_Y = 131f
private const val HEAD_WIDTH = 22f
private const val HEAD_HEIGHT = 12f
private val ROLLERS = listOf(Offset(78f, 137f), Offset(118f, 137f))
private const val ROLLER_RADIUS = 4.5f

/** Where the tape runs under the rollers. */
private const val TAPE_Y = 141.5f

/** The glass behind the reels, cut into the body: a dark lip above, a lit one below. */
internal fun DrawScope.drawGlass(colors: MagnetoColors) {
    cast(MagnetoWindow.SHAPE, colors.recessLight, y = 1f)
    cast(MagnetoWindow.SHAPE, colors.recessShade, y = -1f)
    clipPath(MagnetoWindow.SHAPE) {
        // An ellipse 235 × 135 in radius: a circle stretched sideways.
        val centre = Offset(98f, 30f)
        scale(235f / 135f, 1f, centre) {
            drawRect(
                Brush.radialGradient(
                    0f to colors.glassCentre,
                    0.7f to colors.glassMiddle,
                    1f to colors.glassEdge,
                    center = centre,
                    radius = 135f,
                ),
                size = Size(MagnetoWindow.WIDTH, MagnetoWindow.HEIGHT),
            )
        }
    }
    inset(MagnetoWindow.SHAPE, colors.glassDepth, y = 4f, blur = 8f)
    inset(MagnetoWindow.SHAPE, colors.glassFoot, y = -1f)
}

/**
 * Everything in the window that moves, between the glass behind it and the pane in front. [elapsedMs] is read while
 * drawing and while placing the layers, never while composing: a frame turns two textures and draws the tape, in a
 * layer of its own so that nothing around it is drawn again.
 */
@Composable
internal fun MagnetoReels(
    snapshot: () -> VoiceMachineSnapshot,
    elapsedMs: () -> Int,
    reduceMotion: Boolean,
    colors: MagnetoColors,
) {
    val lengthMs by remember(snapshot) { derivedStateOf { snapshot().lengthMs } }
    Spacer(
        Modifier
            .offset(MagnetoWindow.X.dp, MagnetoWindow.Y.dp)
            .size(MagnetoWindow.WIDTH.dp, MagnetoWindow.HEIGHT.dp)
            .graphicsLayer()
            .drawBehind {
                val elapsed = elapsedMs()
                val supply = MagnetoTape.supplyRadius(lengthMs, elapsed)
                val takeUp = MagnetoTape.takeUpRadius(lengthMs, elapsed)
                inUnits {
                    drawTapePath(supply, takeUp, colors)
                    drawPack(MagnetoWindow.SUPPLY, supply, colors)
                    drawPack(MagnetoWindow.TAKE_UP, takeUp, colors)
                }
            },
    )
    listOf(MagnetoWindow.SUPPLY, MagnetoWindow.TAKE_UP).forEach { centre ->
        val x = MagnetoWindow.X + centre.x - REEL_SIZE / 2
        val y = MagnetoWindow.Y + centre.y - REEL_SIZE / 2
        val turning = Modifier.graphicsLayer { rotationZ = MagnetoTape.degrees(elapsedMs(), reduceMotion) }
        MagnetoPart(x, y + REEL_SHADOW_DROP, REEL_SIZE, REEL_SIZE, turning, margin = REEL_SHADOW_BLUR * 2) {
            centred { drawReelShadow(colors) }
        }
        // The margin is clear: a rim on the texture's own edge would turn jagged.
        MagnetoPart(x, y, REEL_SIZE, REEL_SIZE, turning, margin = 2f) { centred { drawReel(colors) } }
    }
}

private fun DrawScope.centred(block: DrawScope.() -> Unit) =
    translate(REEL_SIZE / 2, REEL_SIZE / 2) { scale(REEL_SCALE, Offset.Zero, block) }

/** The tape from the supply round the two rollers to the take-up, leaving each pack at its rim. */
private fun DrawScope.drawTapePath(
    supply: Float,
    takeUp: Float,
    colors: MagnetoColors,
) {
    val tape =
        Path().apply {
            moveTo(MagnetoWindow.SUPPLY.x - supply * 0.55f, MagnetoWindow.SUPPLY.y + supply * 0.83f)
            ROLLERS.forEach { lineTo(it.x, TAPE_Y) }
            lineTo(MagnetoWindow.TAKE_UP.x + takeUp * 0.55f, MagnetoWindow.TAKE_UP.y + takeUp * 0.83f)
        }
    drawPath(tape, colors.tapePath, style = Stroke(2.2f))
    ROLLERS.forEach {
        drawCircle(colors.rollerFace, ROLLER_RADIUS, it)
        drawCircle(colors.rollerRing, ROLLER_RADIUS, it, style = Stroke(0.6f))
    }
}

/** Wound tape: rings of two browns, 2.6 units a turn, darker toward the rim. */
private fun DrawScope.drawPack(
    centre: Offset,
    radius: Float,
    colors: MagnetoColors,
) {
    drawCircle(colors.tapeDark, radius, centre)
    var ring = 0.7f
    while (ring < radius) {
        drawCircle(colors.tapeLight, ring, centre, style = Stroke(1.4f))
        ring += 2.6f
    }
    val rim = ((radius - 6f) / radius).coerceAtLeast(0f)
    drawCircle(
        Brush.radialGradient(
            rim to colors.packDepth.copy(alpha = 0f),
            1f to colors.packDepth,
            center = centre,
            radius = radius,
        ),
        radius,
        centre,
    )
    drawCircle(colors.packEdge, radius + 0.25f, centre, style = Stroke(0.5f))
}

/** In front of the reels: the head, the screws, and the pane's glare. */
internal fun DrawScope.drawPane(colors: MagnetoColors) =
    clipPath(MagnetoWindow.SHAPE) {
        translate(HEAD_X, HEAD_Y) { drawHead(colors) }
        drawScrew(Offset(8f, 8f), colors)
        drawScrew(Offset(MagnetoWindow.WIDTH - 15f, 8f), colors)
        drawGlare(colors)
    }

private val HEAD_SHAPE =
    Path().apply {
        val top = CornerRadius(MagnetoRadii.HEAD_TOP)
        val foot = CornerRadius(MagnetoRadii.HEAD_FOOT)
        addRoundRect(RoundRect(Rect(Offset.Zero, Size(HEAD_WIDTH, HEAD_HEIGHT)), top, top, foot, foot))
    }

private fun DrawScope.drawHead(colors: MagnetoColors) {
    cast(HEAD_SHAPE, colors.headShadow, y = 2f, blur = 2f)
    drawPath(HEAD_SHAPE, Brush.verticalGradient(listOf(colors.headTop, colors.headBottom), startY = 0f, endY = HEAD_HEIGHT))
    inset(HEAD_SHAPE, colors.headGlint, y = 1f)
}

private fun DrawScope.drawScrew(
    corner: Offset,
    colors: MagnetoColors,
) = translate(corner.x, corner.y) {
    val centre = Offset(3.5f, 3.5f)
    drawCircle(
        Brush.radialGradient(listOf(colors.screwLight, colors.screwDark), center = Offset(2.45f, 2.45f), radius = 6.4f),
        3.5f,
        centre,
    )
    drawCircle(colors.screwRing, 3.25f, centre, style = Stroke(0.5f))
}

/** Two slanted bands of light, a sheen along the top and a faint rim. */
private fun DrawScope.drawGlare(colors: MagnetoColors) {
    val pane = Size(MagnetoWindow.WIDTH, MagnetoWindow.HEIGHT)

    fun light(alpha: Float) = colors.glare.copy(alpha = alpha)
    drawRect(
        Brush.linearGradient(
            0f to light(0.13f),
            0.34f to light(0.05f),
            0.345f to light(0f),
            0.62f to light(0f),
            0.625f to light(0.05f),
            0.74f to light(0f),
            start = Offset(-0.063f * pane.width, 0.203f * pane.height),
            end = Offset(1.063f * pane.width, 0.797f * pane.height),
        ),
        size = pane,
    )
    drawRect(Brush.verticalGradient(0f to light(0.10f), 0.22f to light(0f), startY = 0f, endY = pane.height), size = pane)
    drawRoundRect(
        light(0.05f),
        topLeft = Offset(0.5f, 0.5f),
        size = Size(pane.width - 1f, pane.height - 1f),
        cornerRadius = CornerRadius(MagnetoRadii.WINDOW - 0.5f),
        style = Stroke(1f),
    )
}
