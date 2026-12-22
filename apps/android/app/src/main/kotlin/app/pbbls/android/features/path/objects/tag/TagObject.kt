package app.pbbls.android.features.path.objects.tag

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.designsystem.objects.TagPalette
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.ObjectDates
import app.pbbls.android.features.path.objects.forms.ObjectFrame
import app.pbbls.android.features.path.objects.forms.ObjectGrainLayer
import app.pbbls.android.features.path.objects.forms.ObjectInsets
import app.pbbls.android.features.path.objects.forms.ObjectPhoto
import app.pbbls.android.features.path.objects.forms.ObjectPhotoLook
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.forms.ObjectWords
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawSoftShadow
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.forms.objectRaster
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max

/**
 * `tag`: the kraft tag (port of iOS `TagObject`, board f2 "la ficelle"). A luggage tag with shoulders, a reinforcing ring
 * and a metal eyelet; the real stone laid on it ([TagCard]: its own shadow, no ring); under it a struck date stamp, the
 * title in the app's hand, the people, two lines of the note and the emotion struck at the foot. The one model with or
 * without a photo:
 *
 * - without, the tag alone, its string rising from the eyelet in a knotted loop;
 * - with, a small white-bordered print and the tag tied together: the string goes twice round the print, knots on its
 *   face and runs to the eyelet ([TagString]). The photo appears once, in the print.
 *
 * One composable at every size, in units of the object's width ([TagAssembly]); the tag's own measures in tag units
 * (`t = tag.width / 100`). The print and the tag tilt inside the upright layout frame the hosts measure.
 *
 * Cost at rest: one hardware layer ([objectRaster]) holding the print (paper gradient, the shared paper grain, the photo,
 * a sheen and a hairline, its cast shadows), the kraft card (gradient, the shared fibre and kraft grain tiles, its cast
 * shadows), the ring and eyelet, the cached lit stone, the text, the date stamp (one layer worn by the shared postmark
 * noise, multiplied) and the string's strokes (one soft shadow per strand). The layer takes the room the shadows reach and
 * the tilted corners pass ([room]), so nothing is clipped; the layout does not. No timer, no animation; the layout and the
 * string are made once per photo ratio and direction.
 *
 * The assembly is laid left to right and mirrored for right-to-left (the print, the tag and the string flip; the light, the
 * photo and the glyphs do not); the words inside the tag read in the layout's direction.
 */
internal object TagObject : MomentObject {
    override val spec: MomentObjectSpec = MomentObjects.TAG

    override fun aspect(snapshot: MomentObjectSnapshot): Float = TagAssembly.aspect(snapshot.photoRatio, snapshot.hasPhoto)

    /** The struck date: the date locale's day, month and year and its time, in its capitals. */
    fun stamp(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): Pair<String, String> =
        ObjectDates.dayMonthYear(at, zone, locale).uppercase(locale) to ObjectDates.time(at, zone, locale).uppercase(locale)

    /** The print's cast shadows, in object units. */
    val PRINT_SHADOWS =
        listOf(
            ObjectShadowLayer(opacity = 1f, radius = 0.1f, y = 0.15f),
            ObjectShadowLayer(opacity = 0.66f, radius = 1.2f, y = 1.2f, inset = 0.6f),
            ObjectShadowLayer(opacity = 0.83f, radius = 3.2f, x = 0.6f, y = 4f, inset = 2.3f),
        )

    /**
     * The room the raster takes round [layout] at [u] dp per unit: the reach of the print's and the card's shadows (the
     * card's in its own units), plus how far the tilted corners pass the frame, either way round (the assembly mirrors for
     * right-to-left).
     */
    fun room(
        layout: TagAssembly.Layout,
        u: Float,
    ): ObjectInsets {
        val overhang = TagAssembly.overhang(layout)
        val tilt = ObjectInsets(overhang.top * u, overhang.leading * u, overhang.bottom * u, overhang.trailing * u)
        val card = ObjectShadowLayer.room(TagCard.SHADOWS, layout.tag.width / 100f * u, tilt)
        if (layout.print == null) return card
        val print = ObjectShadowLayer.room(PRINT_SHADOWS, u, tilt)
        return ObjectInsets(
            top = max(card.top, print.top),
            leading = max(card.leading, print.leading),
            bottom = max(card.bottom, print.bottom),
            trailing = max(card.trailing, print.trailing),
        )
    }

    private const val HAIRLINE = 0.15f
    private const val HAIRLINE_MIN_DP = 0.5f

    /** The print's paper at 160°: from a third of the way across at the top to two thirds at the bottom. */
    private const val PAPER_FROM = 0.33f
    private const val PAPER_TO = 0.67f

    /** The sheen across the photo: from its top left corner, gone by 0.38. */
    private const val SHEEN_END = 0.38f

