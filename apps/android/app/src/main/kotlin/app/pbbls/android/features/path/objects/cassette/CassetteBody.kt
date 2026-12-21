package app.pbbls.android.features.path.objects.cassette

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.pbbls.android.core.designsystem.objects.CassettePalette
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.features.path.objects.forms.ObjectGrainSet
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.drawSoftShadow
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import kotlin.math.max

/**
 * The cassette's moulded body (port of iOS `CassetteBody`, board i5), drawn under the label: the shell in the magnéto's
 * cream plastic (its ramp, the shared plastic grain, a lit top and leading side, a shaded foot and trailing side, the
 * moulded step round it, the two-step edge under it and its cast shadow), the four corner screws, and the foot's raised
 * trapezoid with its capstan and guide holes, the head slot and the fifth screw. Pinned left to right by
 * [CassetteObject]; drawn inside its raster, in one cache built once per size. Measures in [CassetteLayout].
 */
internal object CassetteBody {
    /**
     * The magnéto's long fall under the shell. The two-step edge's contact (a material with its own shade, 0.9u down, falling
     * 1.4u more, blurred 0.45u) stays inside the fall's reach, so the room is the fall's.
     */
    val SHADOWS = listOf(ObjectShadowLayer(opacity = 1f, radius = 3.5f, y = 4.7f, inset = 3f))

    /** The foot's holes come in pairs, either side of its centre line. */
    private val SIDES = floatArrayOf(-1f, 1f)

    private const val LINE = 0.22f
    private const val LINE_MIN_DP = 0.4f
    private const val STROKE_RIM = 0.45f
    private const val STROKE_RIM_MIN_DP = 0.6f
    private const val RIM_LIFT = 0.12f
    private const val RIM_LIT_ALPHA = 0.8f
    private const val SHADE_OFFSET = 0.6f
    private const val CONTACT_SIGMA = 0.45f
    private const val CONTACT_DROP = 1.4f
    private const val EDGE_FAR_DROP = 0.9f
    private const val EDGE_NEAR_DROP = 0.3f
    private const val HOLE_ALPHA = 0.7f
    private const val HOLE_LIFT = 0.18f
    private const val FOOT_LIP = 0.2f
    private const val FOOT_LINE = 0.2f
    private const val FOOT_LINE_MIN_DP = 0.4f
    private const val FOOT_TOP_INSET = 0.4f
    private const val FOOT_TOP_DROP = 0.25f
    private const val SLOT_CORNER = 0.6f
    private const val SCREW_SLOT_LENGTH = 0.62f
    private const val SCREW_SLOT_WIDTH = 0.28f
    private const val SCREW_SLOT_MIN_DP = 0.4f
    private const val SCREW_RING = 0.12f
    private const val SCREW_RING_MIN_DP = 0.3f
    private const val SCREW_LIFT = 0.15f
    private const val SCREW_LIGHT_X = 0.35f
    private const val SCREW_LIGHT_Y = 0.3f
    private const val SCREW_RAMP = 0.7f

    /** The body, the foot and the screws, over the whole shell. Hidden from TalkBack: the object reads as one picture. */
    @Composable
    fun Draw(
        night: Boolean,
        modifier: Modifier = Modifier,
    ) {
        val plastic = rememberObjectGrain(ObjectGrain.PLASTIC)
        Box(
            modifier.clearAndSetSemantics { }.drawWithCache {
                val shell = shellPainter(night, plastic)
                val foot = footPainter(night, plastic)
                val screws = screwsPainter(night)
                onDrawBehind {
                    shell()
                    foot()
                    screws()
                }
            },
        )
    }

    private fun Rect.translate(dy: Float): Rect = Rect(left, top + dy, right, bottom + dy)

    private fun Color.scaled(by: Float): Color = copy(alpha = alpha * by)

    private fun Color.clear(): Color = copy(alpha = 0f)

    // ---- The shell ----

