package app.pbbls.android.features.path.objects.tag

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.core.designsystem.objects.TagPalette
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.forms.LaidStone
import app.pbbls.android.features.path.objects.forms.ObjectPeopleLine
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.PebbleMark
import app.pbbls.android.features.path.objects.forms.PebbleMarkGeometry
import app.pbbls.android.features.path.objects.forms.PebbleMarkNoise
import app.pbbls.android.features.path.objects.forms.PebbleMarkWear
import app.pbbls.android.features.path.objects.forms.ShownLines
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.boundedLines
import app.pbbls.android.features.path.objects.forms.drawInkWear
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.drawSoftShadow
import app.pbbls.android.features.path.objects.forms.inkFade
import app.pbbls.android.features.path.objects.forms.multiplied
import app.pbbls.android.features.path.objects.forms.objectAutoSize
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.forms.rememberSoulsOnly
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The tag's kraft card (port of iOS `TagCard`, board f2), drawn upright in its own frame and turned by [TagObject]: the
 * card with its shoulders, gradient and the shared fibre and kraft grain; the reinforcing ring and the metal eyelet; the
 * real stone laid on it ([LaidStone]: its own shadow, no ring, never clipped); the struck date, the title in the app's
 * hand, the people, two lines of the note and the struck emotion. Measures in tag units, `t` dp each. Drawn inside the
 * object's one raster; no state, no image of its own. The card's physical parts are drawn left to right (the caller pins
 * it); the words follow the reader's direction.
 */
internal object TagCard {
    /** The board's lift: the contact line, the near shadow and the deep fall, in tag units. */
    val SHADOWS =
        listOf(
            ObjectShadowLayer(opacity = 1f, radius = 0.15f, y = 0.34f),
            ObjectShadowLayer(opacity = 0.47f, radius = 2f, y = 2.8f),
            ObjectShadowLayer(opacity = 0.5f, radius = 4f, x = 1.1f, y = 7f, inset = 2f),
        )

    /** The grain lies on the card at 85 %: iOS's `.opacity(0.85)` rides each layer. */
    private const val GRAIN_STRENGTH = 0.85f

    // The ring and the eyelet, in the shares of their own size iOS draws them with.
    private const val RING_FLAT = 0.6f
    private const val RING_LINE = 0.3f
    private const val RING_LINE_MIN_DP = 0.5f
    private const val RING_SHADOW_SIGMA = 0.3f
    private const val RING_SHADOW_Y = 0.3f
    private const val EYELET_SHADOW_Y = 0.35f
    private const val GLINT_FROM = 0.62f
    private const val GLINT_TO = 0.8f
    private const val GLINT_LINE = 0.12f
    private const val GLINT_INSET = 0.08f
    private val EYELET_STOPS = floatArrayOf(0f, 0.425f, 0.45f, 0.575f, 0.7f, 0.925f, 1f)

    // The words, in tag units.
    private const val STAMP_GAP = 5f
    private const val STAMP_RULE = 0.8f
    private const val STAMP_PAD_V = 2.3f
    private const val STAMP_PAD_H = 2.8f
    private const val STAMP_TRACKING = 0.06f
    private const val STAMP_WEIGHT = 700
    private const val STAMP_OPACITY = 0.85f
    private const val TITLE_GAP = 2.6f
    private const val TITLE_LINES = 3
    private const val TITLE_MIN_SCALE = 0.75f
    private const val TITLE_LINE_HEIGHT = 1.26f
    private const val STAMP_LINE_HEIGHT = 1.28f
    private val TITLE_STEP = 0.05.sp
    private const val EXCERPT_GAP = 3.4f
    private const val EXCERPT_LINES = 2
    private const val PEOPLE_LINES = 2
    private const val FOOT_GAP = 1.5f
    private const val EMOTION_OPACITY = 0.8f

    /** A long strike wears finer than a pebble: the same noise again, tiled at three times the strike's height, at this strength. */
    private const val FINE_WEAR_HEIGHT = 3
    private const val FINE_WEAR_STRENGTH = 0.55f
    private const val QUARTER = 4

    /** The card: a rectangle with its two top corners cut, from 25 % and 75 % of the width down to 11 % of the height. */
    fun path(size: Size): Path =
        Path().apply {
            val inset = TagAssembly.SHOULDER_INSET * size.width
            val drop = TagAssembly.SHOULDER_DROP * size.height
            moveTo(inset, 0f)
            lineTo(size.width - inset, 0f)
            lineTo(size.width, drop)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            lineTo(0f, drop)
            close()
        }

