package app.pbbls.android.features.path.objects.cassette

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.designsystem.objects.CassettePalette
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import kotlin.math.max

/**
 * The cassette's window (port of iOS `CassetteWindow`, board i5): the label's cut showing the shell's plastic, its smoked
 * glass (the magnéto's ramp, its depth under the upper lip, a lit foot, two glare bands) and the two reels behind it, still.
 * One drawing, built once per size; nothing turns, nothing animates. [hub] is the drive's ink: the pebble's spot, as the day
 * prints it.
 */
@Composable
internal fun CassetteWindow(
    u: Dp,
    hub: Color,
    night: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(u * CassetteLayout.WINDOW_WIDTH, u * CassetteLayout.WINDOW_HEIGHT)
            .clearAndSetSemantics { }
            .drawWithCache { window(night, hub) },
    )
}

private const val CUT_LINE = 0.3f
private const val CUT_LINE_MIN_DP = 0.5f
private const val GLASS_LIFT = 0.25f
private const val GLASS_LINE = 0.15f
private const val GLASS_LINE_MIN_DP = 0.4f
private const val GLASS_LINE_ALPHA = 0.06f
private const val GLARE_ALPHA = 0.16f
private const val GLARE_LOW_ALPHA = 0.09f
private const val CENTRE_LIGHT_Y = 0.2f
private const val CENTRE_REACH = 0.75f
private const val TURN_FIRST = 0.9f
private const val TURN_STEP = 1.1f
private const val TURN_LAST = 0.4f
private const val TURN_LINE = 0.12f
private const val TURN_LINE_MIN_DP = 0.3f
private const val PACK_LINE = 0.2f
private const val PACK_LINE_MIN_DP = 0.4f
private const val HUB_LIFT = 0.35f
private const val HUB_LINE = 0.15f
private const val HUB_LINE_MIN_DP = 0.3f
private const val TOOTH_WIDTH = 0.84f
private const val TOOTH_RADIUS = 0.2f
private const val TOOTH_TOP = 0.97f
private const val TOOTH_DEPTH = 0.42f
private const val TEETH = 6
private const val GLINT_RADIUS = 0.86f
private const val GLINT_START = -150f
private const val GLINT_SWEEP = 70f
private const val GLINT_LINE = 0.25f
private const val GLINT_LINE_MIN_DP = 0.4f
private const val HUB_RAMP = 1.3f
private const val HUB_LIGHT_X = 0.25f
private const val HUB_LIGHT_Y = 0.3f
private const val DEGREES_PER_TOOTH = 60f

private fun CacheDrawScope.window(
    night: Boolean,
    hub: Color,
): DrawResult {
    val w = size.width
    val h = size.height
    val u = w / CassetteLayout.WINDOW_WIDTH
    val dp = density
    val cutShape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(CassetteLayout.WINDOW_CORNER * u))) }
    val cutBed =
        Brush.verticalGradient(
            listOf(CassettePalette.SHELL_BOTTOM.dimmed(night), CassettePalette.SHELL_MIDDLE.dimmed(night)),
            startY = 0f,
            endY = h,
        )
    val cutLine = max(CUT_LINE * u, CUT_LINE_MIN_DP * dp)
    val cutBorder =
        Brush.verticalGradient(
            listOf(CassettePalette.RECESS_SHADE.dimmed(night), CassettePalette.RECESS_LIGHT.dimmed(night)),
            startY = 0f,
            endY = h,
        )
    val cutBorderPath =
        Path().apply {
            addRoundRect(
                RoundRect(Rect(0f, 0f, w, h).deflate(cutLine / 2f), CornerRadius(max(CassetteLayout.WINDOW_CORNER * u - cutLine / 2f, 0f))),
            )
        }
    // The glass sits in a shallow recess of the cut: a lit lip below, a shaded lip above.
    val inset = CassetteLayout.GLASS_INSET * u
    val glass = Rect(inset, inset, w - inset, h - inset)
    val glassRadius = CornerRadius(CassetteLayout.GLASS_CORNER * u)
    val glassShape = Path().apply { addRoundRect(RoundRect(glass, glassRadius)) }
    val lipLight = Path().apply { addRoundRect(RoundRect(glass.translate(0f, GLASS_LIFT * u), glassRadius)) }
    val lipShade = Path().apply { addRoundRect(RoundRect(glass.translate(0f, -GLASS_LIFT * u), glassRadius)) }
    val glassPaint = glassPainter(glass, night, hub)
    val cutStyle = Stroke(cutLine)
    val lipLightInk = CassettePalette.RECESS_LIGHT.dimmed(night)
    val lipShadeInk = CassettePalette.RECESS_SHADE.dimmed(night)
    return onDrawBehind {
        drawPath(cutShape, cutBed)
        drawPath(cutBorderPath, cutBorder, style = cutStyle)
        drawPath(lipLight, lipLightInk)
        drawPath(lipShade, lipShadeInk)
        clipPath(glassShape) { translate(glass.left, glass.top) { glassPaint() } }
    }
}

