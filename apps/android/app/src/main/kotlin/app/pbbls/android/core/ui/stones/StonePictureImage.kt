package app.pbbls.android.core.ui.stones

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.emotionsOf
import app.pbbls.android.core.data.stones.EXTENT
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.StoneOutline
import app.pbbls.android.core.ui.render.stone.rememberStoneOutline
import app.pbbls.android.core.ui.render.stone.stoneBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

/** The square a sign is drawn in, its own units. */
private const val SIGN_SIDE = 200f

/** Every stroke of it, in the same units: a silhouette has no room for finer ones. As on the web. */
private const val SIGN_STROKE = 9f

/** What that square takes of the stone's longest side. As on the web. */
private const val SIGN_SHARE = 0.42f

/** How long a stone hidden until drawn takes to fade in. */
private const val FADE_MS = 350

/** More than any screen: what is on it always comes before what is not, like the next week's page. As on the web. */
private const val OFF_SCREEN = 100_000f

/** How far out of the window a stone is still asked for, on every side. As on the web. */
private val NEAR = 800.dp

/**
 * A pebble as its stone: the flat silhouette until the picture is there, then the picture, at once, as on the web. The
 * silhouette stays, with the pebble's sign, when the stone cannot be drawn.
 *
 * The layout box is the outline's, [width] wide, and never changes. The picture is larger, for the stone's shadow, and
 * is drawn past the box: no parent may clip it. [width] alone says how large the stone is; `inputs.displayed` only says
 * which picture to ask for, so a caller may animate the width without having a stone drawn at every step.
 *
 * The picture is asked for, and held, only while the box is within [NEAR] of the window: a list may compose all its rows.
 * A picture still in memory is there from the first frame, and as soon as the stone comes back.
 *
 * [scale] is read when the layer is drawn, never in composition. Decorative: the caller's [modifier] carries the label
 * and the click. [lit], once it has an image, is drawn in place of the stone's own picture, and only while that one is there.
 *
 * With [hiddenUntilDrawn], nothing is seen before the picture, not even the silhouette, and the picture fades in: one
 * that memory has at the first frame is there at once. A stone that cannot be drawn fades in as its silhouette.
 */
@Composable
fun StonePictureImage(
    inputs: StoneInputs,
    size: ValenceSizeGroup,
    polarity: ValencePolarity,
    width: Dp,
    modifier: Modifier = Modifier,
    scale: () -> Float = { 1f },
    lit: LitImage? = null,
    hiddenUntilDrawn: Boolean = false,
) {
    val pictures = LocalStonePictures.current
    val window = LocalWindowInfo.current
    val margin = with(LocalDensity.current) { NEAR.toPx() }
    val outline = rememberStoneOutline(size, polarity)
    val colour = remember(inputs.families) { silhouetteColour(inputs.families) }
    // Read only if the stone fails, which most never do.
    val sign = remember(inputs.strokes) { lazy { signPaths(inputs.strokes) } }

    val job = rememberStoneJob(inputs)
    // A new job starts from its own picture, never from the one before.
    var picture by remember(pictures, job) { mutableStateOf(pictures.peek(job)) }
    val place = remember { StonePlace() }

    val isHidden = hiddenUntilDrawn && picture == StonePicture.Waiting
    val fade = remember(pictures, job) { Animatable(if (isHidden) 0f else 1f) }
    // Only ever upward: a stone back from off screen with its picture is there at once.
    LaunchedEffect(fade, isHidden) { if (!isHidden) fade.animateTo(1f, tween(FADE_MS, easing = EaseOut)) }
    LaunchedEffect(pictures, job) {
        place.isNear.collectLatest { isNear ->
            when (isNear) {
                true -> pictures.ask(job) { place.awayFromMiddle(window.containerSize) }.collect { picture = it }
                false -> picture = StonePicture.Waiting
                null -> Unit
            }
        }
    }

    if (lit != null) {
        LaunchedEffect(lit, pictures, job) {
            snapshotFlow { (picture as? StonePicture.Ready)?.exact == true }.collect { lit.isOverItsPicture = it }
        }
    }

    // On the spot: what is in memory is drawn in the frame that brings the stone back, before the queue answers.
    fun look() {
        if (place.look(window.containerSize, margin)) picture = if (place.isNear.value == true) pictures.peek(job) else StonePicture.Waiting
    }
    // A window that grows brings stones near that have not moved.
    val room = window.containerSize
    LaunchedEffect(room, margin) { look() }

    val box = StoneGeometry.outlineBox(size)
    Canvas(
        modifier
            .stoneBox(size, width)
            .onGloballyPositioned {
                place.coordinates = it
                look()
            }.scaledBy(scale),
    ) {
        val pxPerUnit = this.size.width / box.width
        val middle = Offset(box.width, box.height) * (pxPerUnit / 2)
        val longestSide = maxOf(box.width, box.height) * pxPerUnit
        val alpha = if (hiddenUntilDrawn) fade.value else 1f
        when (val shown = picture) {
            is StonePicture.Ready -> drawPicture(lit?.image?.takeIf { shown.exact } ?: shown.image, middle, longestSide, alpha)
            StonePicture.Waiting -> if (!hiddenUntilDrawn) drawSilhouette(outline, colour, pxPerUnit)
            StonePicture.Failed -> {
                drawSilhouette(outline, colour, pxPerUnit, alpha)
                drawSign(sign.value, middle, longestSide, alpha)
            }
        }
    }
}