    /**
     * The stone's width: [TagAssembly.STONE_WIDTH] tag units, narrowed so a tall stone stays above the words
     * ([TagAssembly.STONE_HEIGHT]), rounded down to an even number of dp (at least 2), so the lit stone's cache holds one
     * picture per size step, not one per width. [t] is one tag unit in dp.
     */
    fun stoneWidth(
        t: Float,
        valence: Valence,
    ): Float {
        val frame = PebbleMarkGeometry.frame(Dp(1f), valence)
        val aspect = frame.width.value / frame.height.value
        // Its longest side in the room it has: worked out as such, or a rounding takes a whole dp from it.
        val fitted = min(TagAssembly.STONE_WIDTH * max(1f, 1f / aspect), TagAssembly.STONE_HEIGHT * max(1f, aspect))
        val longest = max(2f, floor(fitted * t))
        return StoneGeometry.widthFor(valence.sizeGroup, Dp(longest)).value
    }

    /**
     * The card at [t] dp a tag unit, [direction] for its words only. A moment with no pebble lays no stone and keeps its
     * room (its snapshot's valence is neutral medium), so the stone later lands in its place.
     */
    @Composable
    fun Draw(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        title: String,
        emotion: String?,
        stamp: Pair<String, String>,
        t: Dp,
        direction: LayoutDirection,
        night: Boolean,
        modifier: Modifier = Modifier,
    ) {
        val fibre = rememberObjectGrain(ObjectGrain.FIBRE)
        val kraft = rememberObjectGrain(ObjectGrain.KRAFT)
        Box(
            modifier.drawWithCache {
                val unit = size.width / 100f
                val shape = path(size)
                val kraftBrush =
                    Brush.linearGradient(
                        listOf(TagPalette.KRAFT_TOP.dimmed(night), TagPalette.KRAFT_BOTTOM.dimmed(night)),
                        start = Offset(size.width * 0.45f, 0f),
                        end = Offset(size.width * 0.55f, size.height),
                    )
                val eyelet = Eyelet(unit, density, size.width / 2f, TagAssembly.EYELET_TOP * unit, night)
                onDrawBehind {
                    drawObjectCastShadows(shape, SHADOWS, unit, night)
                    drawPath(shape, kraftBrush)
                    fibre?.let { drawObjectGrain(ObjectGrain.FIBRE, it, shape, night, GRAIN_STRENGTH) }
                    kraft?.let { drawObjectGrain(ObjectGrain.KRAFT, it, shape, night, GRAIN_STRENGTH) }
                    with(eyelet) { draw() }
                }
            },
        ) {
            val width = stoneWidth(t.value, snapshot.valence)
            PebbleMark(
                sealed = snapshot.hasPebble,
                room = PebbleMarkGeometry.frame(Dp(width), snapshot.valence),
                landing = context.markLanding,
                modifier = Modifier.align(Alignment.TopCenter).offset(y = t * TagAssembly.STONE_TOP),
            ) {
                LaidStone(snapshot.valence, snapshot.pebbleId, context.families, snapshot.glyph, Dp(width))
            }
            // The words read only the souls: the landing changes the context every frame, and must not reach them.
            Words(snapshot, rememberSoulsOnly(context), title, emotion, stamp, t, direction)
        }
    }

    // ---- The ring and the eyelet ----

