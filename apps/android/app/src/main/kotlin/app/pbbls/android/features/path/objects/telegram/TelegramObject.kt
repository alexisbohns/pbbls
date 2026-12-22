package app.pbbls.android.features.path.objects.telegram

import android.content.res.Resources
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.core.designsystem.objects.TelegramPalette
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.ObjectDates
import app.pbbls.android.features.path.objects.forms.ObjectFrame
import app.pbbls.android.features.path.objects.forms.ObjectPeople
import app.pbbls.android.features.path.objects.forms.ObjectPeopleLine
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.forms.ObjectWords
import app.pbbls.android.features.path.objects.forms.PebbleMark
import app.pbbls.android.features.path.objects.forms.PebblePostmark
import app.pbbls.android.features.path.objects.forms.ShownLines
import app.pbbls.android.features.path.objects.forms.SoftShadow
import app.pbbls.android.features.path.objects.forms.boundedLines
import app.pbbls.android.features.path.objects.forms.drawObjectCastShadows
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.drawSoftShadow
import app.pbbls.android.features.path.objects.forms.objectAutoSize
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.forms.objectRaster
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.forms.rememberSoulsOnly
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The form's printed words, in the app's language and its capitals. */
@Immutable
internal data class TelegramWords(
    val header: String,
    val words: String,
    val filedOn: String,
    val at: String,
    val to: String,
)

/**
 * `telegram`: the telegram form (port of iOS `TelegramObject`, boards h7 "sans photo" and k2), the model for a moment that
 * is mostly words. A form on fibrous stock with its inner rule: the printed header, a grid of three boxes (the note's word
 * count, the date filed, the time), the "To" row with the people, then the message pasted as strips of tape in capitals,
 * "STOP" between sentences ([TelegramStrips]): the title, then the start of the note. The pebble is the office's date stamp
 * ([PebblePostmark]) struck in the trailing corner, strips 3 and 4 shorter to leave it room; a moment that is not a pebble
 * yet has no postmark and keeps its room. No photo, and words, or no telegram ([MomentObjectSpec.needs]).
 *
 * One composable at every size, in units of the form's width ([TelegramLayout]), at a fixed aspect: the form does not
 * grow with the message.
 *
 * Cost at rest: one hardware layer ([objectRaster]) holding the form's gradient, the shared fibre grain tile (twice, the
 * second turned over), the inner rule and the printed rules, the text, up to four strips (a gradient, a hairline and one
 * small soft shadow each), the postmark's one ink layer (multiplied), the form's lip and its two cast shadows. The layer
 * takes the room the shadows reach, so nothing is clipped; the layout does not. No timer, no animation. The strips are
 * measured with the strip's own text style once per message and size ([TelegramLayout.strips], remembered), never per frame.
 *
 * The printed words and the form's layout follow the layout direction (leading edge, boxes, people, strips); the postmark
 * sits in the trailing corner; the text takes its direction from its content.
 */
internal object TelegramObject : MomentObject {
    override val spec: MomentObjectSpec = MomentObjects.TELEGRAM

    const val FORM_ASPECT = TelegramLayout.FORM_ASPECT
    const val NAMED_IN_FULL = TelegramLayout.NAMED_IN_FULL

    /** Each strip of tape, for the tests (the object reads as one picture: nothing else sees it). */
    @VisibleForTesting
    const val STRIP_TAG = "telegram-strip"

    /** Each printed thing above the strips (the header, the rules, the boxes' words, the addressee), in reading order. */
    @VisibleForTesting
    const val PRINTED_TAG = "telegram-printed"

    override fun aspect(snapshot: MomentObjectSnapshot): Float = FORM_ASPECT

    /** The five printed words in [locale]'s capitals. */
    fun printedWords(
        resources: Resources,
        locale: Locale,
    ): TelegramWords {
        fun caps(id: Int) = resources.getString(id).uppercase(locale)
        return TelegramWords(
            header = caps(R.string.path_objects_telegram_header),
            words = caps(R.string.path_objects_telegram_words),
            filedOn = caps(R.string.path_objects_telegram_filed_on),
            at = caps(R.string.path_objects_telegram_at),
            to = caps(R.string.path_objects_telegram_to),
        )
    }