/** The picture [StonePictureImage] asks for. */
@Composable
internal fun rememberStoneJob(inputs: StoneInputs): StonePictureJob {
    val density = LocalDensity.current.density
    val night = PebblesTheme.spine.colors.isNight
    return remember(inputs, density, night) { StonePictureJob(inputs, density, night) }
}

/** A stone's picture drawn again as its light leans, in the same square. */
@Stable
class LitImage {
    /** Null until the light has leaned. Read when the stone is drawn: a new one composes nothing. */
    var image: ImageBitmap? by mutableStateOf(null)

    /** The stone's own picture is shown, not one that stands in: a light may take its place. */
    var isOverItsPicture by mutableStateOf(false)
        internal set
}

/**
 * The flat silhouette [StonePictureImage] shows while it waits, alone and grey: a pebble whose emotions are not known
 * yet. It asks for no picture, which would be of another stone, and kept. Same box, same [scale].
 */
@Composable
internal fun GreySilhouette(
    size: ValenceSizeGroup,
    polarity: ValencePolarity,
    width: Dp,
    modifier: Modifier = Modifier,
    scale: () -> Float = { 1f },
) {
    val outline = rememberStoneOutline(size, polarity)
    val colour = remember { silhouetteColour(emptyList()) }
    val box = StoneGeometry.outlineBox(size)
    Canvas(modifier.stoneBox(size, width).scaledBy(scale)) { drawSilhouette(outline, colour, this.size.width / box.width) }
}

/** Read when the layer is drawn: a press changes it at every frame. */
internal fun Modifier.scaledBy(scale: () -> Float): Modifier =
    graphicsLayer {
        scaleX = scale()
        scaleY = scale()
    }

private fun DrawScope.drawSilhouette(
    outline: StoneOutline,
    colour: Color,
    pxPerUnit: Float,
    alpha: Float = 1f,
) = scale(pxPerUnit, Offset.Zero) { drawPath(outline.path, colour, alpha) }

/**
 * The engine draws the outline's box in the middle of the picture, whose side is [EXTENT] times the box's longest. Not
 * mirrored from right to left: nothing here reads the layout's direction.
 */
private fun DrawScope.drawPicture(
    image: ImageBitmap,
    middle: Offset,
    longestSide: Float,
    alpha: Float,
) {
    val wanted = longestSide * EXTENT.toFloat()
    // Within a pixel, only roundings differ: left as it is, the picture stays sharp.
    val side = if (abs(wanted - image.width) <= 1) image.width else wanted.roundToInt()
    drawImage(
        image = image,
        dstOffset = IntOffset((middle.x - side / 2f).roundToInt(), (middle.y - side / 2f).roundToInt()),
        dstSize = IntSize(side, side),
        alpha = alpha,
    )
}

private fun DrawScope.drawSign(
    strokes: List<Path>,
    middle: Offset,
    longestSide: Float,
    alpha: Float,
) {
    val pxPerUnit = SIGN_SHARE * longestSide / SIGN_SIDE
    val style = Stroke(SIGN_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
    withTransform({
        translate(middle.x, middle.y)
        scale(pxPerUnit, pxPerUnit, Offset.Zero)
        translate(-SIGN_SIDE / 2, -SIGN_SIDE / 2)
    }) {
        strokes.forEach { drawPath(it, Color.White, alpha, style = style) }
    }
}

/** The first colour of the main emotion's family; grey, as the stone, when there is none. */
private fun silhouetteColour(families: List<String>): Color {
    val palette = StoneData.PALETTES.getValue(emotionsOf(families).first().slug)
    return EmotionPalette.parseColor(palette.first()) ?: Color.Gray
}

private fun signPaths(strokes: List<SignStroke>): List<Path> =
    strokes.map {
        try {
            PathParser().parsePathString(it.d).toPath()
        } catch (e: IllegalArgumentException) {
            // A stroke nobody can read draws nothing, as everywhere else.
            Path()
        }
    }

/** Where a stone is on screen. Not a Compose state: it changes at every step of a scroll, and nothing is composed for it. */
private class StonePlace {
    var coordinates: LayoutCoordinates? = null

    /** Within reach of the window, where its picture is wanted. Null until it is placed. */
    val isNear = MutableStateFlow<Boolean?>(null)

    /** Looks again, and says whether [isNear] changed. Nothing changes while the stone, or the window, is nowhere. */
    fun look(
        window: IntSize,
        margin: Float,
    ): Boolean {
        val stone = coordinates?.takeIf { it.isAttached } ?: return false
        if (window.width == 0 || window.height == 0) return false
        val now = stone.boundsInWindow(clipBounds = false).overlaps(window.toSize().toRect().inflate(margin))
        if (now == isNear.value) return false
        isNear.value = now
        return true
    }

    /** In pixels, from middle to middle; [OFF_SCREEN] more when none of its box is in the window. Not a number while the stone is nowhere: the queue then takes it last. */
    fun awayFromMiddle(window: IntSize): Float {
        val stone = coordinates?.takeIf { it.isAttached } ?: return Float.NaN
        val bounds = stone.boundsInWindow(clipBounds = false)
        val away = (bounds.center - window.center.toOffset()).getDistance()
        return if (bounds.overlaps(window.toSize().toRect())) away else OFF_SCREEN + away
    }
}