    /** The reinforcing ring and the metal eyelet through it, centred at ([cx], [cy]) px, with their brushes made once. */
    private class Eyelet(
        private val unit: Float,
        density: Float,
        private val cx: Float,
        private val cy: Float,
        night: Boolean,
    ) {
        private val ring = TagAssembly.RING * unit
        private val eye = TagAssembly.EYELET * unit
        private val centre = Offset(cx, cy)
        private val ringFill =
            Brush.radialGradient(
                colorStops =
                    arrayOf(
                        0f to TagPalette.RING_LIGHT.dimmed(night),
                        RING_FLAT to TagPalette.RING_LIGHT.dimmed(night),
                        1f to TagPalette.RING_DARK.dimmed(night),
                    ),
                center = centre,
                radius = ring / 2f,
            )

        // The minimum is iOS's half a point: dp here, so it is scaled to this screen's pixels.
        private val ringLine = max(RING_LINE * unit, RING_LINE_MIN_DP * density)
        private val ringHighlight =
            Brush.linearGradient(
                listOf(TagPalette.RING_HIGHLIGHT.dimmed(night), TagPalette.RING_HIGHLIGHT.copy(alpha = 0f).dimmed(night)),
                start = Offset(cx, cy - ring / 2f),
                end = centre,
            )
        private val metal =
            Brush.radialGradient(
                colorStops =
                    EYELET_STOPS
                        .zip(
                            listOf(
                                TagPalette.EYELET_HOLE,
                                TagPalette.EYELET_HOLE,
                                TagPalette.EYELET_LIP,
                                TagPalette.EYELET_BARREL,
                                TagPalette.EYELET_RIM,
                                TagPalette.EYELET_FLANGE,
                                TagPalette.EYELET_EDGE,
                            ).map { it.dimmed(night) },
                        ).toTypedArray(),
                center = centre,
                radius = eye / 2f,
            )
        private val glint =
            Brush.sweepGradient(
                colorStops =
                    arrayOf(
                        0f to TagPalette.EYELET_GLINT.copy(alpha = 0f),
                        GLINT_FROM to TagPalette.EYELET_GLINT.dimmed(night),
                        GLINT_TO to TagPalette.EYELET_GLINT.copy(alpha = 0f),
                        1f to TagPalette.EYELET_GLINT.copy(alpha = 0f),
                    ),
                center = centre,
            )
        private val ringShadow =
            SoftShadow(circle(ring / 2f), TagPalette.RING_SHADOW.dimmed(night), RING_SHADOW_SIGMA * unit, 0f, RING_SHADOW_Y * unit)
        private val eyeletShadow =
            SoftShadow(circle(eye / 2f), TagPalette.EYELET_SHADOW.dimmed(night), RING_SHADOW_SIGMA * unit, 0f, EYELET_SHADOW_Y * unit)
        private val ringStroke = Stroke(ringLine)
        private val glintLine = GLINT_LINE * eye
        private val glintStroke = Stroke(glintLine)

        private fun circle(radius: Float) = Path().apply { addOval(Rect(centre, radius)) }

        fun DrawScope.draw() {
            drawSoftShadow(ringShadow)
            drawCircle(ringFill, ring / 2f, centre)
            // `strokeBorder`: the line lies inside the circle.
            drawCircle(ringHighlight, ring / 2f - ringLine / 2f, centre, style = ringStroke)
            drawSoftShadow(eyeletShadow)
            drawCircle(metal, eye / 2f, centre)
            // The light catches the flange's upper side.
            drawCircle(glint, eye / 2f - GLINT_INSET * eye - glintLine / 2f, centre, style = glintStroke)
        }
    }

    // ---- The words ----

    /** The date struck in a two-cell box, a little askew, the ink worn. */
    @Composable
    private fun DateStamp(
        stamp: Pair<String, String>,
        t: Dp,
        wear: PebbleMarkWear,
        noise: ImageBitmap,
        modifier: Modifier,
    ) {
        val textSize = with(LocalDensity.current) { (t * TagAssembly.STAMP).toSp() }
        val style =
            ObjectType
                .mono(textSize, STAMP_WEIGHT)
                .merge(
                    TextStyle(
                        letterSpacing = STAMP_TRACKING.em,
                        textDirection = TextDirection.Content,
                        // iOS rounds the mono line up: 1.28 of its size, nothing trimmed.
                        lineHeight = STAMP_LINE_HEIGHT.em,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                    ),
                )
        val rule = t * STAMP_RULE
        val shown = remember { listOf(ShownLines(), ShownLines()) }
        Row(
            modifier
                .graphicsLayer { rotationZ = TagAssembly.STAMP_TILT }
                .struck(wear, noise, STAMP_OPACITY)
                .drawWithCache {
                    val line = rule.toPx()
                    val stroke = Stroke(line)
                    onDrawWithContent {
                        drawContent()
                        // `strokeBorder` in the ink: a box with a rule between its two cells.
                        drawRect(
                            TagPalette.BERRY,
                            Offset(line / 2f, line / 2f),
                            Size(this.size.width - line, this.size.height - line),
                            style = stroke,
                        )
                    }
                },
        ) {
            for ((index, words) in listOf(stamp.first, stamp.second).withIndex()) {
                Text(
                    words,
                    modifier =
                        Modifier
                            .drawWithCache {
                                val line = rule.toPx()
                                onDrawWithContent {
                                    drawContent()
                                    if (index == 0) {
                                        val x = if (layoutDirection == LayoutDirection.Ltr) this.size.width - line else 0f
                                        drawRect(TagPalette.BERRY, Offset(x, 0f), Size(line, this.size.height))
                                    }
                                }
                            }.padding(vertical = t * STAMP_PAD_V, horizontal = t * STAMP_PAD_H)
                            // Held to the line it shows, inside the padding and the rule: a locale's own digits (Arabic,
                            // Burmese) fall to a taller face and must not grow the box or push the words under it.
                            .boundedLines(shown[index], STAMP_LINE_HEIGHT, ObjectType.MONO_ASCENT),
                    style = style,
                    color = TagPalette.BERRY,
                    maxLines = 1,
                    softWrap = false,
                    onTextLayout = { shown[index].result = it },
                )
            }
        }
    }

