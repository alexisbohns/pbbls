package app.pbbls.android.features.path.spine

import android.icu.text.ListFormatter
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.core.ui.render.stone.StoneMotion.Dip
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.features.path.card.logic.CardFlight
import app.pbbls.android.features.path.objects.DrawnObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.pathWidth
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.resolveDrawing
import app.pbbls.android.features.path.spine.logic.CardSizes
import app.pbbls.android.features.path.spine.logic.PeopleLines
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The card's people strip: glyphs of `4u`, type in card units. */
internal const val CARD_GLYPH_UNITS = 4f

/** The line round an object a keyboard holds, and its distance from the object's frame: the card picker's ring. */
private val FOCUS_OUTLINE_WIDTH = 2.dp
private val FOCUS_OUTLINE_GAP = 3.dp

/**
 * One moment's slot on the Path (iOS `SpineSlot`): its resolved object, or the text entry for a stored
 * `classic` with no photo. The slot is one button read once: a tap plays the selection haptic, lets the row
 * press ([onPress]) and opens ([onOpen]); a long press offers to delete. The object carries the shared
 * bounds the held card's flight starts from. The row around it (the rail's [SpinePebble], the open layout's
 * object row) owns the stone, the leader and the padding.
 *
 * Every moment is drawn as its model through [DrawnObject]: `classic` inside the card's shell (ripple clipped
 * at the corners), any other model bare, with a light scale under a finger instead (none under Reduce Motion).
 * A moment with no pebble draws its proposal, unsealed. The photo is the model's to sign.
 *
 * @param palette the pebble's emotion palette, always handed to the model; null for a blank stone.
 * @param soulsById the souls by lowercased id ([slotSouls], once per week): the snapshot's own ids are lowercased.
 * @param personsOrder soul ids in persons-of-the-week order, lowercased ([slotOrder]), for the people line.
 * @param aspect the session's ratio cache; null in previews.
 * @param column the width the column gives the slot; an object is sized by it ([slotWidth]).
 * @param description what the slot says as one button ([rememberSlotDescription]): built once by the row, which hands it to its
 *   stone too.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23): asked at the tap and for the long press's own buzz.
 * @param onPress the row's own press, played before [onOpen] (the rail presses its stone).
 * @param ratioOverride a primed photo ratio, for previews with no cache.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpineSlot(
    moment: PathMoment,
    palette: EmotionPalette?,
    soulsById: Map<String, SoulWithGlyph>,
    personsOrder: List<String>,
    aspect: SnapAspectCache?,
    column: Dp,
    description: String,
    hapticsOn: () -> Boolean,
    onPress: () -> Unit,
    onOpen: (PathMoment) -> Unit,
    onRequestDelete: (PathMoment) -> Unit,
    modifier: Modifier = Modifier,
    ratioOverride: Float? = null,
) {
    val haptics = rememberTapHaptics(hapticsOn)
    val reduceMotion = rememberReduceMotion()
    val drawsObject = remember(moment) { MomentObjects.drawsObject(moment) }
    val prefix = moment.firstSnapPath

    // The photo's shape: probed once per prefix through the session's cache, then eased as the card eases it.
    var ratio by remember(prefix) { mutableStateOf(ratioOverride ?: prefix?.let { aspect?.cached(it) }) }
    LaunchedEffect(prefix, aspect) {
        if (ratio == null && aspect != null && prefix != null) ratio = aspect.ratio(prefix)
    }
    val eased by animateFloatAsState(
        targetValue = ratio ?: CardSizes.PENDING_RATIO,
        animationSpec = if (reduceMotion) snap() else tween(ASPECT_MS, easing = EaseOut),
        label = "spine-slot-aspect",
    )
    // The model is the settled ratio's, so it cannot change mid-ease; the drawing follows the eased one.
    val spec = remember(moment, ratio) { MomentObjects.resolve(moment.pebble?.skin, { MomentObjectSnapshot.from(moment, ratio) }) }
    val snapshot = remember(moment, eased) { MomentObjectSnapshot.from(moment, if (prefix == null) null else eased) }
    val width = resolveDrawing(spec).pathWidth(snapshot, column.value)

    val objectContext =
        remember(palette, soulsById, personsOrder) {
            MomentObjectContext(palette = palette, soulsById = soulsById, soulOrder = personsOrder, form = MomentObjectForm.PATH)
        }

    val deleteLabel = stringResource(R.string.pebble_delete)

    val openNow = {
        haptics(TapHaptic.SELECTION)
        onPress()
        onOpen(moment)
    }
    var menu by remember { mutableStateOf(false) }

    // One button read once, with the delete as its long-press action. The entry's button spans the column, as the
    // web's does over its block (a short name is not a small target); a card's is inside its shape, so the ripple
    // keeps the corners; an object's is its own frame, with no ripple.
    val interaction = remember { MutableInteractionSource() }
    val shell = drawsObject && spec.wearsCardShell
    val ripple = if (drawsObject && !shell) null else LocalIndication.current
    val button =
        Modifier.combinedClickable(
            interactionSource = interaction,
            indication = ripple,
            role = Role.Button,
            onLongClick = { menu = true },
            // The long press's buzz asks the switch too (iOS `pebblesContextMenu`).
            hapticFeedbackEnabled = hapticsOn(),
            onClick = openNow,
        )
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    // A bare object has no ripple to show a keyboard's focus, so it is outlined; the others show it in theirs.
    val outlined = focused && drawsObject && !shell
    val scale by animateFloatAsState(
        targetValue = if (pressed && drawsObject && !shell && !reduceMotion) Dip.OBJECT_SCALE else 1f,
        // The stone's own dip reaches its low at DIP_AT of its length, on its easing.
        animationSpec = tween((Dip.DURATION * Dip.DIP_AT).toInt(), easing = Dip.EASING),
        label = "spine-slot-press",
    )

    Box(
        modifier
            .then(if (drawsObject) Modifier else Modifier.fillMaxWidth())
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    openNow()
                    true
                }
                onLongClick(label = deleteLabel) {
                    menu = true
                    true
                }
            }.then(if (drawsObject) Modifier else button)
            .then(if (outlined) Modifier.focusOutline(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier),
    ) {
        if (drawsObject) {
            DrawnObject(
                spec = spec,
                snapshot = snapshot,
                width = width,
                context = objectContext,
                modifier =
                    sharedCardBounds(
                        moment.id,
                        width,
                        // A bare moment has no held card to fly to until its page holds the object (part 5).
                        enabled = CardFlight.spineCardFlies(drawsObject) && moment.pebble != null,
                    ).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                button = button,
            )
        } else {
            SpineSlotEntry(moment = moment, palette = palette, souls = soulsById, order = personsOrder)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = deleteLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                leadingIcon = {
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.TRASH,
                        size = PbblsGlyphSize.ROW,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    menu = false
                    onRequestDelete(moment)
                },
            )
        }
    }
}

/**
 * A thin line drawn round the node, outside its bounds: it moves nothing, and it is no part of the object's raster or of
 * the bounds its flight starts from.
 */