    private fun CacheDrawScope.shellPainter(
        night: Boolean,
        plastic: ObjectGrainSet?,
    ): DrawScope.() -> Unit {
        val w = size.width
        val h = size.height
        val u = w / 100f
        val rect = Rect(0f, 0f, w, h)
        val shape = CassetteShell.shellPath(rect)
        val line = max(LINE * u, LINE_MIN_DP * density)
        val rimLine = max(STROKE_RIM * u, STROKE_RIM_MIN_DP * density)
        val shade = CassettePalette.SHADE.dimmed(night)

        // The moulded body, lit from above: the magnéto's ramp and its glints.
        val ramp =
            Brush.verticalGradient(
                0f to CassettePalette.SHELL_TOP.dimmed(night),
                0.46f to CassettePalette.SHELL_MIDDLE.dimmed(night),
                1f to CassettePalette.SHELL_BOTTOM.dimmed(night),
                startY = 0f,
                endY = h,
            )
        // The shell rounds away below and at the trailing side; the leading side and the top catch the light.
        val rounding =
            Brush.verticalGradient(
                0.5f to shade.clear(),
                0.8f to shade.scaled(0.6f),
                1f to CassettePalette.SHADE_DEEP.dimmed(night),
                startY = 0f,
                endY = h,
            )
        val sides =
            Brush.horizontalGradient(
                0f to CassettePalette.SIDE_GLINT.dimmed(night),
                0.05f to CassettePalette.SIDE_GLINT.dimmed(night).clear(),
                0.95f to shade.clear(),
                1f to shade.scaled(0.5f),
                startX = 0f,
                endX = w,
            )
        val rimBrush =
            Brush.verticalGradient(
                0f to CassettePalette.GLINT.dimmed(night),
                0.12f to CassettePalette.GLINT.dimmed(night).clear(),
                0.85f to shade.clear(),
                1f to CassettePalette.SHADE_RIM.dimmed(night),
                startY = 0f,
                endY = h,
            )
        val rimStroke = CassetteShell.shellPath(rect, inset = rimLine / 2f)
        // The moulded step round the shell: its upper lip in shade, its lower lip lit.
        val step = CassetteLayout.RIM_INSET * u
        val stepRadius = CornerRadius(max(CassetteLayout.RIM_CORNER * u - line / 2f, 0f))
        val stepRect = rect.deflate(step + line / 2f)
        val stepShade = Path().apply { addRoundRect(RoundRect(stepRect.translate(-RIM_LIFT * u), stepRadius)) }
        val stepLight = Path().apply { addRoundRect(RoundRect(stepRect.translate(RIM_LIFT * u), stepRadius)) }
        // The two-step edge under the body, the contact and the long fall (the magnéto's).
        val farPath = CassetteShell.shellPath(rect.translate(EDGE_FAR_DROP * u))
        val nearPath = CassetteShell.shellPath(rect.translate(EDGE_NEAR_DROP * u))
        val contact =
            SoftShadow(farPath, CassettePalette.CONTACT.dimmed(night), CONTACT_SIGMA * u, 0f, CONTACT_DROP * u)
        val edgeFar = CassettePalette.EDGE_FAR.dimmed(night)
        val edgeNear = CassettePalette.EDGE_NEAR.dimmed(night)
        val recessShade = CassettePalette.RECESS_SHADE.dimmed(night)
        val recessLight = CassettePalette.RECESS_LIGHT.dimmed(night).scaled(RIM_LIT_ALPHA)
        return {
            drawObjectCastShadows(shape, SHADOWS, u, night)
            drawSoftShadow(contact)
            drawPath(farPath, edgeFar)
            drawPath(nearPath, edgeNear)
            clipPath(shape) {
                drawRect(ramp)
                if (plastic != null) drawObjectGrain(ObjectGrain.PLASTIC, plastic, clip = null, night = night)
                drawRect(rounding)
                drawRect(sides)
            }
            drawPath(rimStroke, rimBrush, style = Stroke(rimLine))
            drawPath(stepShade, recessShade, style = Stroke(line))
            drawPath(stepLight, recessLight, style = Stroke(line))
        }
    }

    // ---- The foot ----

