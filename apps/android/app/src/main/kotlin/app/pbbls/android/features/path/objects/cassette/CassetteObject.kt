package app.pbbls.android.features.path.objects.cassette

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.pbbls.android.core.designsystem.LightScheme
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.CassettePalette
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.core.ui.render.stone.BLANK_STONE_PALETTE
import app.pbbls.android.core.ui.render.stone.StonePalette
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.forms.ObjectFrame
import app.pbbls.android.features.path.objects.forms.ObjectGrainSet
import app.pbbls.android.features.path.objects.forms.ObjectPeopleLine
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.forms.ObjectWords
import app.pbbls.android.features.path.objects.forms.PebbleInkStamp
import app.pbbls.android.features.path.objects.forms.PebbleMark
import app.pbbls.android.features.path.objects.forms.PebbleMarkGeometry
import app.pbbls.android.features.path.objects.forms.ShownLines
import app.pbbls.android.features.path.objects.forms.boundedLines
import app.pbbls.android.features.path.objects.forms.drawObjectGrain
import app.pbbls.android.features.path.objects.forms.objectAutoSize
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.forms.objectRaster
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.forms.rememberSoulsOnly
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import java.time.ZoneId
import kotlin.math.max

/**
 * `cassette`: the compact audio cassette (port of iOS `CassetteObject`, boards i5 "sans photo" and k3), the model for a
 * moment that has a voice and no photo. A shell of the magnéto's cream moulded plastic ([CassetteBody]: its ramp, its
 * two-step edge, a lit top and a shaded foot, the label sitting in a recess), four screws and a fifth on the foot, the foot's
 * trapezoid with its capstan and guide holes; on it the paper label: the side letter "A", the title in the app's hand on a
 * printed rule, the date in mono under it, the pebble as an ink stamp with its emotion, the smoked window over two still
 * reels ([CassetteWindow], hubs in the pebble's colour), and a band in the pebble's colour across the label's foot with the
 * people. The voice plays on the machine below the object: the cassette is a still picture, its reels never turn. No
 * duration (the summary carries none). Voice and no photo, or no cassette ([MomentObjectSpec.needs]).
 *
 * One composable at every size, in units of the shell's width (`u = width / 100`, [CassetteLayout]), at a fixed aspect. A
 * physical object: the shell, the window, the screws, the stamp and the "A" are pinned left to right; only what the app
 * writes (title, date, emotion, people) follows the reader, aligned to the layout's edges, its runs in their content's
 * direction.
 *
 * Cost at rest: one hardware layer ([objectRaster]) holding the shell (three linear gradients, the shared plastic grain tile,
 * the rim's strokes), the foot, five screws, the label (a gradient, the shared paper grain tile, the band, the text), the
 * window (one drawing for the glass and both reels) and the stamp's one ink layer (multiplied); two soft shadows, under the
 * shell (the deep one through `drawObjectCastShadows`; the raster takes the room it reaches), and nothing else blurred. No
 * timer, no animation, no state; the title, the date, the band's ink and the sentence are remembered on what they read.
 */
internal object CassetteObject : MomentObject {
    override val spec: MomentObjectSpec = MomentObjects.CASSETTE

    override fun aspect(snapshot: MomentObjectSnapshot): Float = CassetteLayout.ASPECT

    /** The emotion printed under the stamp: null for an untitled moment, whose title is already its name. */
    fun stampEmotion(
        snapshot: MomentObjectSnapshot,
        resources: Resources,
    ): String? = if (ObjectWords.isTitled(snapshot)) snapshot.emotion?.let { ObjectWords.emotionName(it, resources) } else null

