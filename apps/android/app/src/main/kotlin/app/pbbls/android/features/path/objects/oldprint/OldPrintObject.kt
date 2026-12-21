package app.pbbls.android.features.path.objects.oldprint

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.core.designsystem.objects.OldPrintPalette
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.forms.ObjectFrame
import app.pbbls.android.features.path.objects.forms.ObjectGrainLayer
import app.pbbls.android.features.path.objects.forms.ObjectPeopleLine
import app.pbbls.android.features.path.objects.forms.ObjectPhoto
import app.pbbls.android.features.path.objects.forms.ObjectPhotoLook
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.forms.ObjectWords
import app.pbbls.android.features.path.objects.forms.PebbleInkStamp
import app.pbbls.android.features.path.objects.forms.PebbleMark
import app.pbbls.android.features.path.objects.forms.PebbleMarkGeometry
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.objectAutoSize
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.forms.objectRaster
import app.pbbls.android.features.path.objects.forms.rememberSoulsOnly
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import java.time.ZoneId
import kotlin.math.max

/**
 * `old-print`: the old print (port of iOS `OldPrintObject`, board g6 "le cadre noir"). A silver photograph on white paper,
 * held in the negative's black frame, whose foot carries the film edge (the day, then the date and time in mono); in the
 * margin under it the title in mono, the people as their marks with their names and the emotion, and the pebble as an ink
 * stamp on the trailing side. A photo, or no old print ([MomentObjectSpec.needs]).
 *
 * One composable at every size, in units of the print's width ([OldPrintLayout]). Cost at rest: one hardware layer
 * ([objectRaster]) holding the paper's gradient and its grain tile, a lit top edge, the frame and its hairline, the silver
 * photo (its grayscale and contrast are one colour matrix, its tone a multiply over it) with the same grain tile, a sheen, a vignette and a
 * hairline over it, the edge's three runs, the margin's text, the stamp's one ink layer (multiplied) and the paper's three
 * cast shadows, composited once. The layer takes the room the shadows reach, so nothing is clipped. No timer, no animation.
 *
 * The film edge is a physical marking: it never mirrors. The text the app writes follows the layout direction, and the
 * stamp sits in the trailing corner of the margin.
 */
internal object OldPrintObject : MomentObject {
    override val spec: MomentObjectSpec = MomentObjects.OLD_PRINT

    override fun aspect(snapshot: MomentObjectSnapshot): Float = OldPrintLayout.aspect(snapshot.photoRatio)

    /** The instant's three, a hair shallower (the board's `.op`). */
    private val SHADOWS =
        listOf(
            ObjectShadowLayer(opacity = 0.8f, radius = 0.1f, y = 0.17f),
            ObjectShadowLayer(opacity = 0.33f, radius = 0.65f, y = 0.66f),
            ObjectShadowLayer(opacity = 1f, radius = 3.65f, y = 4.4f, inset = 3.3f),
        )

    private const val HAIRLINE = 0.2f
    private const val FRAME_HAIRLINE = 0.15f
    private const val HAIRLINE_MIN_DP = 0.5f
    private const val FRAME_HAIRLINE_MIN_DP = 0.4f

    /** The paper's gradient runs from a third of the way across at the top to two thirds at the bottom. */
    private const val PAPER_FROM = 0.33f
    private const val PAPER_TO = 0.67f

    /** The sheen across the picture: from a fifth of the way across at the top to four fifths at the bottom, gone by 0.4. */
    private const val SHEEN_FROM = 0.2f
    private const val SHEEN_TO = 0.8f
    private const val SHEEN_END = 0.4f

    /** The vignette's centre, where it starts to darken, and its reach, in the picture's size. */
    private const val VIGNETTE_FROM = 0.62f
    private const val VIGNETTE_REACH = 0.72f

    private const val EDGE_WEIGHT = 500

    private const val TITLE_WEIGHT = 600
    private const val TITLE_MIN_SCALE = 0.75f
    private const val EMOTION_WEIGHT = 400
    private const val LINE_GAP = 0.9f
    private const val PEOPLE_EMOTION_GAP = 1.6f
    private const val STACKED_GAP = 0.6f

