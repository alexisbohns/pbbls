package app.pbbls.android.features.path.spine.daytag

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import app.pbbls.android.core.designsystem.objects.DayTagPalette
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.features.path.objects.forms.ObjectInsets
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.drawSoftShadow
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.logic.ObjectGrain

private val SHADOWS =
    listOf(
        ObjectShadowLayer(opacity = 0.35f, radius = ObjectShadowLayer.CONTACT_RADIUS, y = 0.4f),
        ObjectShadowLayer(opacity = 0.3f, radius = 1.2f, y = 0.9f),
    )

// In ems of the face's size.
private const val PAD_TOP = 0.12f
private const val PAD_BOTTOM = 0.2f
private const val PAD_SIDE = 0.8f
private const val LEG = 0.56f
private const val OUTSET = 0.12f

/**
 * A small card written by hand in the app's own hand, held on the page by four black paper photo corners, as in an album
 * with black pages and tissue (iOS `CornersTag`). The card has the shared paper grain and lies flat and square; each
 * corner is a pocket of black paper whose mouth catches the light and casts a hairline shade on the card. At night the
 * corners lighten to hold on the ground.
 */
@Composable
internal fun CornersTag(
    tag: TagText,
    night: Boolean,
    onDraw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val paper = rememberObjectGrain(ObjectGrain.PAPER)
    val em = with(density) { tag.size.toPx() }
    val words = remember(tag, density) { measurer.line(tag.words, tag.style) }
    val width = words.advance + 2 * PAD_SIDE * em
    val height = words.size.height + (PAD_TOP + PAD_BOTTOM) * em
    // The corners stick out past the card.
    val out = OUTSET * em / density.density + 1f
    val room = ObjectShadowLayer.room(SHADOWS, u = 1f, extra = ObjectInsets(out, out, out, out))

    TagSheet(width, height, degrees = 0f, room, onDraw, modifier) {
        val dp = density.density
        val card = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(dp))) }
        val stock = Brush.verticalGradient(listOf(DayTagPalette.CARD_TOP.dimmed(night), DayTagPalette.CARD_BOTTOM.dimmed(night)))
        val edge = Stroke(0.5f * dp)
        val corners = Corner.entries.map { Pocket(it, size, em, dp, night) }
        return@TagSheet {
            drawObjectCastShadows(card, SHADOWS, dp, night)
            clipPath(card) {
                drawRect(stock)
                paper?.let { drawObjectGrain(ObjectGrain.PAPER, it, clip = null, night = night) }
            }
            drawPath(card, DayTagPalette.CARD_EDGE, style = edge)
            drawText(words, color = DayTagPalette.PEN_INK, topLeft = Offset(PAD_SIDE * em, PAD_TOP * em))
            for (pocket in corners) {
                drawSoftShadow(pocket.shade)
                drawPath(pocket.paper, pocket.fill)
                drawPath(pocket.mouth, DayTagPalette.CORNER_FOLD, style = pocket.fold)
            }
        }
    }
}

/** One photo corner over a card of [card] px: its black paper, its mouth and the shade it casts, built once. */
private class Pocket(
    corner: Corner,
    card: Size,
    em: Float,
    dp: Float,
    night: Boolean,
) {
    private val leg = LEG * em
    private val origin =
        Offset(
            if (corner == Corner.TOP_START || corner == Corner.BOTTOM_START) -OUTSET * em else card.width - leg + OUTSET * em,
            if (corner == Corner.TOP_START || corner == Corner.TOP_END) -OUTSET * em else card.height - leg + OUTSET * em,
        )
    val paper = shape(corner, mouthOnly = false, dp)
    val mouth = shape(corner, mouthOnly = true, dp)
    val fill =
        Brush.linearGradient(
            listOf(
                if (night) DayTagPalette.CORNER_NIGHT_TOP else DayTagPalette.CORNER_TOP,
                if (night) DayTagPalette.CORNER_NIGHT_BOTTOM else DayTagPalette.CORNER_BOTTOM,
            ),
            start = origin,
            end = origin + Offset(leg, leg),
        )
    val shade = SoftShadow(paper, DayTagPalette.CORNER_SHADE, sigma = 0.6f * dp, dx = 0.2f * dp, dy = 0.5f * dp)
    val fold = Stroke(0.6f * dp)

    private fun shape(
        corner: Corner,
        mouthOnly: Boolean,
        dp: Float,
    ): Path =
        Path().apply {
            addPath(PhotoCornerShape(corner, mouthOnly).path(Size(leg, leg), Density(dp)), origin)
        }
}