    /**
     * Ink struck on kraft: worn as the pebble's ink stamp is (the shared postmark noise under the moment's wear), then
     * once more, tiled finer, as a rubber's grain wears a long strike; multiplied into the card at [opacity]. The wear is
     * laid over the ink in white inside a multiplied layer, as the pebble's ink stamp does: HWUI refuses a `DstOut` cut
     * inside an offscreen layer.
     */
    private fun Modifier.struck(
        wear: PebbleMarkWear,
        noise: ImageBitmap,
        opacity: Float,
    ): Modifier =
        drawWithCache {
            val w = size.width
            val h = size.height
            val bounds = Rect(0f, 0f, w, h)
            val fade = inkFade(wear, w, h)
            val layer =
                Paint().apply {
                    blendMode = BlendMode.Multiply
                    alpha = opacity
                }
            val side = max(1, (FINE_WEAR_HEIGHT * h).toInt())
            onDrawWithContent {
                multiplied(bounds, layer) {
                    this@onDrawWithContent.drawContent()
                    drawInkWear(wear, noise, fade, w, h)
                    var x = -(wear.quadrant * side / QUARTER)
                    while (x < w) {
                        drawImage(
                            noise,
                            dstOffset = IntOffset(x, ((h - side) / 2f).toInt()),
                            dstSize = IntSize(side, side),
                            alpha = FINE_WEAR_STRENGTH,
                        )
                        x += side
                    }
                }
            }
        }