/** The smoked glass and what lies behind it, in the glass's own frame (its top left corner is the origin). */
private fun CacheDrawScope.glassPainter(
    glass: Rect,
    night: Boolean,
    hub: Color,
): DrawScope.() -> Unit {
    val gw = glass.width
    val gh = glass.height
    val u = size.width / CassetteLayout.WINDOW_WIDTH
    val dp = density
    val glare = CassettePalette.GLARE.dimmed(night)
    val smoke = CassettePalette.SMOKE.dimmed(night)
    // SwiftUI's elliptical gradient: radii are fractions of the frame's width and height; a circle drawn squashed.
    val light = Offset(gw / 2f, gh * CENTRE_LIGHT_Y)
    val squash = gh / gw
    val centreRamp =
        Brush.radialGradient(
            0f to CassettePalette.GLASS_CENTRE.dimmed(night),
            0.7f to CassettePalette.GLASS_MIDDLE.dimmed(night),
            1f to CassettePalette.GLASS_EDGE.dimmed(night),
            center = light,
            radius = gw * CENTRE_REACH,
        )
    val depthInk = CassettePalette.GLASS_DEPTH.dimmed(night)
    val depth =
        Brush.verticalGradient(0f to depthInk, 0.3f to depthInk.copy(alpha = 0f), startY = 0f, endY = gh)
    val footInk = CassettePalette.GLASS_FOOT.dimmed(night)
    val foot = Brush.verticalGradient(0.82f to footInk.copy(alpha = 0f), 1f to footInk, startY = 0f, endY = gh)
    val bands =
        Brush.linearGradient(
            0.18f to glare.copy(alpha = 0f),
            0.26f to glare.copy(alpha = GLARE_ALPHA),
            0.36f to glare.copy(alpha = 0f),
            0.62f to glare.copy(alpha = 0f),
            0.66f to glare.copy(alpha = GLARE_LOW_ALPHA),
            0.72f to glare.copy(alpha = 0f),
            start = Offset(0f, gh * 0.3f),
            end = Offset(gw, gh * 0.7f),
        )
    val line = max(GLASS_LINE * u, GLASS_LINE_MIN_DP * dp)
    val rim =
        Path().apply {
            addRoundRect(
                RoundRect(Rect(0f, 0f, gw, gh).deflate(line / 2f), CornerRadius(max(CassetteLayout.GLASS_CORNER * u - line / 2f, 0f))),
            )
        }
    val reels = reelsPainter(gw, gh, night, hub)
    val rimStyle = Stroke(line)
    val rimInk = glare.copy(alpha = GLASS_LINE_ALPHA)
    // The ramp's own rectangle, grown so that after the squash it still covers the glass.
    val reach = Rect(0f, light.y - light.y / squash, gw, light.y + (gh - light.y) / squash)
    return {
        scale(1f, squash, pivot = light) { drawRect(centreRamp, reach.topLeft, reach.size) }
        reels()
        drawRect(smoke, Offset.Zero, Size(gw, gh))
        drawRect(depth, Offset.Zero, Size(gw, gh))
        drawRect(foot, Offset.Zero, Size(gw, gh))
        drawRect(bands, Offset.Zero, Size(gw, gh))
        drawPath(rim, rimInk, style = rimStyle)
    }
}

/**
 * The two reels behind the glass, still: the wound tape (more on the supply side), a cream hub and the drive in the pebble's
 * colour with its six teeth, in the glass's own frame.
 */