    /** The title is a hand's line, the date a mono line; iOS sets the first on 1.26 of its size, the second on 1.28. */
    private const val TITLE_LINE_HEIGHT = 1.26f
    private const val DATE_LINE_HEIGHT = 1.28f
    private const val TITLE_MIN_SCALE = 0.75f
    private const val DATE_MIN_SCALE = 0.8f
    private const val EMOTION_MIN_SCALE = 0.6f
    private const val SIDE_WEIGHT = 700
    private const val DATE_WEIGHT = 400
    private const val WRITING_GAP = 0.9f
    private const val RULE_LIFT = 0.4f
    private const val RULE_MIN_DP = 0.4f
    private const val STAMP_GAP = 0.8f
    private const val STAMP_X = 1f
    private const val BAND_ALPHA = 0.94f
    private const val EDGE = 0.15f
    private const val EDGE_MIN_DP = 0.4f
    private const val RECESS_LIGHT_DROP = 0.35f
    private const val RECESS_SHADE_RISE = 0.3f
    private const val RECESS_SHADE_GROW = 0.1f
    private const val SHEEN_END = 0.5f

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
            val u = width / 100
            val title = remember(snapshot, locale, resources) { ObjectWords.title(snapshot, resources, locale) }
            val date = remember(snapshot.happenedAt, zone, locale) { CassetteLayout.dateLine(snapshot.happenedAt, zone, locale) }
            val emotion = remember(snapshot, locale, resources) { stampEmotion(snapshot, resources)?.uppercase(locale) }
            val stone = remember(context.palette) { context.palette?.toStonePalette() ?: BLANK_STONE_PALETTE }
            val darkBandInk = remember(stone) { CassetteLayout.bandTakesDarkInk(CassetteLayout.luminance(stone.shaded)) }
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
                        namedInFull = CassetteLayout.NAMED_IN_FULL,
                        dateLocale = locale,
                        zone = zone,
                    )
                }
            // The people read only the souls: the landing changes the context every frame, and must not reach them.
            val souls = rememberSoulsOnly(context)
            // The shadows fall past the shell: the layer takes their room, the layout does not.
            val room = remember(u) { ObjectShadowLayer.room(CassetteBody.SHADOWS, u.value) }
            Box(
                modifier
                    .size(width, width / CassetteLayout.ASPECT)
                    .objectImage(label)
                    .objectRaster(room),
                // Absolute: a physical object keeps its orientation; the words inside follow the layout direction.
                contentAlignment = AbsoluteAlignment.TopLeft,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CassetteBody.Draw(night, Modifier.size(width, width / CassetteLayout.ASPECT))
                    LabelSheet(
                        snapshot = snapshot,
                        context = context,
                        souls = souls,
                        title = title,
                        date = date,
                        emotion = emotion,
                        stone = stone,
                        darkBandInk = darkBandInk,
                        rtl = direction == LayoutDirection.Rtl,
                        u = u,
                        night = night,
                        modifier = Modifier.offset(u * CassetteLayout.LABEL_SIDE, u * CassetteLayout.LABEL_TOP),
                    )
                }
            }
        }
    }

    // ---- The label ----

    @Composable
    private fun LabelSheet(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        souls: MomentObjectContext,
        title: String,
        date: String,
        emotion: String?,
        stone: StonePalette,
        darkBandInk: Boolean,
        rtl: Boolean,
        u: Dp,
        night: Boolean,
        modifier: Modifier,
    ) {
        val paper = rememberObjectGrain(ObjectGrain.PAPER)
        val labelWidth = u * (100 - 2 * CassetteLayout.LABEL_SIDE)
        Box(
            modifier
                .size(labelWidth, u * CassetteLayout.LABEL_HEIGHT)
                .drawWithCache { sheet(stone.shaded, night, paper) },
            contentAlignment = AbsoluteAlignment.TopLeft,
        ) {
            // The hubs are moulded in the day's spot, as the band is printed; the window dims them at night.
            CassetteWindow(
                u = u,
                hub = StoneTones.spot(stone, night = false),
                night = night,
                modifier =
                    Modifier.offset(
                        u * (50 - CassetteLayout.LABEL_SIDE - CassetteLayout.WINDOW_WIDTH / 2),
                        u * CassetteLayout.WINDOW_TOP,
                    ),
            )
            People(snapshot, souls, darkBandInk, rtl, u, labelWidth)
            Writing(title, date, rtl, u, labelWidth)
            StampAndEmotion(snapshot, context, emotion, stone, u)
        }
    }

    /**
     * The label under its content: the recess it sits in (a shaded lip above, a lit lip below), its paper and its grain, the
     * band across its foot in the pebble's colour (printed, so never dimmed); over its content, its edge.
     */
    private fun CacheDrawScope.sheet(
        band: Color,
        night: Boolean,
        grain: ObjectGrainSet?,
    ): DrawResult {
        val w = size.width
        val h = size.height
        val u = w / (100f - 2f * CassetteLayout.LABEL_SIDE)
        val radius = CornerRadius(CassetteLayout.LABEL_CORNER * u)
        val frame = Rect(0f, 0f, w, h)
        val shape = Path().apply { addRoundRect(RoundRect(frame, radius)) }
        val lipLight = Path().apply { addRoundRect(RoundRect(frame.translate(0f, RECESS_LIGHT_DROP * u), radius)) }
        val grown = frame.inflate(RECESS_SHADE_GROW * u)
        val lipShade = Path().apply { addRoundRect(RoundRect(grown.translate(0f, -RECESS_SHADE_RISE * u), radius)) }
        val sheet =
            Brush.verticalGradient(
                listOf(CassettePalette.PAPER.dimmed(night), CassettePalette.PAPER_FOOT.dimmed(night)),
                startY = 0f,
                endY = h,
            )
        val bandTop = h - CassetteLayout.BAND * u
        val bandRect = Rect(0f, bandTop, w, h)
        val sheen =
            Brush.verticalGradient(
                0f to CassettePalette.BAND_SHEEN,
                SHEEN_END to CassettePalette.BAND_SHEEN.copy(alpha = 0f),
                startY = bandTop,
                endY = h,
            )
        val inkBand = band.copy(alpha = BAND_ALPHA)
        val line = max(EDGE * u, EDGE_MIN_DP * density)
        val edge =
            Path().apply {
                addRoundRect(RoundRect(frame.deflate(line / 2f), CornerRadius(max(CassetteLayout.LABEL_CORNER * u - line / 2f, 0f))))
            }
        val recessLight = CassettePalette.RECESS_LIGHT.dimmed(night)
        val recessShade = CassettePalette.RECESS_SHADE.dimmed(night)
        val paperEdge = CassettePalette.PAPER_EDGE.dimmed(night)
        return onDrawWithContent {
            drawPath(lipLight, recessLight)
            drawPath(lipShade, recessShade)
            drawPath(shape, sheet)
            if (grain != null) clipPath(shape) { drawObjectGrain(ObjectGrain.PAPER, grain, clip = null, night = night) }
            clipPath(shape) {
                drawRect(inkBand, bandRect.topLeft, bandRect.size)
                drawRect(sheen, bandRect.topLeft, bandRect.size)
            }
            drawContent()
            drawPath(edge, paperEdge, style = Stroke(line))
        }
    }

    /** "A", the title on its rule and the date under it; the words aligned to the reader's edges. */
    @Composable
    private fun Writing(
        title: String,
        date: String,
        rtl: Boolean,
        u: Dp,
        labelWidth: Dp,
    ) {
        val density = LocalDensity.current
        val sideSize = with(density) { (u * CassetteLayout.SIDE).toSp() }
        val titleSize = with(density) { (u * CassetteLayout.TITLE).toSp() }
        val dateSize = with(density) { (u * CassetteLayout.DATE).toSp() }
        // The writing is laid left to right, its words aligned to the layout's leading edge (the right one when it mirrors).
        val leading = if (rtl) TextAlign.Right else TextAlign.Left
        val trailing = if (rtl) TextAlign.Left else TextAlign.Right
        Column(
            Modifier
                .width(labelWidth)
                .padding(
                    top = u * CassetteLayout.WRITING_TOP,
                    start = u * CassetteLayout.WRITING_LEADING,
                    end = u * CassetteLayout.WRITING_TRAILING,
                ),
            verticalArrangement = Arrangement.spacedBy(u * WRITING_GAP),
        ) {
            val shown = remember { ShownLines() }
            val dateShown = remember { ShownLines() }
            Row(horizontalArrangement = Arrangement.spacedBy(u * CassetteLayout.SIDE_GAP)) {
                Text(
                    "A",
                    modifier = Modifier.alignByBaseline(),
                    style = ObjectType.caps(sideSize, 0f).merge(TextStyle(fontWeight = FontWeight(SIDE_WEIGHT))),
                    color = CassettePalette.SIDE,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    title,
                    modifier =
                        Modifier
                            .weight(1f)
                            .alignByBaseline()
                            .drawWithCache {
                                val unit = u.toPx()
                                val thickness = max(CassetteLayout.RULE * unit, RULE_MIN_DP * this.density)
                                val lift = RULE_LIFT * unit
                                onDrawWithContent {
                                    drawContent()
                                    // A printed rule at the foot of the title's line, lifted a little, over the writing as iOS overlays it.
                                    drawRect(CassettePalette.RULE, Offset(0f, size.height - thickness - lift), Size(size.width, thickness))
                                }
                            }
                            // After the rule is laid out: the rule is drawn at the bound height, the box held to the lines it shows, so
                            // another script's taller line moves neither the rule nor the date (iOS moves them by a tenth of a unit).
                            .boundedLines(shown, TITLE_LINE_HEIGHT, ObjectType.HAND_ASCENT),
                    style =
                        ObjectType.hand(titleSize).merge(
                            TextStyle(
                                textDirection = TextDirection.Content,
                                textAlign = leading,
                                lineHeight = TITLE_LINE_HEIGHT.em,
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                            ),
                        ),
                    color = CassettePalette.PEN,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = objectAutoSize(titleSize, TITLE_MIN_SCALE),
                    onTextLayout = { shown.result = it },
                )
            }
            Text(
                date,
                // Held to the line it shows: a locale's own digits (Arabic, Burmese) fall to a taller face and must not run
                // down over the window.
                modifier = Modifier.fillMaxWidth().boundedLines(dateShown, DATE_LINE_HEIGHT, ObjectType.MONO_ASCENT),
                style =
                    ObjectType.mono(dateSize, DATE_WEIGHT).merge(
                        TextStyle(
                            textDirection = TextDirection.Content,
                            textAlign = trailing,
                            lineHeight = DATE_LINE_HEIGHT.em,
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                        ),
                    ),
                color = CassettePalette.DATE,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = objectAutoSize(dateSize, DATE_MIN_SCALE),
                onTextLayout = { dateShown.result = it },
            )
        }
    }

    /** The pebble printed on the label like a studio's mark, its emotion under it. */
    @Composable
    private fun StampAndEmotion(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
        emotion: String?,
        stone: StonePalette,
        u: Dp,
    ) {
        val top = u * CassetteLayout.WINDOW_TOP
        val height = u * (CassetteLayout.LABEL_HEIGHT - CassetteLayout.BAND - CassetteLayout.WINDOW_TOP)
        val stampWidth = u * CassetteLayout.STAMP
        val emotionSize = with(LocalDensity.current) { (u * CassetteLayout.EMOTION).toSp() }
        Column(
            Modifier.offset(u * STAMP_X, top).size(u * 2 * (CassetteLayout.STAMP_CENTRE - 1), height),
            verticalArrangement = Arrangement.spacedBy(u * STAMP_GAP, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PebbleMark(
                sealed = snapshot.hasPebble,
                room = PebbleMarkGeometry.frame(stampWidth, snapshot.valence),
                landing = context.markLanding,
            ) {
                PebbleInkStamp(snapshot.valence, snapshot.glyph, context.palette, snapshot.stoneSeed, stampWidth)
            }
            if (emotion != null) {
                Text(
                    emotion,
                    style =
                        ObjectType
                            .caps(emotionSize, CassetteLayout.EMOTION_TRACKING)
                            .merge(TextStyle(textDirection = TextDirection.Content)),
                    color = stone.shaded,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = objectAutoSize(emotionSize, EMOTION_MIN_SCALE),
                )
            }
        }
    }

    /** The people printed on the band: the band is printed, its inks are the day's whatever the scheme. */
    @Composable
    private fun People(
        snapshot: MomentObjectSnapshot,
        souls: MomentObjectContext,
        darkInk: Boolean,
        rtl: Boolean,
        u: Dp,
        labelWidth: Dp,
    ) {
        val namesSize = with(LocalDensity.current) { (u * CassetteLayout.NAMES).toSp() }
        Box(
            Modifier
                .offset(0.dp, u * (CassetteLayout.LABEL_HEIGHT - CassetteLayout.BAND))
                .size(labelWidth, u * CassetteLayout.BAND)
                .padding(horizontal = u * CassetteLayout.WRITING_LEADING),
            contentAlignment = if (rtl) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft,
        ) {
            ObjectPeopleLine(
                snapshot = snapshot,
                context = souls,
                namedInFull = CassetteLayout.NAMED_IN_FULL,
                markSide = u * CassetteLayout.MARK,
                nameStyle = ObjectType.caps(namesSize, CassetteLayout.NAMES_TRACKING),
                ink = if (darkInk) LightScheme.onSurface else LightScheme.onPrimary,
                uppercase = true,
                maxLines = 1,
            )
        }
    }
}