    /**
     * The date, the title, the people, two lines of the note and the emotion, in one column laid out as iOS's `VStack`
     * lays them out by priority: the date, the emotion and the people (`fixedSize` vertically on iOS) keep their size, the
     * note keeps its lines, and the title gives way (a smaller size, then fewer lines, then an ellipsis); a spacer of at
     * least 1.5 pushes the emotion to the foot.
     */
    @Composable
    private fun Words(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        title: String,
        emotion: String?,
        stamp: Pair<String, String>,
        t: Dp,
        direction: LayoutDirection,
    ) {
        val density = LocalDensity.current
        val shown = remember { ShownLines() }
        val wear = remember(snapshot.stoneSeed) { PebbleMarkWear(snapshot.stoneSeed) }
        val noise = remember(snapshot.stoneSeed) { PebbleMarkNoise.image(snapshot.stoneSeed) }
        // The struck ink is one modifier, kept: the landing recomposes the card every frame and must not rebuild its cache.
        val struckEmotion = remember(wear, noise) { Modifier.struck(wear, noise, EMOTION_OPACITY) }

        fun sp(units: Float): TextUnit = with(density) { (t * units).toSp() }
        // SwiftUI sets a text's lines on the layout's leading side, whatever its language, and orders its runs by its content.
        val leading = if (direction == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
        val content = TextDirection.Content
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Layout(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            start = t * TagAssembly.TEXT_LEADING,
                            end = t * TagAssembly.TEXT_TRAILING,
                            top = t * TagAssembly.TEXT_TOP,
                            bottom = t * TagAssembly.TEXT_BOTTOM,
                        ),
                content = {
                    DateStamp(stamp, t, wear, noise, Modifier.layoutId(STAMP_ID))
                    val titleSize = sp(TagAssembly.TITLE)
                    Text(
                        title,
                        // Held to the lines it shows: another script's taller line must not push the people and the note down.
                        modifier = Modifier.layoutId(TITLE_ID).boundedLines(shown, TITLE_LINE_HEIGHT, ObjectType.HAND_ASCENT),
                        style =
                            ObjectType.hand(titleSize).merge(
                                TextStyle(
                                    textDirection = content,
                                    textAlign = leading,
                                    // The hand on its font's own line (1.26 of its size, measured on iOS), nothing trimmed.
                                    lineHeight = TITLE_LINE_HEIGHT.em,
                                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                                ),
                            ),
                        color = TagPalette.TITLE,
                        maxLines = TITLE_LINES,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { shown.result = it },
                        // As fine a grid as the hand asks (a step of 0.05sp), landing on the full size.
                        autoSize =
                            objectAutoSize(
                                titleSize,
                                TITLE_MIN_SCALE,
                                ceil(
                                    titleSize.value * (1f - TITLE_MIN_SCALE) / TITLE_STEP.value,
                                ).toInt(),
                            ),
                    )
                    ObjectPeopleLine(
                        snapshot = snapshot,
                        context = context,
                        namedInFull = TagAssembly.NAMED_IN_FULL,
                        markSide = t * TagAssembly.MARK,
                        nameStyle =
                            ObjectType
                                .caps(sp(TagAssembly.NAMES), TagAssembly.NAMES_TRACKING)
                                .merge(TextStyle(textAlign = leading)),
                        ink = TagPalette.PEOPLE,
                        modifier = Modifier.layoutId(PEOPLE_ID),
                        uppercase = true,
                        maxLines = PEOPLE_LINES,
                    )
                    snapshot.excerpt?.let { excerpt ->
                        Text(
                            excerpt,
                            modifier = Modifier.layoutId(EXCERPT_ID),
                            style =
                                ObjectType
                                    .print(sp(TagAssembly.EXCERPT), italic = true)
                                    .merge(TextStyle(textDirection = content, textAlign = leading)),
                            color = TagPalette.EXCERPT,
                            maxLines = EXCERPT_LINES,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    emotion?.let { name ->
                        Text(
                            name,
                            modifier = Modifier.layoutId(EMOTION_ID).then(struckEmotion),
                            style =
                                ObjectType
                                    .caps(sp(TagAssembly.EMOTION), TagAssembly.EMOTION_TRACKING)
                                    .merge(TextStyle(textDirection = content, textAlign = TextAlign.Center)),
                            color = TagPalette.BERRY,
                            maxLines = 1,
                        )
                    }
                },
            ) { measurables, constraints ->
                val unit = t.toPx()
                val width = constraints.maxWidth
                val height = constraints.maxHeight

                fun find(id: String) = measurables.firstOrNull { it.layoutId == id }
                val stampPlaced = checkNotNull(find(STAMP_ID)).measure(Constraints())
                val emotionPlaced = find(EMOTION_ID)?.measure(Constraints(minWidth = width, maxWidth = width))
                val peoplePlaced = find(PEOPLE_ID)?.measure(Constraints(maxWidth = width))

                // The strongest claims first: the date and the emotion, then the people (iOS sets them `fixedSize` vertically:
                // they are never squeezed, whatever the title). Each is measured once.
                val stampBlock = stampPlaced.height + (STAMP_GAP * unit).toInt()
                val foot = (emotionPlaced?.height ?: 0) + (FOOT_GAP * unit).toInt()
                var room = max(0, height - stampBlock - foot - (peoplePlaced?.height ?: 0))

                // The note keeps its lines, then the title takes what is left and gives way: a smaller size down to 0.75, then
                // fewer lines, then one with an ellipsis. It is never given less than one line at the smallest size.
                val excerptGap = (EXCERPT_GAP * unit).toInt()
                val titleGap = (TITLE_GAP * unit).toInt()
                val titleLeast = (TagAssembly.TITLE * TITLE_MIN_SCALE * TITLE_LINE_HEIGHT * unit).toInt() + titleGap
                val excerptPlaced =
                    find(EXCERPT_ID)?.measure(Constraints(maxWidth = width, maxHeight = max(0, room - titleLeast - excerptGap)))
                if (excerptPlaced != null) room -= excerptPlaced.height + excerptGap
                val titlePlaced =
                    checkNotNull(find(TITLE_ID)).measure(Constraints(maxWidth = width, maxHeight = max(0, room - titleGap)))

                layout(width, height) {
                    var y = 0
                    stampPlaced.placeRelative(0, y)
                    y += stampBlock
                    titlePlaced.placeRelative(0, y)
                    y += titlePlaced.height + titleGap
                    peoplePlaced?.let {
                        it.placeRelative(0, y)
                        y += it.height
                    }
                    excerptPlaced?.let { it.placeRelative(0, y + excerptGap) }
                    emotionPlaced?.placeRelative(0, height - emotionPlaced.height)
                }
            }
        }
    }

    private const val STAMP_ID = "stamp"
    private const val TITLE_ID = "title"
    private const val PEOPLE_ID = "people"
    private const val EXCERPT_ID = "excerpt"
    private const val EMOTION_ID = "emotion"
}
