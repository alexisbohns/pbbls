package app.pbbls.android.features.path.objects.instant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.InstantPalette
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.designsystem.objects.ObjectType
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
import app.pbbls.android.features.path.objects.forms.ShownLines
import app.pbbls.android.features.path.objects.forms.boundedLines
import app.pbbls.android.features.path.objects.forms.boundedMonoLines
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
 * `instant`: the instant print (port of iOS `InstantObject`, board l1 prise 1 "le tampon"). The photo in a matte white
 * frame; in the bottom margin the title in the app's hand, the date in mono and the people as their marks with their
 * names, and the pebble as an ink stamp cut to its silhouette in the trailing corner. An instant is a photo: no photo,
 * no instant ([MomentObjectSpec.needs]).
 *
 * One composable at every size, in units of the print's width ([InstantLayout]). Cost at rest: one hardware layer
 * ([objectRaster]) holding the paper's gradient, its grain tile, four edge lines, the photo with a sheen, a vignette and a
 * hairline over it, the margin's text, the stamp's one ink layer (multiplied) and the paper's three cast shadows,
 * composited once. The layer takes the room the shadows reach, so nothing is clipped. No timer, no animation.
 *
 * The light is physical (the print is lit on its left, whatever the layout direction); the text the app writes follows the
 * layout direction, and the stamp sits in the trailing corner.
 */
internal object InstantObject : MomentObject {
    override val spec: MomentObjectSpec = MomentObjects.INSTANT

    override fun aspect(snapshot: MomentObjectSnapshot): Float = InstantLayout.aspect(snapshot.photoRatio)

    /** The board's three: the contact line, the near shadow and the deep fall with its negative spread. */
    private val SHADOWS =
        listOf(
            ObjectShadowLayer(opacity = 0.8f, radius = 0.1f, y = 0.2f),
            ObjectShadowLayer(opacity = 0.4f, radius = 0.65f, y = 0.7f),
            ObjectShadowLayer(opacity = 1f, radius = 3.65f, y = 4.7f, inset = 3.3f),
        )

    private const val TEXT_GAP = 0.4f
    private const val PEOPLE_TOP = 0.3f
    private const val TITLE_MIN_SCALE = 0.75f

    /** Caveat's own line, as a multiple of its size. */
    private const val TITLE_LINE_HEIGHT = 1.26f
    private const val DATE_MIN_SCALE = 0.8f
    private const val DATE_WEIGHT = 400
    private const val LIP = 0.8f
    private const val HAIRLINE = 0.2f
    private const val HAIRLINE_MIN_DP = 0.5f

    /** The lit and shaded sides are a little fainter than the top and bottom lines. */
    private const val SIDE_EDGE = 0.7f

    /** The sheen at the picture's far corner, against the near one. */
    private const val GLOSS_FAR = 0.35f