    /** The grid's date filed (numerals, the locale's order) and time. */
    fun filed(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): Pair<String, String> = ObjectDates.numericDate(at, zone, locale) to ObjectDates.time(at, zone, locale)

    /** The strip's own text style at font size [size] (`3u`): the strips are measured and drawn with this one style. */
    fun stripStyle(size: TextUnit): TextStyle =
        ObjectType.caps(size, TelegramLayout.STRIP_TRACKING).merge(TextStyle(textDirection = TextDirection.Content))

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
            val density = LocalDensity.current
            val printed = remember(resources, locale) { printedWords(resources, locale) }
            val filed = remember(snapshot.happenedAt, zone, locale) { filed(snapshot.happenedAt, zone, locale) }
            val words = remember(snapshot.excerpt) { TelegramStrips.wordCount(snapshot.excerpt) }
            val message =
                remember(snapshot.name, snapshot.excerpt, locale) { TelegramStrips.message(snapshot.name, snapshot.excerpt, locale) }
            // The strips, measured once per message and size with the strip's own style, never per frame.
            val measurer = rememberTextMeasurer()
            val stripSize = with(density) { (u * TelegramLayout.STRIP).toSp() }
            val unitPx = with(density) { u.toPx() }
            // Bold text (a system setting) widens the caps the strips are cut by: it is part of what they read.
            val bold = LocalConfiguration.current.fontWeightAdjustment
            val lines =
                remember(message, unitPx, stripSize, measurer, bold) {
                    val style = stripStyle(stripSize)
                    val reads = "${stripSize.value}|${density.density}|${density.fontScale}|${Locale.getDefault().toLanguageTag()}|$bold"
                    TelegramLayout.strips(message, unitPx, reads) {
                        measurer
                            .measure(it, style, softWrap = false, maxLines = 1)
                            .size.width
                            .toFloat()
                    }
                }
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
                        namedInFull = NAMED_IN_FULL,
                        dateLocale = locale,
                        zone = zone,
                    )
                }
            // The words read only the souls: the landing changes the context every frame, and must not reach them.
            val souls = rememberSoulsOnly(context)
            val hasPeople =
                remember(snapshot.souls, snapshot.soulIds, souls, locale) {
                    ObjectPeople
                        .line(
                            snapshot,
                            souls.soulsById.mapValues { it.value.name },
                            souls.soulOrder,
                            locale,
                            NAMED_IN_FULL,
                        ).line.named
                        .isNotEmpty()
                }
            val emotionName =
                remember(snapshot.emotion, resources) { snapshot.emotion?.let { ObjectWords.emotionName(it, resources) }.orEmpty() }
            // The shadows fall past the form: the layer takes their room, the layout does not.
            val room = remember(u) { ObjectShadowLayer.room(TelegramLayout.SHADOWS, u.value) }
            Box(
                modifier
                    .size(width, width / FORM_ASPECT)
                    .objectImage(label)
                    .objectRaster(room),
            ) {
                Paper(u, night)
                // The printed form: each thing at its own place from the form's top ([placedAt]), none under another.
                Box(Modifier.fillMaxSize().padding(start = u * TelegramLayout.SIDE, end = u * TelegramLayout.SIDE)) {
                    Header(printed.header, u)
                    Grid(printed, words, filed, u)
                    Addressee(printed.to, snapshot, souls, hasPeople, u)
                }
                Strips(lines, stripStyle(stripSize), u, night)
                Postmark(snapshot, context, emotionName, u, Modifier.align(Alignment.BottomEnd))
            }
        }
    }

    // ---- The form ----

    /** A rule of [thickness] units, at least [TelegramLayout.RULE_MIN_DP]. */
    private fun rule(
        thickness: Float,
        u: Dp,
    ): Dp = maxOf(u * thickness, TelegramLayout.RULE_MIN_DP.dp)

    /** Its top at [top] units from the form's, rounded once; [from] is its parent's own place, when it has one. */
    private fun Modifier.placedAt(
        u: Dp,
        top: Float,
        from: Float = 0f,
    ): Modifier =
        layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val y = (u * top).roundToPx() - (u * from).roundToPx()
            layout(placeable.width, placeable.height) { placeable.place(0, y) }
        }

    /**
     * [height] units tall, rounded once, whatever its content rounds to. The content is measured free of it, so nothing is
     * cut: it starts at the top, or is [centred] on the box (a taller script's line then grows both ways).
     */
    private fun Modifier.heldTo(
        u: Dp,
        height: Float,
        centred: Boolean = false,
    ): Modifier =
        layout { measurable, constraints ->
            val content = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            val tall = (u * height).roundToPx()
            layout(content.width, tall) { content.place(0, if (centred) (tall - content.height) / 2 else 0) }
        }

    @Composable
    private fun Paper(
        u: Dp,
        night: Boolean,
    ) {
        val fibre = rememberObjectGrain(ObjectGrain.FIBRE)
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val unit = u.toPx()
                val w = size.width
                val h = size.height
                val corner = CornerRadius(TelegramLayout.CORNER * unit)
                val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
                val lipX = TelegramLayout.LIP_X * unit
                val lipY = TelegramLayout.LIP_Y * unit
                val lip = Path().apply { addRoundRect(RoundRect(lipX, lipY, w + lipX, h + lipY, corner)) }
                val paper =
                    Brush.linearGradient(
                        listOf(TelegramPalette.PAPER_TOP.dimmed(night), TelegramPalette.PAPER_BOTTOM.dimmed(night)),
                        start = Offset(w * PAPER_FROM, 0f),
                        end = Offset(w * PAPER_TO, h),
                    )
                val light = maxOf(TelegramLayout.EDGE_LIGHT * unit, TelegramLayout.EDGE_LIGHT_MIN_DP * density)
                val edge = maxOf(TelegramLayout.EDGE * unit, TelegramLayout.EDGE_MIN_DP * density)
                val inner = maxOf(TelegramLayout.INNER_RULE * unit, TelegramLayout.EDGE_MIN_DP * density)
                val inset = TelegramLayout.INNER_INSET * unit
                val edgeStroke = Stroke(edge)
                val innerStroke = Stroke(inner)
                onDrawBehind {
                    // The board's lip (the stock's edge, a material, not a shadow), then the cast shadows.
                    drawPath(lip, TelegramPalette.PAPER_LIP.dimmed(night))
                    drawObjectCastShadows(shape, TelegramLayout.SHADOWS, unit, night)
                    drawPath(shape, paper)
                    // Telegram stock: the shared fibre tile, and again turned over, so its strands show at the Path's size.
                    if (fibre != null) {
                        drawObjectGrain(ObjectGrain.FIBRE, fibre, shape, night)
                        scale(-1f, -1f, pivot = Offset(w / 2f, h / 2f)) { drawObjectGrain(ObjectGrain.FIBRE, fibre, shape, night) }
                    }
                    drawTopLight(shape, light, TelegramPalette.EDGE_LIGHT.dimmed(night))
                    // `strokeBorder`: both lines lie inside their rectangle.
                    drawRoundRect(
                        TelegramPalette.PAPER_EDGE,
                        Offset(edge / 2f, edge / 2f),
                        Size(w - edge, h - edge),
                        CornerRadius(maxOf(TelegramLayout.CORNER * unit - edge / 2f, 0f)),
                        edgeStroke,
                    )
                    drawRect(
                        TelegramPalette.FORM.copy(alpha = TelegramLayout.INNER_RULE_ALPHA),
                        Offset(inset + inner / 2f, inset + inner / 2f),
                        Size(w - 2 * inset - inner, h - 2 * inset - inner),
                        style = innerStroke,
                    )
                }
            },
        )
    }

    /** The lit top edge, clipped to the form's corners. */
    private fun DrawScope.drawTopLight(
        shape: Path,
        thickness: Float,
        colour: Color,
    ) {
        clipPath(shape) {
            drawRect(colour, Offset.Zero, Size(size.width, thickness))
        }
    }

    /** The printed header: its leading edge, a rule under it. Shrinks to 0.6 before it truncates. */
    @Composable
    private fun Header(
        header: String,
        u: Dp,
    ) {
        val size = with(LocalDensity.current) { (u * TelegramLayout.HEADER).toSp() }
        Text(
            header,
            modifier =
                Modifier
                    .placedAt(u, TelegramLayout.HEADER_TEXT_TOP)
                    .padding(start = u * TelegramLayout.HEADER_SIDE, end = u * TelegramLayout.HEADER_SIDE)
                    .testTag(PRINTED_TAG)
                    .heldTo(u, TelegramLayout.HEADER_LINE),
            style = ObjectType.caps(size, TelegramLayout.HEADER_TRACKING).content(),
            color = TelegramPalette.FORM,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = objectAutoSize(size, TelegramLayout.HEADER_MIN_SCALE),
        )
        Rule(TelegramLayout.HEADER_RULE, u, TelegramLayout.HEADER_RULE_TOP)
    }

    @Composable
    private fun Rule(
        thickness: Float,
        u: Dp,
        top: Float,
    ) = Box(
        Modifier
            .placedAt(u, top)
            .fillMaxWidth()
            .height(rule(thickness, u))
            .testTag(PRINTED_TAG)
            .background(TelegramPalette.FORM),
    )

    /** The grid: the word count, the date filed and the time, three boxes with an upright rule between. */
    @Composable
    private fun Grid(
        printed: TelegramWords,
        words: Int,
        filed: Pair<String, String>,
        u: Dp,
    ) {
        Row(Modifier.placedAt(u, TelegramLayout.GRID_TOP).height(u * TelegramLayout.GRID_HEIGHT)) {
            Cell(printed.words, words.toString(), u, Modifier.weight(1f))
            Divider(u)
            Cell(printed.filedOn, filed.first, u, Modifier.weight(1f))
            Divider(u)
            Cell(printed.at, filed.second, u, Modifier.weight(1f))
        }
        Rule(TelegramLayout.RULE, u, TelegramLayout.GRID_RULE_TOP)
    }

    @Composable
    private fun Divider(u: Dp) =
        Box(
            Modifier
                .fillMaxHeight()
                .width(rule(TelegramLayout.RULE, u))
                .testTag(PRINTED_TAG)
                .background(TelegramPalette.FORM),
        )

    @Composable
    private fun Cell(
        title: String,
        value: String,
        u: Dp,
        modifier: Modifier,
    ) {
        val density = LocalDensity.current
        val valueSize = with(density) { (u * TelegramLayout.VALUE).toSp() }
        val shown = remember { ShownLines() }
        Box(modifier.fillMaxHeight().padding(start = u * TelegramLayout.CELL_SIDE, end = u * TelegramLayout.CELL_SIDE)) {
            BoxLabel(
                title,
                u,
                Modifier
                    .placedAt(u, TelegramLayout.LABEL_TOP, from = TelegramLayout.GRID_TOP)
                    .testTag(PRINTED_TAG)
                    .heldTo(u, TelegramLayout.LABEL_LINE),
            )
            Text(
                value,
                // Held to the line it shows: a locale's own digits (Arabic, Burmese) fall to a taller face, whose baseline
                // must stay where the mono's is.
                modifier =
                    Modifier
                        .placedAt(u, TelegramLayout.VALUE_TOP, from = TelegramLayout.GRID_TOP)
                        .testTag(PRINTED_TAG)
                        .heldTo(u, TelegramLayout.VALUE_LINE)
                        .boundedLines(shown, TelegramLayout.MONO_LINE_HEIGHT, ObjectType.MONO_ASCENT),
                style = mono(valueSize),
                color = TelegramPalette.ENTRY,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = objectAutoSize(valueSize, TelegramLayout.CELL_MIN_SCALE),
                onTextLayout = { shown.result = it },
            )
        }
    }

    @Composable
    private fun BoxLabel(
        title: String,
        u: Dp,
        modifier: Modifier = Modifier,
    ) {
        val size = with(LocalDensity.current) { (u * TelegramLayout.LABEL).toSp() }
        Text(
            title,
            modifier = modifier,
            style = ObjectType.caps(size, TelegramLayout.LABEL_TRACKING).content(),
            color = TelegramPalette.LABEL,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = objectAutoSize(size, TelegramLayout.CELL_MIN_SCALE),
        )
    }

    /** "To" and the people, or a dash for a solitary pebble. */
    @Composable
    private fun Addressee(
        to: String,
        snapshot: MomentObjectSnapshot,
        souls: MomentObjectContext,
        hasPeople: Boolean,
        u: Dp,
    ) {
        val density = LocalDensity.current
        Row(
            Modifier
                .placedAt(u, TelegramLayout.ADDRESSEE_TOP)
                .fillMaxWidth()
                .height(u * TelegramLayout.ADDRESSEE)
                .padding(horizontal = u * TelegramLayout.CELL_SIDE),
            horizontalArrangement = Arrangement.spacedBy(u * TelegramLayout.ADDRESSEE_GAP),
        ) {
            // The label keeps its size (iOS `fixedSize`): at its natural width.
            val labelSize = with(density) { (u * TelegramLayout.LABEL).toSp() }
            Text(
                to,
                modifier =
                    Modifier
                        .placedAt(u, TelegramLayout.TO_TOP, from = TelegramLayout.ADDRESSEE_TOP)
                        .testTag(PRINTED_TAG)
                        .heldTo(u, TelegramLayout.LABEL_LINE),
                style = ObjectType.caps(labelSize, TelegramLayout.LABEL_TRACKING).content(),
                color = TelegramPalette.LABEL,
                maxLines = 1,
                softWrap = false,
            )
            if (hasPeople) {
                ObjectPeopleLine(
                    snapshot = snapshot,
                    context = souls,
                    namedInFull = NAMED_IN_FULL,
                    markSide = u * TelegramLayout.MARK,
                    nameStyle = ObjectType.caps(with(density) { (u * TelegramLayout.NAMES).toSp() }, TelegramLayout.NAMES_TRACKING),
                    ink = TelegramPalette.ENTRY,
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .placedAt(u, TelegramLayout.NAMES_TOP, from = TelegramLayout.ADDRESSEE_TOP)
                            .testTag(PRINTED_TAG)
                            .heldTo(u, TelegramLayout.NAMES_LINE, centred = true),
                    uppercase = true,
                    maxLines = 1,
                )
            } else {
                Text(
                    "—",
                    modifier =
                        Modifier
                            .placedAt(u, TelegramLayout.DASH_TOP, from = TelegramLayout.ADDRESSEE_TOP)
                            .testTag(PRINTED_TAG)
                            .heldTo(u, TelegramLayout.VALUE_LINE),
                    style = mono(with(density) { (u * TelegramLayout.VALUE).toSp() }),
                    color = TelegramPalette.ENTRY,
                )
            }
        }
        Rule(TelegramLayout.RULE, u, TelegramLayout.ADDRESSEE_RULE_TOP)
    }

    // ---- The message ----

    /**
     * The strips, pasted by hand: a hair askew and not quite aligned. Each is placed from the form's top, at its own share of
     * the width ([TelegramLayout.STRIPS_TOP]), and is [TelegramLayout.STRIP_HEIGHT] tall whatever its line rounds to.
     */
    @Composable
    private fun Strips(
        lines: List<String>,
        style: TextStyle,
        u: Dp,
        night: Boolean,
    ) {
        Layout(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(start = u * TelegramLayout.SIDE, end = u * TelegramLayout.SIDE)
                    .padding(start = u * TelegramLayout.BODY_SIDE, end = u * TelegramLayout.BODY_SIDE),
            content = { StripTexts(lines, style, u, night) },
        ) { measurables, constraints ->
            val strips = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                strips.forEachIndexed { index, strip ->
                    val top = u * (TelegramLayout.STRIPS_TOP + TelegramLayout.STRIP_PITCH * index)
                    strip.placeRelative(0, top.roundToPx())
                }
            }
        }
    }

    @Composable
    private fun StripTexts(
        lines: List<String>,
        style: TextStyle,
        u: Dp,
        night: Boolean,
    ) {
        lines.forEachIndexed { index, line ->
            val tilt = TelegramLayout.TILTS[index % TelegramLayout.TILTS.size]
            val shift = TelegramLayout.SHIFTS[index % TelegramLayout.SHIFTS.size]
            val shown = remember { ShownLines() }
            Text(
                line,
                // The shift mirrors with the layout, as the strips' leading edge does on iOS.
                modifier =
                    Modifier
                        .offset(x = u * shift)
                        // Before the tilt: the strip's own box, which the tests read.
                        .testTag(STRIP_TAG)
                        .graphicsLayer { rotationZ = tilt }
                        .tape(u, night)
                        .heldTo(u, TelegramLayout.STRIP_HEIGHT)
                        .padding(
                            start = u * TelegramStrips.TAPE_PADDING,
                            end = u * TelegramStrips.TAPE_PADDING,
                            top = u * TelegramLayout.STRIP_TOP,
                        )
                        // Held to the lines it shows: another script's taller line must not fatten the tape and push the rest down.
                        .boundedLines(shown, TelegramLayout.CAPS_LINE_HEIGHT, ObjectType.CAPS_ASCENT),
                style = style,
                color = TelegramPalette.TAPE_INK,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                onTextLayout = { shown.result = it },
            )
        }
    }

    /** A strip of tape: its gradient, its hairline inside, and one small soft shadow, built once per size. */
    private fun Modifier.tape(
        u: Dp,
        night: Boolean,
    ): Modifier =
        drawWithCache {
            val unit = u.toPx()
            val w = size.width
            val h = size.height
            val fill = Brush.verticalGradient(listOf(TelegramPalette.TAPE_TOP.dimmed(night), TelegramPalette.TAPE_BOTTOM.dimmed(night)))
            val line = maxOf(TelegramLayout.TAPE_EDGE * unit, TelegramLayout.TAPE_EDGE_MIN_DP * density)
            val edge = Stroke(line)
            val shadow =
                SoftShadow(
                    Path().apply { addRect(Rect(0f, 0f, w, h)) },
                    TelegramPalette.TAPE_SHADOW,
                    TelegramLayout.TAPE_SHADOW_SIGMA * unit,
                    TelegramLayout.TAPE_SHADOW_X * unit,
                    TelegramLayout.TAPE_SHADOW_Y * unit,
                )
            onDrawWithContent {
                drawSoftShadow(shadow)
                drawRect(fill)
                drawRect(TelegramPalette.TAPE_EDGE, Offset(line / 2f, line / 2f), Size(w - line, h - line), style = edge)
                drawContent()
            }
        }

    // ---- The postmark ----

    /** The pebble as the office's date stamp, in the trailing corner; a moment with no pebble keeps the room and draws none. */
    @Composable
    private fun Postmark(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        emotionName: String,
        u: Dp,
        modifier: Modifier,
    ) {
        val diameter = u * TelegramLayout.POSTMARK
        val inset = u * (TelegramLayout.POSTMARK_CENTRE - TelegramLayout.POSTMARK / 2f)
        PebbleMark(
            sealed = snapshot.hasPebble,
            room = DpSize(diameter, diameter),
            landing = context.markLanding,
            modifier = modifier.padding(end = inset, bottom = inset),
        ) {
            PebblePostmark(
                valence = snapshot.valence,
                glyph = snapshot.glyph,
                palette = context.palette,
                seed = snapshot.stoneSeed,
                emotionName = emotionName,
                at = snapshot.happenedAt,
                diameter = diameter,
            )
        }
    }

    /** The form's gradient runs at 170°: from 41 % across at the top to 59 % at the bottom. */
    private const val PAPER_FROM = 0.41f
    private const val PAPER_TO = 0.59f

    /** The form's figures: the system mono, its line rounded up to 1.28 of its size as iOS sets it, nothing trimmed. */
    private fun mono(size: TextUnit): TextStyle =
        ObjectType.mono(size, TelegramLayout.VALUE_WEIGHT).content().merge(
            TextStyle(
                lineHeight = TelegramLayout.MONO_LINE_HEIGHT.em,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            ),
        )

    /** Text on the form takes its direction from its content, as SwiftUI resolves it. */
    private fun TextStyle.content(): TextStyle = merge(TextStyle(textDirection = TextDirection.Content))
}
