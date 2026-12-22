package app.pbbls.android.features.path.spine.daytag

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import app.pbbls.android.core.designsystem.objects.DayTagPalette
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.logic.ObjectGrain

// In ems of the face's size.
private const val PAD_SIDE = 0.75f
private const val PAD_CUT = 0.06f
private const val TEAR = 0.13f
private const val TEETH = 6

/**
 * A piece of masking tape torn off the roll and written on with a felt pen (iOS `MaskingTag`): crêpe paper with the
 * shared fibre grain, straight factory edges along its length, both ends torn in the day's own zigzag, the ink spreading
 * a little into the crêpe. Translucent by day, so the ground shows through; denser by night. It lies flat (a faint edge
 * shade, no lift) and askew.
 */
@Composable
internal fun MaskingTag(
    tag: TagText,
    marks: DayTagMarks,
    degrees: Float,
    night: Boolean,
    onDraw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val fibre = rememberObjectGrain(ObjectGrain.FIBRE)
    val em = with(density) { tag.size.toPx() }
    val words = remember(tag, density) { measurer.line(tag.words, tag.style) }
    val top = if (night) DayTagPalette.MASKING_NIGHT_TOP else DayTagPalette.MASKING_TOP
    val bottom = if (night) DayTagPalette.MASKING_NIGHT_BOTTOM else DayTagPalette.MASKING_BOTTOM
    // The tape lets the ground through, and so casts that much less.
    val shadows = listOf(ObjectShadowLayer(opacity = 0.25f * top.alpha, radius = 0.6f, y = 0.4f))
    val width = words.advance + 2 * PAD_SIDE * em
    // A strip a hair narrower than the pen's line.
    val height = words.size.height - 2 * PAD_CUT * em
    val room = DayTagRoom.room(width / density.density, height / density.density, degrees, shadows)

    TagSheet(width, height, degrees, room, onDraw, modifier) {
        val dp = density.density
        val shape =
            TornTapeShape(
                leading = marks.tear(TEETH, TEAR * em, salt = 1uL),
                trailing = marks.tear(TEETH, TEAR * em, salt = 2uL),
            ).path(size, this)
        val crepe = Brush.verticalGradient(listOf(top.dimmed(night), bottom.dimmed(night)))
        val edge = Size(size.width, 0.5f * dp)
        val spread = bleed(DayTagPalette.FELT_INK.copy(alpha = 0.35f), 0.02f * em)
        return@TagSheet {
            drawObjectCastShadows(shape, shadows, dp, night)
            clipPath(shape) {
                drawRect(crepe)
                fibre?.let { drawObjectGrain(ObjectGrain.FIBRE, it, clip = null, night = night) }
                drawRect(DayTagPalette.MASKING_EDGE.dimmed(night), size = edge)
                drawRect(DayTagPalette.MASKING_EDGE.dimmed(night), Offset(0f, size.height - edge.height), edge)
            }
            drawText(words, color = DayTagPalette.FELT_INK, topLeft = Offset(PAD_SIDE * em, -PAD_CUT * em), shadow = spread)
        }
    }
}
