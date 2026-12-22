package app.pbbls.android.features.path.card.block

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.objects.forms.ObjectGrainSet
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.drawSoftShadow
import app.pbbls.android.features.path.objects.logic.ObjectGrain

/*
 * The pebble block's moulded pulp (port of iOS `PulpHollow.swift`): the raised slab, the hollows pressed into it and
 * the figures cut into a hollow. The light comes from the physical top left in every language, so nothing here reads
 * the layout direction. Flat fills and one blur under the slab, every path built in a `drawWithCache`.
 */

/** The block's shapes: the slab and the cells are rounded rectangles, the stone's hollow an oval, a seal's a circle. */
internal enum class PulpShape {
    SLAB,
    CELL,
    OVAL,
    ROUND,
    ;

    /** This shape in [bounds] taken [inset] px in on every side. */
    fun path(
        bounds: Rect,
        inset: Float,
        density: Density,
    ): Path {
        val rect = bounds.deflate(inset)
        return Path().apply {
            when (this@PulpShape) {
                SLAB -> addRoundRect(rounded(rect, PebbleBlockLayout.BOX_RADIUS, inset, density))
                CELL -> addRoundRect(rounded(rect, PebbleBlockLayout.HOLLOW_RADIUS, inset, density))
                OVAL, ROUND -> addOval(rect)
            }
        }
    }

    private fun rounded(
        rect: Rect,
        radius: Dp,
        inset: Float,
        density: Density,
    ): RoundRect = RoundRect(rect, CornerRadius((with(density) { radius.toPx() } - inset).coerceAtLeast(0f)))
}

/** The width of a hollow's and the slab's lit and shadowed edges. */
private val EDGE = 1.dp

/** How far an engraved figure's floor sits under its wall, and the lit lip under the floor. */
private val FLOOR_DROP = 0.9.dp
private val LIP_DROP = 1.6.dp

private const val SHADOW_BLACK = 0x000000L

/** Three fills of one shape: the far edge's colour, the near (top left) edge's over it, and the face inset by the edge. */
private class Relief(
    shape: PulpShape,
    size: Size,
    density: Density,
    private val near: Color,
    private val far: Color,
    private val face: Color,
) {
    val edge = with(density) { EDGE.toPx() }
    val outline = shape.path(size.toRect(), 0f, density)
    private val inner = shape.path(size.toRect(), edge, density)

    fun draw(scope: DrawScope) =
        with(scope) {
            clipPath(outline) {
                drawPath(outline, far)
                translate(-edge, -edge) { drawPath(outline, near) }
                drawPath(inner, face)
            }
        }
}

/**
 * Presses this node's bounds into the pulp as a hollow of [shape]: the shade along its top and left inner edges (the
 * wall facing the light is in shadow), the lip along the bottom and right ones, behind the content.
 */
internal fun Modifier.pulpHollow(
    shape: PulpShape,
    pulp: PulpPalette,
): Modifier =
    drawWithCache {
        val relief = Relief(shape, size, this, pulp.color(pulp.shade), pulp.color(pulp.lip), pulp.color(pulp.hollow))
        onDrawBehind { relief.draw(this) }
    }

/** [pulpHollow], held across recompositions so its paths are built once per size. */
@Composable
internal fun Modifier.rememberPulpHollow(
    shape: PulpShape,
    pulp: PulpPalette,
): Modifier = then(remember(shape, pulp) { Modifier.pulpHollow(shape, pulp) })

/**
 * The block's raised slab behind its content: a soft static drop shadow, the pulp face with the lip on its top and left
 * edges and the shade on the others, and the shared fibre [grain]. A null grain draws a flat slab.
 */
internal fun Modifier.pulpSlab(
    pulp: PulpPalette,
    grain: ObjectGrainSet?,
    night: Boolean,
): Modifier =
    drawWithCache {
        val relief = Relief(PulpShape.SLAB, size, this, pulp.color(pulp.lip), pulp.color(pulp.shade), pulp.color(pulp.face))
        val shadow =
            SoftShadow(
                path = relief.outline,
                color =
                    ObjectMaterials.hex(
                        SHADOW_BLACK,
                        if (night) PebbleBlockLayout.SHADOW_OPACITY_NIGHT else PebbleBlockLayout.SHADOW_OPACITY_DAY,
                    ),
                sigma = PebbleBlockLayout.SHADOW_RADIUS.toPx(),
                dx = 0f,
                dy = PebbleBlockLayout.SHADOW_Y.toPx(),
            )
        onDrawBehind {
            drawSoftShadow(shadow)
            relief.draw(this)
            grain?.let { drawObjectGrain(ObjectGrain.FIBRE, it, relief.outline, night) }
        }
    }

/**
 * A figure cut into the pulp, lit from above: its top wall in shadow, its floor in the groove tone a step lower, and a
 * lit lip under its foot. Three flat copies of what [draw] paints in one colour.
 */
internal inline fun DrawScope.engrave(
    pulp: PulpPalette,
    draw: DrawScope.(Color) -> Unit,
) {
    translate(top = lipDrop()) { draw(pulp.color(pulp.lip)) }
    draw(pulp.color(pulp.wall))
    translate(top = floorDrop()) { draw(pulp.color(pulp.groove)) }
}

internal fun DrawScope.lipDrop(): Float = LIP_DROP.toPx()

internal fun DrawScope.floorDrop(): Float = FLOOR_DROP.toPx()
