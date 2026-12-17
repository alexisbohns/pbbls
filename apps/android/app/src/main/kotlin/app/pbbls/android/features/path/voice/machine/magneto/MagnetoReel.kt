package app.pbbls.android.features.path.voice.machine.magneto

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import app.pbbls.android.core.designsystem.MagnetoColors
import app.pbbls.android.core.designsystem.MagnetoRadii
import kotlin.math.cos
import kotlin.math.sin

/** A reel is drawn in a box of this side, centred on the spindle, and placed at [REEL_SIZE]. */
private const val REEL_BOX = 92f
private val THIRDS = listOf(0f, 120f, 240f)

/** A window's sector, between these radii and angles, before its rounded margin. */
private const val WINDOW_OUTER = 35f
private const val WINDOW_INNER = 22f
private const val WINDOW_FROM = -114f
private const val WINDOW_SWEEP = 48f
private const val WINDOW_MARGIN = 4f

private const val FLANGE = 44f
private const val HUB = 12.5f

/** One spoke window: a ring sector 48° wide. Seen only through the lip drawn along it. */
private val WINDOWS: Path =
    Path().apply {
        THIRDS.forEach { turn ->
            val from = WINDOW_FROM + turn
            arcTo(Rect(Offset.Zero, WINDOW_OUTER), from, WINDOW_SWEEP, forceMoveTo = true)
            arcTo(Rect(Offset.Zero, WINDOW_INNER), from + WINDOW_SWEEP, -WINDOW_SWEEP, forceMoveTo = false)
            close()
        }
    }

/** The windows grown by a round margin: what is cut out of the flange. */
private val CUTS: Path =
    Path().apply {
        THIRDS.forEach { turn ->
            val from = WINDOW_FROM + turn
            val to = from + WINDOW_SWEEP

            fun corner(
                radius: Float,
                degrees: Float,
                start: Float,
                forceMoveTo: Boolean = false,
            ) = arcTo(Rect(polar(radius, degrees), WINDOW_MARGIN), start, 90f, forceMoveTo)

            corner(WINDOW_OUTER, from, from - 90f, forceMoveTo = true)
            arcTo(Rect(Offset.Zero, WINDOW_OUTER + WINDOW_MARGIN), from, WINDOW_SWEEP, false)
            corner(WINDOW_OUTER, to, to)
            corner(WINDOW_INNER, to, to + 90f)
            arcTo(Rect(Offset.Zero, WINDOW_INNER - WINDOW_MARGIN), to, -WINDOW_SWEEP, false)
            corner(WINDOW_INNER, from, from + 180f)
            close()
        }
    }

private fun cutFlange(withSpindleHole: Boolean): Path =
    Path().apply {
        fillType = PathFillType.EvenOdd
        addPath(circle(FLANGE))
        addPath(CUTS)
        if (withSpindleHole) addPath(circle(4f))
    }

private val FLANGE_FACE = cutFlange(withSpindleHole = true)

/** The whole reel's outline: the hub covers the spindle hole. */
private val SILHOUETTE = cutFlange(withSpindleHole = false)

/**
 * One reel (ports iOS `MagnetoReel`): a cream flange with three rounded windows onto the tape, a bevelled lip round
 * each, and a berry hub with three drive tabs. Centred on the origin.
 */
internal fun DrawScope.drawReel(colors: MagnetoColors) {
    clipPath(FLANGE_FACE) {
        drawCircle(
            Brush.radialGradient(
                0f to colors.reelLight,
                0.6f to colors.reelMiddle,
                1f to colors.reelEdge,
                center = Offset(-8.8f, -15.84f),
                radius = 66f,
            ),
            FLANGE,
            Offset.Zero,
        )
        drawCircle(colors.reelRim, 42.6f, Offset.Zero, style = Stroke(1.2f))
        drawCircle(colors.reelOutline, FLANGE, Offset.Zero, style = Stroke(1f))
        drawPath(WINDOWS, colors.reelLip, style = Stroke(9.6f, join = StrokeJoin.Round))
    }
    drawCircle(
        Brush.radialGradient(listOf(colors.hubLight, colors.hubDark), center = Offset(-2.5f, -3.75f), radius = 17.5f),
        HUB,
        Offset.Zero,
    )
    drawCircle(colors.hubRing, HUB, Offset.Zero, style = Stroke(0.8f))
    drawCircle(colors.hubWell, 8f, Offset.Zero)
    THIRDS.forEach { turn ->
        rotate(turn, Offset.Zero) {
            drawRoundRect(colors.hubTab, Offset(-1.6f, -8.4f), Size(3.2f, 3.6f), CornerRadius(MagnetoRadii.HUB_TAB))
        }
    }
    drawCircle(colors.spindle, 2.6f, Offset.Zero)
    drawCircle(colors.spindleRing, 2.6f, Offset.Zero, style = Stroke(0.6f))
    drawArc(
        colors.hubGlint,
        startAngle = -149f,
        sweepAngle = 78f,
        useCenter = false,
        topLeft = Offset(-12f, -12f),
        size = Size(24f, 24f),
        style = Stroke(1.2f, cap = StrokeCap.Round),
    )
}

/** The reel's shadow on the glass behind it, which turns with the reel but always falls the same way. */
internal fun DrawScope.drawReelShadow(colors: MagnetoColors) {
    // The blur is given in the machine's units, and the reel's are a little smaller.
    cast(SILHOUETTE, colors.reelShadow, blur = REEL_SHADOW_BLUR / REEL_SCALE)
}

internal const val REEL_SIZE = 88f
internal const val REEL_SCALE = REEL_SIZE / REEL_BOX
internal const val REEL_SHADOW_BLUR = 3f
internal const val REEL_SHADOW_DROP = 3f

private fun polar(
    radius: Float,
    degrees: Float,
): Offset {
    val radians = Math.toRadians(degrees.toDouble())
    return Offset((radius * cos(radians)).toFloat(), (radius * sin(radians)).toFloat())
}