    /** The vignette's centre (a little above the middle), where it starts to darken, and its reach, in the picture's width. */
    private const val VIGNETTE_CENTRE = 0.45f
    private const val VIGNETTE_FROM = 0.58f
    private const val VIGNETTE_REACH = 0.72f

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
            val title = remember(snapshot, locale) { ObjectWords.title(snapshot, resources, locale) }
            val date = remember(snapshot.happenedAt, zone, locale) { InstantLayout.dateLine(snapshot.happenedAt, zone, locale) }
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
                        namedInFull = InstantLayout.NAMED_IN_FULL,
                        dateLocale = locale,
                        zone = zone,
                    )
                }
            // The shadows fall past the print: the layer takes their room, the layout does not.
            val room = remember(u) { ObjectShadowLayer.room(SHADOWS, u.value) }
            Box(
                modifier
                    .size(width, width / aspect(snapshot))
                    .objectImage(label)
                    .objectRaster(room),
            ) {
                Paper(u, night)
                Photo(snapshot, context, u)
                // The margin reads the souls only: the landing changes the context every frame and must not reach its text.
                Margin(snapshot, rememberSoulsOnly(context), u, title, date)
                Stamp(snapshot, context, u)
            }
        }
    }

    // ---- The paper ----

    /** The cast shadows behind, then the sheet: its gradient, its grain, its four edge lines, clipped to its corners. */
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
                    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(unit))) }
                    onDrawBehind { drawObjectCastShadows(shape, SHADOWS, unit, night) }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(u))
                    .drawWithCache {
                        val paper = paperBrush(size, night)
                        onDrawBehind { drawRect(paper) }
                    },
            ) {
                ObjectGrainLayer(ObjectGrain.PAPER, night, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().drawBehind { drawEdges(u.toPx(), night) })
            }
        }
    }

    /** The paper at 172°: lighter at the top, a faint turn to the bottom. Built once per size, not per draw. */
    private fun paperBrush(
        size: Size,
        night: Boolean,
    ): Brush =
        Brush.linearGradient(
            colorStops =
                arrayOf(
                    0f to InstantPalette.PAPER_TOP.dimmed(night),
                    0.7f to InstantPalette.PAPER_MIDDLE.dimmed(night),
                    1f to InstantPalette.PAPER_BOTTOM.dimmed(night),
                ),
            start = Offset(size.width * 0.43f, 0f),
            end = Offset(size.width * 0.57f, size.height),
        )

    /** The board's inset light: a lit top edge and left side, a shaded bottom and right side. Pinned left to right. */
    private fun DrawScope.drawEdges(
        unit: Float,
        night: Boolean,
    ) {
        val line = max(HAIRLINE * unit, HAIRLINE_MIN_DP * density)
        val light = InstantPalette.EDGE_LIGHT.dimmed(night)
        val shade = InstantPalette.EDGE_SHADE.dimmed(night)
        drawRect(light, Offset.Zero, Size(size.width, line))
        drawRect(shade, Offset(0f, size.height - line), Size(size.width, line))
        drawRect(light.fade(SIDE_EDGE), Offset.Zero, Size(line, size.height))
        drawRect(shade.fade(SIDE_EDGE), Offset(size.width - line, 0f), Size(line, size.height))
    }

    private fun Color.fade(factor: Float): Color = copy(alpha = alpha * factor)

    // ---- The photo ----

    /**
     * The window cut into the frame: 6u from the top and the sides, 88u wide and `88u / r` tall. The box places it at the
     * start edge and the offset follows the layout direction, so it lies 6u from each side either way.
     */
    @Composable
    private fun Photo(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
    ) {
        val ratio = ObjectSizes.clampedRatio(snapshot.photoRatio)
        Box(
            Modifier
                .offset(u * InstantLayout.BORDER, u * InstantLayout.BORDER)
                .size(u * InstantLayout.WINDOW, u * (InstantLayout.WINDOW / ratio))
                .clipToBounds()
                .background(InstantPalette.PHOTO_BED)
                .drawWithCache {
                    val unit = u.toPx()
                    val line = max(HAIRLINE * unit, HAIRLINE_MIN_DP * density)
                    val gloss = glossBrush(size)
                    val vignette = vignetteBrush(size)
                    val lip = lipBrush(LIP * unit)
                    onDrawWithContent {
                        drawContent()
                        drawRect(gloss)
                        drawVignette(vignette)
                        drawLip(lip, LIP * unit)
                        drawRect(
                            InstantPalette.PHOTO_EDGE,
                            Offset(line / 2f, line / 2f),
                            Size(size.width - line, size.height - line),
                            style = Stroke(line),
                        )
                    }
                },
        ) {
            snapshot.photoPath?.let { ObjectPhoto(it, ratio, ObjectPhotoLook.COLOUR, context.photos, Modifier.fillMaxWidth()) }
        }
    }

    /** The gloss across the picture: a sheen from the top left, a little back at the bottom right. */
    private fun glossBrush(size: Size): Brush {
        val clear = InstantPalette.SHEEN.copy(alpha = 0f)
        return Brush.linearGradient(
            colorStops =
                arrayOf(
                    0f to InstantPalette.SHEEN,
                    0.34f to clear,
                    0.72f to clear,
                    1f to InstantPalette.SHEEN.fade(GLOSS_FAR),
                ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
    }

    /** The vignette's circle, to be drawn through a vertical squash into the picture's ellipse. */
    private fun vignetteBrush(size: Size): Brush =
        Brush.radialGradient(
            colorStops = arrayOf(VIGNETTE_FROM to InstantPalette.VIGNETTE.copy(alpha = 0f), 1f to InstantPalette.VIGNETTE),
            center = Offset(size.width * 0.5f, size.height * VIGNETTE_CENTRE),
            radius = VIGNETTE_REACH * size.width,
        )

    /** The vignette: an ellipse 0.72 of the picture's width and height across, centred a little above the middle. */
    private fun DrawScope.drawVignette(brush: Brush) {
        val centre = Offset(size.width * 0.5f, size.height * VIGNETTE_CENTRE)
        val squash = size.height / size.width
        // A circle drawn through a vertical squash is the ellipse; the rect is the picture's, un-squashed.
        scale(1f, squash, pivot = centre) {
            drawRect(brush, topLeft = Offset(0f, centre.y - centre.y / squash), size = Size(size.width, size.height / squash))
        }
    }

    /** The window's upper lip's shade, from [InstantPalette.PHOTO_SHADE] to clear over [height]. */
    private fun lipBrush(height: Float): Brush =
        Brush.verticalGradient(
            listOf(InstantPalette.PHOTO_SHADE, InstantPalette.PHOTO_SHADE.copy(alpha = 0f)),
            startY = 0f,
            endY = height,
        )

    /** The window's upper lip shades the picture. */
    private fun DrawScope.drawLip(
        brush: Brush,
        height: Float,
    ) {
        drawRect(brush, size = Size(size.width, height))
    }

    // ---- The margin ----

    /** The title, the date and the people, in the bottom margin, clipped to it. */
    @Composable
    private fun Margin(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
        title: String,
        date: String,
    ) {
        val density = LocalDensity.current
        val photoBottom = u * (InstantLayout.BORDER + InstantLayout.windowHeight(snapshot.photoRatio))
        val titleSize = with(density) { (u * InstantLayout.TITLE).toSp() }
        val dateSize = with(density) { (u * InstantLayout.DATE).toSp() }
        val namesSize = with(density) { (u * InstantLayout.NAMES).toSp() }
        val shown = remember { ShownLines() }
        val dateShown = remember { ShownLines() }
        Column(
            Modifier
                .offset(y = photoBottom)
                .fillMaxWidth()
                .height(u * InstantLayout.MARGIN)
                .clipToBounds()
                .padding(start = u * InstantLayout.BORDER, top = u * InstantLayout.TEXT_TOP, end = u * InstantLayout.TEXT_TRAILING),
            verticalArrangement = Arrangement.spacedBy(u * TEXT_GAP),
        ) {
            Text(
                title,
                // Held to the lines it shows: another script's taller line must not push the date and the people out of the margin.
                modifier = Modifier.boundedLines(shown, TITLE_LINE_HEIGHT, ObjectType.HAND_ASCENT),
                // SwiftUI orders a title's bidi runs by its own first strong letter: a digit or a quote first does not make it right to left.
                style = ObjectType.hand(titleSize).merge(TextStyle(textDirection = TextDirection.Content)),
                color = InstantPalette.TITLE,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = objectAutoSize(titleSize, TITLE_MIN_SCALE),
                onTextLayout = { shown.result = it },
            )
            Text(
                date,
                // Held to the line it shows: a locale's own digits (Arabic, Burmese) fall to a taller face and must not push the people.
                modifier = Modifier.boundedMonoLines(dateShown),
                style = ObjectType.mono(dateSize, DATE_WEIGHT).merge(TextStyle(textDirection = TextDirection.Content)),
                color = InstantPalette.DATE,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = objectAutoSize(dateSize, DATE_MIN_SCALE),
                onTextLayout = { dateShown.result = it },
            )
            ObjectPeopleLine(
                snapshot = snapshot,
                context = context,
                namedInFull = InstantLayout.NAMED_IN_FULL,
                markSide = u * InstantLayout.MARK,
                nameStyle = ObjectType.caps(namesSize, InstantLayout.NAMES_TRACKING),
                ink = InstantPalette.PEOPLE,
                modifier = Modifier.padding(top = u * PEOPLE_TOP),
                uppercase = true,
                maxLines = 1,
            )
        }
    }

    // ---- The stamp ----

    /** The pebble, cut to its silhouette in ink, in the bottom trailing corner; its room kept for a moment that is no pebble yet. */
    @Composable
    private fun BoxScope.Stamp(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        u: Dp,
    ) {
        val stampWidth = u * InstantLayout.STAMP_WIDTH
        PebbleMark(
            sealed = snapshot.hasPebble,
            room = PebbleMarkGeometry.frame(stampWidth, snapshot.valence),
            landing = context.markLanding,
            modifier = Modifier.align(Alignment.BottomEnd).padding(u * InstantLayout.STAMP_INSET),
        ) {
            PebbleInkStamp(snapshot.valence, snapshot.glyph, context.palette, snapshot.stoneSeed, stampWidth)
        }
    }
}