private fun CacheDrawScope.reelsPainter(
    gw: Float,
    gh: Float,
    night: Boolean,
    hub: Color,
): DrawScope.() -> Unit {
    val u = size.width / CassetteLayout.WINDOW_WIDTH
    val dp = density
    val centre = Offset(gw / 2f, gh / 2f)
    val offset = CassetteLayout.REEL_OFFSET * u
    val drawSupply = reelPainter(Offset(centre.x - offset, centre.y), CassetteLayout.SUPPLY_PACK / 2f * u, u, dp, night, hub)
    val drawTakeUp = reelPainter(Offset(centre.x + offset, centre.y), CassetteLayout.TAKE_UP_PACK / 2f * u, u, dp, night, hub)
    return {
        drawSupply()
        drawTakeUp()
    }
}

private fun reelPainter(
    c: Offset,
    pack: Float,
    u: Float,
    dp: Float,
    night: Boolean,
    hub: Color,
): DrawScope.() -> Unit {
    // The wound tape: a brown pack, a few faint turns, darker at its edge.
    val tape =
        Brush.radialGradient(
            0.3f to CassettePalette.TAPE_LIGHT.dimmed(night),
            0.95f to CassettePalette.TAPE_MIDDLE.dimmed(night),
            1f to CassettePalette.TAPE_EDGE.dimmed(night),
            center = c,
            radius = pack,
        )
    val hubRadius = CassetteLayout.HUB / 2f * u
    val turns = ArrayList<Float>()
    var turn = hubRadius + TURN_FIRST * u
    while (turn < pack - TURN_LAST * u) {
        turns += turn
        turn += TURN_STEP * u
    }
    val turnLine = max(TURN_LINE * u, TURN_LINE_MIN_DP * dp)
    val packLine = max(PACK_LINE * u, PACK_LINE_MIN_DP * dp)
    val hubRing = max(HUB_LINE * u, HUB_LINE_MIN_DP * dp)
    val ring = CassettePalette.TAPE_RING.dimmed(night)
    val shade = CassettePalette.HUB_SHADE.dimmed(night)
    val body =
        Brush.radialGradient(
            listOf(CassettePalette.HUB_LIGHT.dimmed(night), CassettePalette.HUB_DARK.dimmed(night)),
            center = Offset(c.x - HUB_LIGHT_X * hubRadius, c.y - HUB_LIGHT_Y * hubRadius),
            radius = hubRadius * HUB_RAMP,
        )
    val drive = CassetteLayout.HUB_CENTRE / 2f * u
    val tooth = TOOTH_WIDTH * u
    val toothDepth = drive * TOOTH_DEPTH
    val teeth = CassettePalette.HUB_TOOTH.dimmed(night)
    val glintRadius = hubRadius * GLINT_RADIUS
    val glintLine = max(GLINT_LINE * u, GLINT_LINE_MIN_DP * dp)
    val driveInk = hub.dimmed(night)
    val tapeEdge = CassettePalette.TAPE_EDGE.dimmed(night)
    val hubEdge = CassettePalette.HUB_RING.dimmed(night)
    val glint = CassettePalette.HUB_GLINT.dimmed(night)
    val turnStyle = Stroke(turnLine)
    val packStyle = Stroke(packLine)
    val hubStyle = Stroke(hubRing)
    val glintStyle = Stroke(glintLine, cap = StrokeCap.Round)
    val toothRadius = CornerRadius(TOOTH_RADIUS * u)
    val toothSize = Size(tooth, toothDepth)
    val toothAt = Offset(c.x - tooth / 2f, c.y - drive * TOOTH_TOP)
    val glintTop = Offset(c.x - glintRadius, c.y - glintRadius)
    val glintSize = Size(glintRadius * 2f, glintRadius * 2f)
    val hubShadeAt = Offset(c.x, c.y + HUB_LIFT * u)
    return {
        drawCircle(tape, pack, c)
        for (radius in turns) drawCircle(ring, radius, c, style = turnStyle)
        drawCircle(tapeEdge, pack, c, style = packStyle)
        // The hub: cream, a shade under it, a ring.
        drawCircle(shade, hubRadius, hubShadeAt)
        drawCircle(body, hubRadius, c)
        drawCircle(hubEdge, hubRadius, c, style = hubStyle)
        // The drive, in the pebble's colour, and its six teeth.
        drawCircle(driveInk, drive, c)
        drawCircle(shade, drive, c, style = hubStyle)
        for (index in 0 until TEETH) {
            rotate(index * DEGREES_PER_TOOTH, pivot = c) {
                drawRoundRect(teeth, toothAt, toothSize, toothRadius)
            }
        }
        drawArc(glint, GLINT_START, GLINT_SWEEP, useCenter = false, topLeft = glintTop, size = glintSize, style = glintStyle)
    }
}