    private fun CacheDrawScope.footPainter(
        night: Boolean,
        plastic: ObjectGrainSet?,
    ): DrawScope.() -> Unit {
        val w = size.width
        val h = size.height
        val u = w / 100f
        val rect = Rect(0f, 0f, w, h)
        val foot = CassetteShell.footPath(rect)
        val line = max(FOOT_LINE * u, FOOT_LINE_MIN_DP * density)
        val centre = w / 2f
        // A raised panel: its top lit, its slanted sides falling into shade. The fill's ramp spans the whole shell's height,
        // as SwiftUI sets a gradient over the frame its shape is given.
        val face =
            Brush.verticalGradient(
                0f to CassettePalette.FOOT_TOP.dimmed(night),
                1f to CassettePalette.FOOT_BOTTOM.dimmed(night),
                startY = 0f,
                endY = h,
            )
        val top = h - CassetteLayout.FOOT_HEIGHT * u
        val halfTop = (CassetteLayout.FOOT_TOP / 2f - FOOT_TOP_INSET) * u
        val topLight =
            Path().apply {
                moveTo(centre - halfTop, top + FOOT_TOP_DROP * u)
                lineTo(centre + halfTop, top + FOOT_TOP_DROP * u)
            }
        val recessShade = CassettePalette.RECESS_SHADE.dimmed(night)
        val recessLight = CassettePalette.RECESS_LIGHT.dimmed(night)
        val holeRim = recessLight.scaled(HOLE_ALPHA)
        val hole = CassettePalette.HOLE.dimmed(night)
        val edge = CassettePalette.FOOT_EDGE.dimmed(night)
        val slot = CassetteLayout.HEAD_SLOT_WIDTH * u to CassetteLayout.HEAD_SLOT_HEIGHT * u
        val slotCentre = Offset(centre, h - CassetteLayout.HEAD_SLOT_UP * u)
        val screw = screwPainter(Offset(centre, h - CassetteLayout.FOOT_SCREW_UP * u), night)

        fun DrawScope.drawHole(
            at: Offset,
            side: Float,
        ) {
            drawCircle(holeRim, side * u / 2f, Offset(at.x, at.y + HOLE_LIFT * u))
            drawCircle(hole, side * u / 2f, at)
        }
        return {
            translate(top = -FOOT_LIP * u) { drawPath(foot, recessShade) }
            drawPath(foot, face)
            if (plastic != null) clipPath(foot) { drawObjectGrain(ObjectGrain.PLASTIC, plastic, clip = null, night = night) }
            drawPath(foot, edge, style = Stroke(line))
            drawPath(topLight, recessLight, style = Stroke(line))
            for (side in SIDES) {
                drawHole(Offset(centre + side * CassetteLayout.CAPSTAN_X * u, h - CassetteLayout.CAPSTAN_UP * u), CassetteLayout.CAPSTAN)
                drawHole(Offset(centre + side * CassetteLayout.GUIDE_X * u, h - CassetteLayout.GUIDE_UP * u), CassetteLayout.GUIDE_HOLE)
            }
            val corner = CornerRadius(SLOT_CORNER * u)
            val slotRect =
                Rect(
                    slotCentre.x - slot.first / 2f,
                    slotCentre.y - slot.second / 2f,
                    slotCentre.x + slot.first / 2f,
                    slotCentre.y + slot.second / 2f,
                )
            drawRoundRect(holeRim, slotRect.topLeft.plus(Offset(0f, HOLE_LIFT * u)), Size(slot.first, slot.second), corner)
            drawRoundRect(hole, slotRect.topLeft, Size(slot.first, slot.second), corner)
            screw()
        }
    }

    // ---- The screws ----

    private fun CacheDrawScope.screwsPainter(night: Boolean): DrawScope.() -> Unit {
        val w = size.width
        val h = size.height
        val inset = CassetteLayout.SCREW_INSET * w / 100f
        val painters =
            listOf(Offset(inset, inset), Offset(w - inset, inset), Offset(inset, h - inset), Offset(w - inset, h - inset))
                .map { screwPainter(it, night) }
        return { painters.forEach { it() } }
    }

    /** A cross-slotted screw sunk in its moulded seat, centred on [centre]. */
    private fun CacheDrawScope.screwPainter(
        centre: Offset,
        night: Boolean,
    ): DrawScope.() -> Unit {
        val u = size.width / 100f
        val side = CassetteLayout.SCREW * u
        val radius = side / 2f
        val ring = max(SCREW_RING * u, SCREW_RING_MIN_DP * density)
        val slot = max(SCREW_SLOT_WIDTH * u, SCREW_SLOT_MIN_DP * density)
        val length = side * SCREW_SLOT_LENGTH
        val head =
            Brush.radialGradient(
                listOf(CassettePalette.SCREW_LIGHT.dimmed(night), CassettePalette.SCREW_DARK.dimmed(night)),
                center = Offset(centre.x - radius + SCREW_LIGHT_X * side, centre.y - radius + SCREW_LIGHT_Y * side),
                radius = side * SCREW_RAMP,
            )
        val seatLight = CassettePalette.RECESS_LIGHT.dimmed(night)
        val seatShade = CassettePalette.RECESS_SHADE.dimmed(night)
        val ringInk = CassettePalette.SCREW_RING.dimmed(night)
        val slotInk = CassettePalette.SCREW_SLOT.dimmed(night)
        return {
            drawCircle(seatLight, radius, Offset(centre.x, centre.y + SCREW_LIFT * u))
            drawCircle(seatShade, radius, Offset(centre.x, centre.y - SCREW_LIFT * u))
            drawCircle(head, radius, centre)
            drawCircle(ringInk, radius - ring / 2f, centre, style = Stroke(ring))
            drawRect(slotInk, Offset(centre.x - length / 2f, centre.y - slot / 2f), Size(length, slot))
            drawRect(slotInk, Offset(centre.x - slot / 2f, centre.y - length / 2f), Size(slot, length))
        }
    }
}