private fun Modifier.focusOutline(
    color: Color,
    shape: Shape,
): Modifier =
    drawWithCache {
        val stroke = FOCUS_OUTLINE_WIDTH.toPx()
        // To the middle of the line.
        val out = FOCUS_OUTLINE_GAP.toPx() + stroke / 2
        val outline = shape.createOutline(Size(size.width + 2 * out, size.height + 2 * out), layoutDirection, this)
        onDrawWithContent {
            drawContent()
            translate(-out, -out) { drawOutline(outline, color, style = Stroke(stroke)) }
        }
    }

/** The stored `classic` with no photo, set as type (rule set §No-photo entry): the Path's text line. */
@Composable
private fun SpineSlotEntry(
    moment: PathMoment,
    palette: EmotionPalette?,
    souls: Map<String, SoulWithGlyph>,
    order: List<String>,
) {
    val colors = PebblesTheme.spine.colors
    val type = PebblesTheme.spine.type
    val locale = LocalConfiguration.current.locales[0]
    val pebble = moment.pebble
    val emotionName = pebble?.emotion?.let { ReferenceStrings.referenceName(ReferenceType.EMOTION, it.slug, it.name) } ?: ""
    val emotionInk = remember(palette, colors) { palette?.let { StoneTones.spot(it.toStonePalette(), colors.isNight) } ?: colors.ink2 }
    val pebbleSouls = pebble?.souls ?: emptyList()
    val line = remember(pebbleSouls, order, locale) { PeopleLines.of(pebbleSouls.map { it.id.lowercase() }, order, locale) }
    val namesById = remember(pebbleSouls) { pebbleSouls.associate { it.id.lowercase() to it.name } }
    SpineEntry(
        moment = moment,
        emotionName = emotionName,
        emotionInk = emotionInk,
        people =
            if (line.named.isEmpty()) {
                null
            } else {
                {
                    PeopleLine(
                        line = line,
                        namesById = namesById,
                        soulsById = souls,
                        style = type.people,
                        glyphSize = ENTRY_GLYPH_SIZE,
                    )
                }
            },
    )
}