    private const val KNOT_WIDTH = 0.92f
    private const val TWIST_WIDTH = 0.24f
    private const val STRING_SHADOW_SIGMA = 0.34f
    private const val STRING_SHADOW_X = 0.45f
    private const val STRING_SHADOW_Y = 0.74f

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
            val direction = LocalLayoutDirection.current
            val rtl = direction == LayoutDirection.Rtl
            val u = width / 100
            // The layout and the string, once per photo ratio and direction: the assembly mirrors, the string with it.
            val layout =
                remember(snapshot.hasPhoto, snapshot.photoRatio, rtl) {
                    TagAssembly.layout(snapshot.hasPhoto, snapshot.photoRatio).let { if (rtl) it.mirrored else it }
                }
            val string = remember(layout, rtl) { TagString.geometry(layout, mirrored = rtl) }
            val sign = if (rtl) -1f else 1f
            // The drawn title, never ending on a lone word, as Apple's line breaker has it; the label reads the plain one.
            val title = remember(snapshot, locale) { ObjectWords.bindingTail(ObjectWords.title(snapshot, resources, locale)) }
            // The emotion struck at the foot; none when the title is already its name.
            val emotion =
                remember(snapshot, locale) {
                    if (ObjectWords.isTitled(
                            snapshot,
                        )
                    ) {
                        snapshot.emotion?.let { ObjectWords.emotionName(it, resources).uppercase(locale) }
                    } else {
                        null
                    }
                }
            val stamp = remember(snapshot.happenedAt, zone, locale) { stamp(snapshot.happenedAt, zone, locale) }
            val modelName = stringResource(spec.displayName)
            // Everything the sentence reads, so the landing's recompositions (one a frame) do not make it again.
            val label =
                remember(snapshot, context.soulsById, context.soulOrder, context.form, locale, zone, modelName) {
                    ObjectSpeech.label(
                        modelName = modelName,
                        snapshot = snapshot,
                        soulNames = context.soulsById.mapValues { it.value.name },
                        soulOrder = context.soulOrder,
                        resources = resources,
                        locale = locale,
                        // The opened page prints the words in full under the object, so the object does not read them again.
                        carries = context.form != MomentObjectForm.OPENED,
                        namedInFull = TagAssembly.NAMED_IN_FULL,
                        dateLocale = locale,
                        zone = zone,
                    )
                }
            // The shadows and the tilted corners fall past the frame: the layer takes their room, the layout does not.
            val room =
                remember(
                    snapshot.hasPhoto,
                    snapshot.photoRatio,
                    u,
                ) { room(TagAssembly.layout(snapshot.hasPhoto, snapshot.photoRatio), u.value) }
            val tagUnit = u * (layout.tag.width / 100f)
            Box(
                modifier
                    .size(width, width / aspect(snapshot))
                    .objectImage(label)
                    .objectRaster(room),
                // Absolute: the parts below are placed from the left (mirrored by hand), whatever the layout direction.
                contentAlignment = AbsoluteAlignment.TopLeft,
            ) {
                // Placed left to right in object units (mirrored above for right-to-left); the words read in `direction`.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val print = layout.print
                    if (print != null) {
                        val printTilt = sign * TagAssembly.PRINT_TILT
                        Placed(print, u, printTilt) { PrintShadow(u, night) }
                        Strand(string.under, null, TagPalette.STRING_BEHIND, tagUnit, night)
                        Placed(print, u, printTilt) { PrintBody(snapshot, context, print.width, print.height, u, night) }
                        Strand(string.over, string.overTwist, TagPalette.STRING, tagUnit, night)
                        Strand(string.knot, null, TagPalette.KNOT, tagUnit, night, KNOT_WIDTH)
                        Core(string, night)
                        Placed(layout.tag, u, sign * TagAssembly.TAG_TILT) {
                            TagCard.Draw(snapshot, context, title, emotion, stamp, tagUnit, direction, night, Modifier.fillMaxSize())
                        }
                        Strand(string.lead, string.leadTwist, TagPalette.STRING, tagUnit, night)
                    } else {
                        Placed(layout.tag, u, 0f) {
                            TagCard.Draw(snapshot, context, title, emotion, stamp, tagUnit, direction, night, Modifier.fillMaxSize())
                        }
                        Strand(string.over, string.overTwist, TagPalette.STRING, tagUnit, night)
                        Strand(string.knot, null, TagPalette.KNOT, tagUnit, night, KNOT_WIDTH)
                        Core(string, night)
                    }
                }
            }
        }
    }

    /** [content] laid at [rect] (object units), turned by [tilt] degrees about its centre. */
    @Composable
    private fun Placed(
        rect: Rect,
        u: Dp,
        tilt: Float,
        content: @Composable () -> Unit,
    ) {
        Box(
            Modifier
                .offset(u * rect.left, u * rect.top)
                .size(u * rect.width, u * rect.height)
                .graphicsLayer { rotationZ = tilt },
        ) { content() }
    }

    // ---- The string ----

    /** [path] in object units, scaled to this scope's pixels (one object unit is [unit] px). */
    private fun scaled(
        path: Path,
        unit: Float,
    ): Path =
        Path().apply {
            addPath(path)
            transform(Matrix().apply { scale(unit, unit) })
        }

    /**
     * One strand of the string over the whole frame: its soft shadow, the strand in its [ink], and, when it has one, its
     * twist across it. The line is [TagAssembly.STRING] tag units ([tagUnit]), `[width]` of that for the knot. Built once
     * per size.
     */
    @Composable
    private fun Strand(
        path: Path,
        twist: Path?,
        ink: Color,
        tagUnit: Dp,
        night: Boolean,
        width: Float = 1f,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val unit = size.width / 100f
                    val t = tagUnit.toPx()
                    val line = TagAssembly.STRING * t * width
                    val body = scaled(path, unit)
                    val hatches = twist?.let { scaled(it, unit) }
                    val colour = ink.dimmed(night)
                    val twisted = TagPalette.TWIST.dimmed(night)
                    val shadow =
                        SoftShadow(
                            body,
                            ObjectMaterials.cast(night),
                            STRING_SHADOW_SIGMA * t,
                            STRING_SHADOW_X * t,
                            STRING_SHADOW_Y * t,
                            Stroke(line),
                        )
                    val strand = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val twistStroke = Stroke(TWIST_WIDTH * line, cap = StrokeCap.Round)
                    onDrawBehind {
                        drawSoftShadow(shadow)
                        drawPath(body, colour, style = strand)
                        hatches?.let { drawPath(it, twisted, style = twistStroke) }
                    }
                },
        )
    }

    /** The knot's core: filled, not stroked. */
    @Composable
    private fun Core(
        string: TagStringGeometry,
        night: Boolean,
    ) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val core = scaled(string.core, size.width / 100f)
                val colour = TagPalette.KNOT_CORE.dimmed(night)
                onDrawBehind { drawPath(core, colour) }
            },
        )
    }

    // ---- The print ----

    /** The print's cast shadows, behind the string's turns and the print. */
    @Composable
    private fun PrintShadow(
        u: Dp,
        night: Boolean,
    ) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val shape = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
                val unit = u.toPx()
                onDrawBehind { drawObjectCastShadows(shape, PRINT_SHADOWS, unit, night) }
            },
        )
    }

    /** The white-bordered print: its paper, its grain, and the photo in its bed with a sheen and a hairline. */
    @Composable
    private fun PrintBody(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        printWidth: Float,
        printHeight: Float,
        u: Dp,
        night: Boolean,
    ) {
        val border = u * TagAssembly.BORDER
        val photoWidth = printWidth - 2 * TagAssembly.BORDER
        val photoHeight = printHeight - 2 * TagAssembly.BORDER
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val paper =
                    Brush.linearGradient(
                        listOf(TagPalette.PRINT_TOP.dimmed(night), TagPalette.PRINT_BOTTOM.dimmed(night)),
                        start = Offset(size.width * PAPER_FROM, 0f),
                        end = Offset(size.width * PAPER_TO, size.height),
                    )
                onDrawBehind { drawRect(paper) }
            },
        ) {
            ObjectGrainLayer(ObjectGrain.PAPER, night, Modifier.fillMaxSize())
            Box(
                Modifier
                    .offset(border, border)
                    .size(u * photoWidth, u * photoHeight)
                    .clipToBounds()
                    .background(TagPalette.PHOTO_BED)
                    .drawWithCache { photoFinish(u.toPx()) },
            ) {
                snapshot.photoPath?.let {
                    ObjectPhoto(it, photoWidth / photoHeight, ObjectPhotoLook.COLOUR, context.photos, Modifier.fillMaxWidth())
                }
            }
        }
    }

    /** Over the photo: the sheen from its top left, and a hairline round its cut edge. */
    private fun CacheDrawScope.photoFinish(unit: Float): DrawResult {
        val line = max(HAIRLINE * unit, HAIRLINE_MIN_DP * density)
        val sheen =
            Brush.linearGradient(
                colorStops = arrayOf(0f to TagPalette.SHEEN, SHEEN_END to TagPalette.SHEEN.copy(alpha = 0f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        return onDrawWithContent {
            drawContent()
            drawRect(sheen)
            hairline(line)
        }
    }

    /** `strokeBorder`: the line lies inside the rectangle. */
    private fun DrawScope.hairline(line: Float) {
        drawRect(
            TagPalette.PHOTO_EDGE,
            Offset(line / 2f, line / 2f),
            Size(size.width - line, size.height - line),
            style = Stroke(line),
        )
    }
}
