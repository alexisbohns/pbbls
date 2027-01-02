package app.pbbls.android.core.ui.cloth

import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.cloth.ClothPiece
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.designsystem.PebblesTheme
import kotlin.math.roundToInt

/** What is seen until the picture is ready: the flat cloth, or nothing, and the picture fades in. */
enum class ClothAwaited { FLAT, NOTHING }

private const val FADE_MS = 350

/** What shows of a picture drawn [size] pixels large: a shader whose opacity alone counts, or null for all of it. */
fun interface ClothMask {
    fun over(size: IntSize): Shader?
}

/**
 * The picture under [over], both in the paint: HWUI ignored a layer drawn `DstIn` on the Pixel 8, so no layer is
 * used.
 */
private fun DrawScope.drawMasked(
    image: ImageBitmap,
    size: IntSize,
    over: Shader,
) {
    val picture = BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    picture.setLocalMatrix(Matrix().apply { setScale(size.width / image.width.toFloat(), size.height / image.height.toFloat()) })
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = ComposeShader(picture, over, PorterDuff.Mode.DST_IN) }
    drawContext.canvas.nativeCanvas.drawRect(0f, 0f, size.width.toFloat(), size.height.toFloat(), paint)
}

/** The last picture shown, and what it is of. Not a state: it is read when something else has changed. */
private class Held {
    var job: ClothJob? = null
    var image: ImageBitmap? = null
}

/**
 * A piece of cloth as its kept picture: `ClothView` of the iPhone. The layout box is the cloth's own, and the picture
 * runs past it by the piece's pad, where the shadow falls: no parent may clip it. While the picture is [awaited], the
 * flat cloth or nothing; the flat cloth too when it cannot be drawn. By day or by night, the former picture stays until
 * the other is drawn.
 *
 * Laid left to right whatever the language, and silent for TalkBack: whoever lays it out says the names.
 *
 * [mask] is asked at each drawing of the picture for what shows of it; null, all of it does, with no shader and no
 * layer. It is read in the draw phase.
 */
@Composable
fun ClothImage(
    piece: ClothPiece,
    modifier: Modifier = Modifier,
    awaited: ClothAwaited = ClothAwaited.FLAT,
    mask: ClothMask? = null,
) {
    val pictures = LocalClothPictures.current
    val density = LocalDensity.current.density
    val night = PebblesTheme.spine.colors.isNight
    val job = remember(piece, density, night) { ClothJob(piece, density, night) }
    LaunchedEffect(pictures, job) { pictures.ask(job).collect {} }

    // Between two sessions, nothing passes: a new one holds nothing.
    val held = remember(pictures, pictures.era) { Held() }
    // Memory is looked at here, so that a picture it has is there at the first frame.
    val picture = pictures.peek(job)
    val ready = (picture as? ClothPicture.Ready)?.image
    SideEffect {
        if (ready != null) {
            held.job = job
            held.image = ready
        }
    }
    // The same cloth by the other light: everything is in its place. Anything else never passes for it.
    val isSame = held.job?.let { it.piece == job.piece && it.density == job.density } == true
    // Not for a cloth that cannot be drawn: its flat shape is then all there is to show.
    val former = held.image.takeIf { isSame && picture != ClothPicture.Failed }
    val shown = ready ?: former

    val isHidden = awaited == ClothAwaited.NOTHING && shown == null && picture != ClothPicture.Failed
    val fade = remember { Animatable(if (isHidden) 0f else 1f) }
    LaunchedEffect(isHidden) {
        if (isHidden) fade.snapTo(0f) else fade.animateTo(1f, tween(FADE_MS, easing = EaseOut))
    }

    Layout(
        content = {
            val layer = Modifier.graphicsLayer { alpha = fade.value }
            when {
                // At its own size: the picture's pixels are the screen's, up to three a point.
                shown != null ->
                    Canvas(layer) {
                        val grown = density / job.density
                        val into = IntSize((shown.width * grown).roundToInt(), (shown.height * grown).roundToInt())
                        val over = mask?.over(into)
                        if (over == null) drawImage(shown, dstSize = into) else drawMasked(shown, into, over)
                    }
                !isHidden -> ClothFlat(piece, night, layer)
            }
        },
        modifier = modifier.clearAndSetSemantics {},
    ) { measurables, _ ->
        val width = piece.width.dp.roundToPx()
        val height = piece.height.dp.roundToPx()
        val pad = piece.pad.dp.roundToPx()
        val cloth = measurables.map { it.measure(Constraints.fixed(width + 2 * pad, height + 2 * pad)) }
        // Not placeRelative: right to left, the cloth does not turn over.
        layout(width, height) { cloth.forEach { it.place(-pad, -pad) } }
    }
}