/**
 * The width [moment] is drawn at in a column [column] dp wide, at photo ratio [ratio]: its model's own rule
 * (`classic` by [CardSizes], any other by its aspect, under the intensity's height cap). The open layout centres by it.
 * A stored `classic` with no photo is a text line and has no width of its own: callers check
 * [MomentObjects.drawsObject] first.
 */
internal fun slotWidth(
    moment: PathMoment,
    ratio: Float?,
    column: Float,
): Float {
    val snapshot = MomentObjectSnapshot.from(moment, ratio)
    val spec = MomentObjects.resolve(moment.pebble?.skin, { snapshot })
    return resolveDrawing(spec).pathWidth(snapshot, column).value
}

/** The souls the models draw glyphs from, by lowercased id: the snapshot's own ids are lowercased, whatever the server cased. */
internal fun slotSouls(souls: Map<String, SoulWithGlyph>): Map<String, SoulWithGlyph> =
    if (souls.keys.all { it == it.lowercase() }) souls else souls.mapKeys { it.key.lowercase() }

/** The persons-of-the-week order in the same lowercased ids. */
internal fun slotOrder(order: List<String>): List<String> = if (order.all { it == it.lowercase() }) order else order.map { it.lowercase() }

/**
 * The moment's description (spec §Accessibility): the slot reads it as one button, and the rail's stone says it too.
 * The voice note is mentioned after the sentence; the mark itself is decorative.
 */
@Composable
internal fun rememberSlotDescription(
    moment: PathMoment,
    zone: ZoneId,
): String {
    val locale = LocalConfiguration.current.locales[0]
    val pebble = moment.pebble
    val valence = moment.valence
    val zoned = remember(moment.happenedAt, zone) { moment.happenedAt.atZoneSameInstant(zone) }
    val date = remember(zoned, locale) { zoned.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)) }
    val time = remember(zoned, locale) { zoned.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)) }
    val emotionName = pebble?.emotion?.let { ReferenceStrings.referenceName(ReferenceType.EMOTION, it.slug, it.name) } ?: ""
    val souls = pebble?.souls ?: emptyList()
    // Everyone, as the web's `withNames` does, in the server's order, as the locale lists.
    val names = remember(souls, locale) { if (souls.isEmpty()) "" else ListFormatter.getInstance(locale).format(souls.map { it.name }) }
    val sentence =
        stoneDescription(
            name = moment.name,
            date = date,
            time = time,
            kind = stringResource(stoneKindRes(valence.sizeGroup, valence.polarity)),
            emotion = emotionName,
            names = names,
            blank = pebble == null,
            strings =
                StoneDescriptionStrings(
                    stone = stringResource(R.string.path_spine_stone_a11y),
                    blank = stringResource(R.string.path_spine_blank_a11y),
                    withNames = stringResource(R.string.path_spine_with_names),
                    untitled = stringResource(R.string.path_spine_untitled),
                ),
        )
    return withVoiceNote(sentence, moment.hasVoice, stringResource(R.string.voice_mark))
}