    @Composable
    override fun Draw(
        snapshot: MomentObjectSnapshot,
        width: Dp,
        context: MomentObjectContext,
        modifier: Modifier,
    ) {
        ObjectFrame {
            val resources = LocalResources.current
            val locale = LocalConfiguration.current.locales[0]
            val zone = remember { ZoneId.systemDefault() }
            val night = PebblesTheme.spine.colors.isNight
            val u = width / 100
            // A title that takes two lines never ends on a lone word, as Apple's line breaker has it.
            val title = remember(snapshot, locale) { ObjectWords.bindingTail(ObjectWords.title(snapshot, resources, locale)) }
            // "· joyful" under a titled moment; none when the title is already the emotion's name.
            val emotion =
                remember(snapshot, locale) {
                    if (ObjectWords.isTitled(snapshot)) {
                        snapshot.emotion?.let { "· " + ObjectWords.emotionName(it, resources).lowercase(locale) }
                    } else {
                        null
                    }
                }
            val edge = remember(snapshot.happenedAt, zone, locale) { OldPrintLayout.edge(snapshot.happenedAt, zone, locale) }
            val modelName = stringResource(spec.displayName)
            // Everything the sentence reads, so the landing's recompositions (one a frame) do not make it again.
            val label =
                remember(snapshot, context.soulsById, context.soulOrder, locale, zone, modelName) {
                    ObjectSpeech.label(
                        modelName = modelName,
                        snapshot = snapshot,
                        soulNames = context.soulsById.mapValues { it.value.name },
                        soulOrder = context.soulOrder,
                        resources = resources,
                        locale = locale,
                        carries = false,
                        namedInFull = OldPrintLayout.NAMED_IN_FULL,
                        dateLocale = locale,
                        zone = zone,
                    )
                }
            // The shadows fall past the print: the layer takes their room, the layout does not.
            val room = remember(u) { ObjectShadowLayer.room(SHADOWS, u.value) }
            val ratio = ObjectSizes.clampedRatio(snapshot.photoRatio)
            Box(
                modifier
                    .size(width, width / aspect(snapshot))
                    .objectImage(label)
                    .objectRaster(room),
            ) {
                Paper(u, night)
                Frame(u, night, ratio)
                Photo(snapshot, context, u, ratio, night)
                EdgeMarkings(u, ratio, edge)
                Margin(snapshot, context, u, ratio, title, emotion)
            }
        }
    }

    // ---- The paper ----

