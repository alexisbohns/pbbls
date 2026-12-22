package app.pbbls.android.features.path.spine.daytag

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.em
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.designsystem.objects.DayTagPalette
import app.pbbls.android.core.designsystem.objects.DayTagType
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.logic.ObjectGrain

private val SHADOWS =
    listOf(
        ObjectShadowLayer(opacity = 0.4f, radius = ObjectShadowLayer.CONTACT_RADIUS, y = 0.5f),
        ObjectShadowLayer(opacity = 0.45f, radius = 1.2f, y = 1.0f),
        ObjectShadowLayer(opacity = 0.35f, radius = 3.5f, x = 0.5f, y = 2.8f, inset = 1f),
    )

// In ems of the face's size.
private const val PAD_TOP = 0.42f
private const val PAD_BOTTOM = 0.38f
private const val PAD_SIDE = 0.95f
private const val DRIFT = 0.03f
private const val SLANT = 0.16f
private const val INK_LOW = 0.72

/**
 * A strip of paper fed through the typewriter, then cut out with scissors (iOS `TypedTag`): Courier Prime struck harder
 * on some keys than others, each a hair off the line, the ink spreading a little into the paper and the ribbon worn where
 * the paper's tooth shows through. The strip has the shared paper grain, a lit top edge, its cut edge, and lies a little
 * askew.
 */
@Composable
internal fun TypedTag(
    tag: TagText,
    marks: DayTagMarks,
    degrees: Float,
    night: Boolean,
    onDraw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val paper = rememberObjectGrain(ObjectGrain.PAPER)
    val em = with(density) { tag.size.toPx() }
    val keys =
        remember(tag, density) {
            val style = tag.style.copy(letterSpacing = 0.em)
            DayTagWords.letters(tag.words).map { measurer.line(it, style) }
        }
    val pitch = DayTagType.tracking(DayTagStyle.TYPED) * em
    val line = keys.maxOfOrNull { it.size.height }?.toFloat() ?: em
    val width = keys.fold(0f) { sum, key -> sum + key.advance } + pitch * (keys.size - 1) + 2 * PAD_SIDE * em
    val height = line + (PAD_TOP + PAD_BOTTOM) * em
    val room = DayTagRoom.room(width / density.density, height / density.density, degrees, SHADOWS)

    TagSheet(width, height, degrees, room, onDraw, modifier) {
        val shape = CutTapeShape(marks.cuts(SLANT * em)).path(size, this)
        val drifts = marks.drifts(keys.size, DRIFT * em, salt = 2uL)
        val inks = marks.inks(keys.size, INK_LOW)
        val bleeds = inks.map { bleed(DayTagPalette.RIBBON_BLACK.copy(alpha = 0.4f * it.toFloat()), 0.025f * em) }
        val strip = Brush.verticalGradient(listOf(DayTagPalette.STRIP_TOP.dimmed(night), DayTagPalette.STRIP_BOTTOM.dimmed(night)))
        val lit = Size(size.width, 0.5f * density.density)
        val edge = Stroke(0.5f * density.density)
        val ribbon = Paint()
        return@TagSheet {
            drawObjectCastShadows(shape, SHADOWS, density.density, night)
            clipPath(shape) {
                drawRect(strip)
                paper?.let { drawObjectGrain(ObjectGrain.PAPER, it, clip = null, night = night) }
                drawRect(DayTagPalette.STRIP_LIGHT.dimmed(night), size = lit)
            }
            drawPath(shape, DayTagPalette.STRIP_EDGE, style = edge)
            // The keys in a group of their own, so the worn ribbon lets the paper's tooth through the ink, and only there.
            drawIntoCanvas { it.saveLayer(size.toRect(), ribbon) }
            var x = PAD_SIDE * em
            for ((index, key) in keys.withIndex()) {
                drawText(
                    key,
                    color = DayTagPalette.RIBBON_BLACK.copy(alpha = inks[index].toFloat()),
                    topLeft = Offset(x, PAD_TOP * em + drifts[index]),
                    shadow = bleeds[index],
                )
                x += key.advance + pitch
            }
            paper?.let { drawTagTooth(it, DayTagPalette.STRIP_TOP, 0.6f, BlendMode.SrcAtop) }
            drawIntoCanvas { it.restore() }
        }
    }
}
