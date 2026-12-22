package app.pbbls.android.features.path.spine.daytag

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.em
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.designsystem.objects.DayTagPalette
import app.pbbls.android.core.designsystem.objects.DayTagType
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import kotlin.math.max

/** Contact, near and deep: a strip of plastic a hair off the page. */
private val SHADOWS =
    listOf(
        ObjectShadowLayer(opacity = 0.5f, radius = ObjectShadowLayer.CONTACT_RADIUS, y = 0.6f),
        ObjectShadowLayer(opacity = 0.55f, radius = 1.6f, x = 0.3f, y = 1.4f),
        ObjectShadowLayer(opacity = 0.45f, radius = 4.5f, x = 0.8f, y = 3.6f, inset = 1.2f),
    )

// In ems of the face's size.
private const val PAD_TOP = 0.34f
private const val PAD_BOTTOM = 0.3f
private const val PAD_SIDE = 0.8f
private const val DRIFT = 0.045f
private const val SLANT = 0.2f

/**
 * The label maker's tape (iOS `EmbossedTag`): Space Mono Bold capitals pressed up through black plastic, whitened where
 * the die stretched it, each in the die's faint square, a hair off the line. The tape has a gloss along its top, a rolled
 * edge at its foot, the plastic's tooth, ends cut by the maker's scissors, and lies a little askew. At night a lit rim
 * keeps it off the dark ground.
 */
@Composable
internal fun EmbossedTag(
    tag: TagText,
    marks: DayTagMarks,
    degrees: Float,
    night: Boolean,
    onDraw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val tooth = rememberObjectGrain(ObjectGrain.PLASTIC)
    val em = with(density) { tag.size.toPx() }
    // Each letter is set alone, so the die's pitch is the space between them, not the face's own tracking.
    val letters =
        remember(tag, density) {
            val style = tag.style.copy(letterSpacing = 0.em)
            DayTagWords.letters(tag.words).map { measurer.line(it, style) }
        }
    val pitch = DayTagType.tracking(DayTagStyle.EMBOSSED) * em
    val line = letters.maxOfOrNull { it.size.height }?.toFloat() ?: em
    val width = letters.fold(0f) { sum, letter -> sum + letter.advance } + pitch * (letters.size - 1) + 2 * PAD_SIDE * em
    val height = line + (PAD_TOP + PAD_BOTTOM) * em
    val room = DayTagRoom.room(width / density.density, height / density.density, degrees, SHADOWS)

    TagSheet(width, height, degrees, room, onDraw, modifier) {
        val shape = CutTapeShape(marks.cuts(SLANT * em)).path(size, this)
        val drifts = marks.drifts(letters.size, DRIFT * em, salt = 1uL)
        val plastic = Brush.verticalGradient(*DayTagPalette.TAPE_STOPS.toTypedArray())
        // The gloss along the top.
        val gloss =
            Brush.verticalGradient(
                listOf(DayTagPalette.TAPE_GLOSS, DayTagPalette.TAPE_GLOSS.copy(alpha = 0f)),
                startY = 0f,
                endY = size.height * 0.45f,
            )
        val lit = 0.5f * density.density
        val rolled = max(0.04f * em, 0.6f * density.density)
        val rim = Stroke(0.7f * density.density)
        val face = Brush.verticalGradient(listOf(DayTagPalette.LETTER_TOP, DayTagPalette.LETTER_BOTTOM))
        val haze = bleed(DayTagPalette.LETTER_HAZE, 0.07f * em)
        return@TagSheet {
            drawObjectCastShadows(shape, SHADOWS, density.density, night)
            clipPath(shape) {
                drawRect(plastic)
                // The plastic's tooth: the shared plastic tile, light on black.
                tooth?.let { drawTagTooth(it, DayTagPalette.TAPE_TOOTH, 0.07f) }
                drawRect(gloss)
                drawRect(DayTagPalette.TAPE_EDGE_LIGHT, size = Size(size.width, lit))
                drawRect(DayTagPalette.TAPE_EDGE_DARK, Offset(0f, size.height - rolled), Size(size.width, rolled))
            }
            if (night) drawPath(shape, DayTagPalette.TAPE_NIGHT_RIM, style = rim)
            var x = PAD_SIDE * em
            for ((index, letter) in letters.withIndex()) {
                raised(letter, Offset(x, PAD_TOP * em + drifts[index]), em, face, haze)
                x += letter.advance + pitch
            }
        }
    }
}

/**
 * One raised letter: the die's square, the haze of stretched plastic, the shade below and after, the lit edge above and
 * before, and the whitened face. Each draw names its shadow: the text's paint keeps the last one it was given.
 */
private fun DrawScope.raised(
    letter: TextLayoutResult,
    at: Offset,
    em: Float,
    face: Brush,
    haze: Shadow,
) {
    drawRoundRect(
        DayTagPalette.DIE_PLATE,
        topLeft = at + Offset(-0.02f * em, -0.08f * em),
        size = Size(letter.advance + 0.04f * em, letter.size.height + 0.16f * em),
        cornerRadius = CornerRadius(0.06f * em),
    )
    drawText(letter, color = Color.Transparent, topLeft = at, shadow = haze)
    drawText(letter, color = DayTagPalette.LETTER_SHADE, topLeft = at + Offset(0.045f * em, 0.06f * em), shadow = Shadow.None)
    drawText(letter, color = DayTagPalette.LETTER_LIGHT, topLeft = at + Offset(-0.03f * em, -0.04f * em), shadow = Shadow.None)
    // The alpha is named too: a brush keeps the paint's last one, the lit edge's half.
    drawText(letter, brush = face, topLeft = at, alpha = 1f, shadow = Shadow.None)
}