    /** The cast shadows behind, then the sheet: its gradient, its grain, its lit top edge, clipped to its corners. */
    @Composable
    private fun Paper(
        u: Dp,
        night: Boolean,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val unit = u.toPx()
                    val corner = CornerRadius(OldPrintLayout.PAPER_CORNER * unit)
                    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, corner)) }
                    onDrawBehind { drawObjectCastShadows(shape, SHADOWS, unit, night) }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(u * OldPrintLayout.PAPER_CORNER))
                    .drawWithCache {
                        val paper = paperBrush(size, night)
                        onDrawBehind { drawRect(paper) }
                    },
            ) {
                ObjectGrainLayer(ObjectGrain.PAPER, night, Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val line = max(HAIRLINE * u.toPx(), HAIRLINE_MIN_DP * density)
                        drawRect(OldPrintPalette.EDGE_LIGHT.dimmed(night), Offset.Zero, Size(size.width, line))
                    },
                )
            }
        }
    }

    /** The paper at 160°: lighter at the top, a faint turn to the bottom. Built once per size, not per draw. */
    private fun paperBrush(
        size: Size,
        night: Boolean,
    ): Brush =
        Brush.linearGradient(
            colorStops =
                arrayOf(
                    0f to OldPrintPalette.PAPER_TOP.dimmed(night),
                    0.5f to OldPrintPalette.PAPER.dimmed(night),
                    1f to OldPrintPalette.PAPER_BOTTOM.dimmed(night),
                ),
            start = Offset(size.width * PAPER_FROM, 0f),
            end = Offset(size.width * PAPER_TO, size.height),
        )

    // ---- The frame and its photo ----

    /** The negative's black frame: 1.5u round the photo on three sides, 4.4u at its foot, with its outer hairline. */
    @Composable
    private fun Frame(
        u: Dp,
        night: Boolean,
        ratio: Float,
    ) {
        Box(
            Modifier
                .offset(u * OldPrintLayout.BORDER, u * OldPrintLayout.BORDER)
                .size(
                    u * (100f - 2 * OldPrintLayout.BORDER),
                    u * (OldPrintLayout.FRAME + OldPrintLayout.PHOTO / ratio + OldPrintLayout.FOOT),
                ).drawWithCache {
                    val unit = u.toPx()
                    val radius = OldPrintLayout.FRAME_CORNER * unit
                    val line = max(FRAME_HAIRLINE * unit, FRAME_HAIRLINE_MIN_DP * density)
                    onDrawBehind {
                        drawRoundRect(OldPrintPalette.FRAME.dimmed(night), cornerRadius = CornerRadius(radius))
                        // `strokeBorder`: the hairline lies inside the shape.
                        drawRoundRect(
                            OldPrintPalette.FRAME_LINE,
                            Offset(line / 2f, line / 2f),
                            Size(size.width - line, size.height - line),
                            CornerRadius(max(radius - line / 2f, 0f)),
                            Stroke(line),
                        )
                    }
                },
        )
    }

    /** The silver photo, cut to its corners, 4.7u from the print's top and sides, with a hairline round it. */
    @Composable
    private fun Photo(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
        ratio: Float,
        night: Boolean,
    ) {
        val inset = u * (OldPrintLayout.BORDER + OldPrintLayout.FRAME)
        Box(
            Modifier
                .offset(inset, inset)
                .size(u * OldPrintLayout.PHOTO, u * (OldPrintLayout.PHOTO / ratio))
                .clip(RoundedCornerShape(u * OldPrintLayout.PHOTO_CORNER))
                .background(OldPrintPalette.PHOTO_BED)
                .drawWithCache {
                    val line = max(FRAME_HAIRLINE * u.toPx(), FRAME_HAIRLINE_MIN_DP * density)
                    val radius = max(OldPrintLayout.PHOTO_CORNER * u.toPx() - line / 2f, 0f)
                    val sheen = sheenBrush(size)
                    val vignette = vignetteBrush(size)
                    onDrawWithContent {
                        drawContent()
                        drawRect(sheen)
                        drawVignette(vignette)
                        drawRoundRect(
                            OldPrintPalette.PHOTO_EDGE,
                            Offset(line / 2f, line / 2f),
                            Size(size.width - line, size.height - line),
                            CornerRadius(radius),
                            Stroke(line),
                        )
                    }
                },
        ) {
            snapshot.photoPath?.let {
                ObjectPhoto(it, ratio, ObjectPhotoLook.SILVER, context.photos, Modifier.fillMaxWidth())
            }
            ObjectGrainLayer(ObjectGrain.PAPER, night, Modifier.fillMaxSize())
        }
    }

    /** The faint sheen across the picture: from the top left, gone by two fifths of the way. */
    private fun sheenBrush(size: Size): Brush =
        Brush.linearGradient(
            colorStops = arrayOf(0f to OldPrintPalette.SHEEN, SHEEN_END to OldPrintPalette.SHEEN.copy(alpha = 0f)),
            start = Offset(size.width * SHEEN_FROM, 0f),
            end = Offset(size.width * SHEEN_TO, size.height),
        )

    /** The vignette's circle, to be drawn through a vertical squash into the picture's ellipse. */
    private fun vignetteBrush(size: Size): Brush =
        Brush.radialGradient(
            colorStops = arrayOf(VIGNETTE_FROM to OldPrintPalette.VIGNETTE.copy(alpha = 0f), 1f to OldPrintPalette.VIGNETTE),
            center = Offset(size.width / 2f, size.height / 2f),
            radius = VIGNETTE_REACH * size.width,
        )

    /** The vignette: an ellipse 0.72 of the picture's width and height across, centred. */
    private fun DrawScope.drawVignette(brush: Brush) {
        val centre = Offset(size.width / 2f, size.height / 2f)
        val squash = size.height / size.width
        // A circle drawn through a vertical squash is the ellipse; the rect is the picture's, un-squashed.
        scale(1f, squash, pivot = centre) {
            drawRect(brush, topLeft = Offset(0f, centre.y - centre.y / squash), size = Size(size.width, size.height / squash))
        }
    }

    // ---- The film edge ----

    /**
     * The film edge, printed light in the frame's foot: a physical marking, laid left to right whatever the layout
     * direction. The three runs share the foot with a unit between them at least, and are set smaller (down to 0.7) when
     * they do not fit, as iOS shrinks them.
     */
    @Composable
    private fun EdgeMarkings(
        u: Dp,
        ratio: Float,
        edge: OldPrintLayout.Edge,
    ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val natural = with(density) { (u * OldPrintLayout.EDGE).toSp() }
        val runs = remember(edge) { listOf(edge.leading, edge.centre, edge.trailing) }
        // What the three runs share: the box's width less the inset on each side.
        val room = u * (100f - 2 * OldPrintLayout.BORDER - 2 * OldPrintLayout.EDGE_INSET)
        // The box is placed in the print's own direction (its offset is symmetric); only its content is pinned.
        Box(
            Modifier
                .offset(u * OldPrintLayout.BORDER, u * (OldPrintLayout.BORDER + OldPrintLayout.FRAME + OldPrintLayout.PHOTO / ratio))
                .size(u * (100f - 2 * OldPrintLayout.BORDER), u * OldPrintLayout.FOOT),
        ) {
            val size =
                remember(edge, natural, room, density) {
                    val style = ObjectType.mono(natural, EDGE_WEIGHT)
                    val widths =
                        runs.map {
                            measurer
                                .measure(it, style, softWrap = false, maxLines = 1)
                                .size.width
                                .toFloat()
                        }
                    val gap = with(density) { (u * OldPrintLayout.EDGE_GAP).toPx() }
                    natural * OldPrintLayout.edgeScale(widths, gap, with(density) { room.toPx() })
                }
            val style = ObjectType.mono(size, EDGE_WEIGHT)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = u * OldPrintLayout.EDGE_INSET),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (run in runs) {
                        Text(
                            run,
                            style = style,
                            color = OldPrintPalette.EDGE_INK,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    // ---- The margin ----

    /** The writing and the stamp, centred in the 17u under the frame, clipped to it. */
    @Composable
    private fun Margin(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
        ratio: Float,
        title: String,
        emotion: String?,
    ) {
        val stampWidth = u * OldPrintLayout.STAMP_WIDTH
        Row(
            Modifier
                .offset(y = u * (OldPrintLayout.BORDER + OldPrintLayout.FRAME + OldPrintLayout.PHOTO / ratio + OldPrintLayout.FOOT))
                .fillMaxWidth()
                .padding(horizontal = u * OldPrintLayout.BORDER)
                .height(u * OldPrintLayout.MARGIN)
                .clipToBounds()
                .padding(horizontal = u * OldPrintLayout.TEXT_SIDE),
            horizontalArrangement = Arrangement.spacedBy(u * OldPrintLayout.STAMP_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The writing reads the souls only: the landing changes the context every frame and must not reach its text.
            Writing(snapshot, rememberSoulsOnly(context), u, title, emotion, Modifier.weight(1f))
            PebbleMark(
                sealed = snapshot.hasPebble,
                room = PebbleMarkGeometry.frame(stampWidth, snapshot.valence),
                landing = context.markLanding,
            ) {
                PebbleInkStamp(snapshot.valence, snapshot.glyph, context.palette, snapshot.stoneSeed, stampWidth)
            }
        }
    }

    @Composable
    private fun People(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
        modifier: Modifier = Modifier,
    ) {
        val density = LocalDensity.current
        ObjectPeopleLine(
            snapshot = snapshot,
            context = context,
            namedInFull = OldPrintLayout.NAMED_IN_FULL,
            markSide = u * OldPrintLayout.MARK,
            nameStyle = ObjectType.caps(with(density) { (u * OldPrintLayout.NAMES).toSp() }, OldPrintLayout.NAMES_TRACKING),
            ink = OldPrintPalette.PEOPLE,
            modifier = modifier,
            uppercase = true,
            maxLines = 1,
        )
    }

    @Composable
    private fun Feeling(
        emotion: String,
        u: Dp,
        modifier: Modifier = Modifier,
    ) {
        val size: TextUnit = with(LocalDensity.current) { (u * OldPrintLayout.EMOTION).toSp() }
        Text(
            emotion,
            modifier = modifier,
            // "· joy" reads as it is written (the dot first) in a right-to-left layout, as iOS sets it.
            style = ObjectType.mono(size, EMOTION_WEIGHT).merge(TextStyle(textDirection = TextDirection.Content)),
            color = OldPrintPalette.EMOTION,
            maxLines = 1,
        )
    }

    /** Squeezed by a full margin, the title shrinks to 0.75, then truncates. */
    @Composable
    private fun Title(
        title: String,
        u: Dp,
        lines: Int,
    ) {
        val size = with(LocalDensity.current) { (u * OldPrintLayout.TITLE).toSp() }
        // SwiftUI orders a title's bidi runs by its own first strong letter (a digit or a quote first does not make it
        // right to left), and sets its lines on the layout's leading side whatever its language.
        val leading = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
        Text(
            title,
            style = ObjectType.mono(size, TITLE_WEIGHT).merge(TextStyle(textDirection = TextDirection.Content, textAlign = leading)),
            color = OldPrintPalette.TITLE,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            autoSize = objectAutoSize(size, TITLE_MIN_SCALE),
        )
    }

    private enum class Probe { PEOPLE_AND_EMOTION }

    /**
     * The title, then the people with the emotion on their line when it fits; when it does not, the emotion goes under
     * them and the title keeps one line, so the margin never overflows (two title lines, the people and the emotion's
     * own line would pass its 17u). Only the people's row decides: the title never tips the choice.
     */
    @Composable
    private fun Writing(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
        title: String,
        emotion: String?,
        modifier: Modifier,
    ) {
        if (emotion == null) {
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(u * LINE_GAP)) {
                Title(title, u, lines = 2)
                People(snapshot, context, u)
            }
            return
        }
        SubcomposeLayout(modifier) { constraints ->
            val probe =
                subcompose(Probe.PEOPLE_AND_EMOTION) {
                    Row(horizontalArrangement = Arrangement.spacedBy(u * PEOPLE_EMOTION_GAP)) {
                        People(snapshot, context, u, Modifier.alignByBaseline())
                        Feeling(emotion, u, Modifier.alignByBaseline())
                    }
                }.map { it.measure(Constraints()) }
            val fits = probe.maxOf { it.width } <= constraints.maxWidth
            val width = constraints.maxWidth
            // The height is free: the text measures at its own, and the margin clips what passes it.
            val free = Constraints(minWidth = width, maxWidth = width)
            val placeables =
                subcompose(fits) {
                    if (fits) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(u * LINE_GAP)) {
                            Title(title, u, lines = 2)
                            Row(horizontalArrangement = Arrangement.spacedBy(u * PEOPLE_EMOTION_GAP)) {
                                People(snapshot, context, u, Modifier.alignByBaseline())
                                Feeling(emotion, u, Modifier.alignByBaseline())
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(u * LINE_GAP)) {
                            Title(title, u, lines = 1)
                            Column(verticalArrangement = Arrangement.spacedBy(u * STACKED_GAP)) {
                                People(snapshot, context, u)
                                Feeling(emotion, u)
                            }
                        }
                    }
                }.map { it.measure(free) }
            layout(width, placeables.maxOf { it.height }) { placeables.forEach { it.place(0, 0) } }
        }
    }
}
