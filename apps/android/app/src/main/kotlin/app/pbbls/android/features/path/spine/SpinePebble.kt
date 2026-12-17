package app.pbbls.android.features.path.spine

import android.icu.text.ListFormatter
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.CalendarLabels
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.core.ui.render.stone.LitStone
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.StoneMotion
import app.pbbls.android.core.ui.render.stone.StoneRipple
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.rememberStonePressState
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.features.path.card.logic.CardFlight
import app.pbbls.android.features.path.spine.SpineLayout.CARD_ANCHOR
import app.pbbls.android.features.path.spine.SpineLayout.COL_X
import app.pbbls.android.features.path.spine.SpineLayout.PAD_R
import app.pbbls.android.features.path.spine.SpineLayout.SPINE_X
import app.pbbls.android.features.path.spine.logic.EntryTypes
import app.pbbls.android.features.path.spine.logic.PeopleLines
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val TAG = "spine-pebble"

/** The leader from the line to a card. */
private val LEADER = 1.dp

/** The card's people strip: glyphs of `4u`, type in card units. */
internal const val CARD_GLYPH_UNITS = 4f

/**
 * One moment on the Spine (#1122, spec §The feed): its lit stone on the margin
 * line and, in the column, a Deck card when it has a photo or the entry set as
 * type when it has not. Pressing the stone dips it, ripples the ground and
 * glints, then opens the moment once the dip has landed (`OPEN_DELAY_MS`);
 * pressing the card or the entry opens at once and plays the stone's press all
 * the same. A long press on the card or entry offers to delete, as the row did.
 *
 * A moment that is not a pebble yet (`pebble == null`) is a blank stone at
 * medium size and is announced as "not a pebble yet". Every id here is the
 * moment's; the stone's grain is seeded by the pebble's id when there is one.
 *
 * @param palette the pebble's emotion palette; null for a blank stone.
 * @param personsOrder soul ids in persons-of-the-week order, for the people line.
 * @param aspect the session's ratio cache; null in previews.
 * @param zone the zone the date and time print in: the week's.
 * @param pressRequests the week's asks to press a stone without opening it; this stone
 *   claims the one that names it.
 * @param ratioOverride a primed photo ratio, for previews with no cache.
 * @param photoOverride `(original, thumb)` URLs for previews; `null to null`
 *   shows the tinted field and never signs.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23), from the Path's ViewModel:
 *   asked at each press tick and for the long press's own buzz.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpinePebble(
    moment: PathMoment,
    palette: EmotionPalette?,
    soulsById: Map<String, SoulWithGlyph>,
    personsOrder: List<String>,
    aspect: SnapAspectCache?,
    zone: ZoneId,
    pressRequests: StonePressRequests,
    onOpen: (PathMoment, CardFace) -> Unit,
    onRequestDelete: (PathMoment) -> Unit,
    hapticsOn: () -> Boolean,
    modifier: Modifier = Modifier,
    ratioOverride: Float? = null,
    photoOverride: Pair<String?, String?>? = null,
) {
    val colors = PebblesTheme.spine.colors
    val type = PebblesTheme.spine.type
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val reduceMotion by rememberUpdatedState(rememberReduceMotion())
    val haptics = rememberTapHaptics(hapticsOn)
    val press = rememberStonePressState()

    val pebble = moment.pebble
    val valence = moment.valence
    val blank = pebble == null
    val prefix = moment.firstSnapPath
    val hasCard = prefix != null
    val size = valence.sizeGroup
    val entryType = remember(valence) { EntryTypes.entry(valence.intensity, valence.polarity) }
    val anchor = if (hasCard) CARD_ANCHOR else entryType.anchorDp.dp
    val stoneWidth = StoneGeometry.STONE_WIDTH_DP.getValue(size).dp
    val stoneHeight = StoneGeometry.outlineBox(size).let { stoneWidth * (it.height / it.width) }
    val seed = remember(pebble?.id, moment.id) { UuidHash.fnv1a(pebble?.id ?: moment.id) }

    val zoned = remember(moment.happenedAt, zone) { moment.happenedAt.atZoneSameInstant(zone) }
    val date = remember(zoned, locale) { zoned.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)) }
    val time = remember(zoned, locale) { zoned.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)) }
    val weekday = remember(zoned, locale) { CalendarLabels.shortWeekday(zoned.dayOfWeek, locale) }

    val emotionName = pebble?.emotion?.let { ReferenceStrings.referenceName(ReferenceType.EMOTION, it.slug, it.name) } ?: ""
    val emotionInk = remember(palette, colors) { palette?.let { StoneTones.spot(it.toStonePalette(), colors.isNight) } ?: colors.ink2 }

    val souls = pebble?.souls ?: emptyList()
    val line = remember(souls, personsOrder, locale) { PeopleLines.of(souls.map { it.id }, personsOrder, locale) }
    val namesById = remember(souls) { souls.associate { it.id to it.name } }
    // Everyone, as the web's `withNames` does, in the server's order, as the locale lists.
    val names = remember(souls, locale) { if (souls.isEmpty()) "" else ListFormatter.getInstance(locale).format(souls.map { it.name }) }

    val deleteLabel = stringResource(R.string.pebble_delete)
    val sentence =
        stoneDescription(
            name = moment.name,
            date = date,
            time = time,
            kind = stringResource(stoneKindRes(size, valence.polarity)),
            emotion = emotionName,
            names = names,
            blank = blank,
            strings =
                StoneDescriptionStrings(
                    stone = stringResource(R.string.path_spine_stone_a11y),
                    blank = stringResource(R.string.path_spine_blank_a11y),
                    withNames = stringResource(R.string.path_spine_with_names),
                    untitled = stringResource(R.string.path_spine_untitled),
                ),
        )
    // The mark is decorative and the slot reads as one element, so the voice is said here, after the sentence.
    val description = withVoiceNote(sentence, moment.hasVoice, stringResource(R.string.voice_mark))

    // The photo: signed once per prefix through the ambient cache, unless a preview
    // hands the URLs in. Keyed on the prefix, so a recycled row never shows the last
    // moment's cover while this one signs.
    val urls = LocalSnapURLCache.current
    var photo by remember(prefix) { mutableStateOf(photoOverride) }
    LaunchedEffect(prefix, urls) {
        if (photo == null && urls != null && prefix != null) {
            photo =
                runCatchingCancellable { urls.signedUrls(prefix).let { it.original to it.thumb } }
                    .onFailure { Log.e(TAG, "snap sign failed for $prefix", it) }
                    .getOrNull()
        }
    }
    var ratio by remember(prefix) { mutableStateOf(ratioOverride ?: prefix?.let { aspect?.cached(it) }) }
    LaunchedEffect(prefix, aspect) {
        if (ratio == null && aspect != null && prefix != null) ratio = aspect.ratio(prefix)
    }

    // The press choreography (spec §Press, ripple, glint): the stone opens once the dip
    // has landed; the card or entry opens at once and plays the press all the same.
    // One open at a time: a second tap on the stone replaces the pending open.
    var openJob by remember { mutableStateOf<Job?>(null) }
    val pressStone = {
        haptics(TapHaptic.SELECTION)
        scope.launch { press.press(reduceMotion) }
        openJob?.cancel()
        openJob =
            scope.launch {
                delay(if (reduceMotion) 0L else StoneMotion.OPEN_DELAY_MS)
                // A bare moment has no verso, so its stone opens the recto too.
                onOpen(moment, if (moment.pebble != null) CardFace.VERSO else CardFace.RECTO)
            }
    }
    val openNow = {
        haptics(TapHaptic.SELECTION)
        // A stone tap followed by a card tap within the delay opens once.
        openJob?.cancel()
        openJob = null
        onOpen(moment, CardFace.RECTO)
        scope.launch { press.press(reduceMotion) }
        Unit
    }
    // The ask is state, not a flow: a stone the scroll has just composed reads it on its
    // first frame, where a flow emitted before its collector started would be lost. Claimed
    // once, so a stone scrolled away and back does not press again on the same ask.
    LaunchedEffect(pressRequests, moment.id) {
        snapshotFlow { pressRequests.pending?.takeIf { it.momentId == moment.id } }
            .filterNotNull()
            .collect { request ->
                pressRequests.claim(request)
                haptics(TapHaptic.SELECTION)
                launch { press.press(reduceMotion) }
            }
    }

    // Where the stone and its hit box sit: the web's geometry, overhang and all (see
    // StoneRowGeometry for why nothing here may clip).
    val geometry = remember(anchor, stoneWidth, stoneHeight) { stoneRowGeometry(anchor, stoneWidth, stoneHeight) }
    var menu by remember { mutableStateOf(false) }

    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = geometry.minHeight)
            .testTag(JourneyTags.PATH_PEBBLE_ROW)
            .drawBehind {
                // A card hangs off its stone by a leader, from the line to the column's edge.
                if (hasCard) {
                    val y = anchor.toPx()
                    drawLine(colors.line, Offset(SPINE_X.toPx(), y), Offset(COL_X.toPx(), y), LEADER.toPx())
                }
            },
    ) {
        // The card or the entry: one button read once, with the delete as its long-press action.
        // The entry's button spans the column, as the web's does over its block (a short
        // name is not a small target); the card's button is the card, inside its shape, so
        // the ripple keeps the corners and the blank beside a narrow card opens nothing.
        val button =
            Modifier.combinedClickable(
                role = Role.Button,
                onLongClick = { menu = true },
                // The long press's buzz asks the switch too (iOS `pebblesContextMenu`).
                hapticFeedbackEnabled = hapticsOn(),
                onClick = openNow,
            )
        Box(
            Modifier
                .padding(start = COL_X, end = PAD_R)
                .then(if (hasCard) Modifier else Modifier.fillMaxWidth())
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
                }.then(if (hasCard) Modifier else button),
        ) {
            if (hasCard) {
                SpineCard(
                    button = button,
                    // The card's end of its flight to the held card. Only the card's press
                    // flies: the held card opened verso up by the stone takes no part, and
                    // an entry has no card, so both open with the page's fade-through. A
                    // bare moment's photo card has no held card to fly to: it opens as the
                    // bare page.
                    shell = sharedCardBounds(moment.id, enabled = CardFlight.spineCardFlies(hasCard, moment.pebble != null)),
                    moment = moment,
                    palette = palette,
                    ratio = ratio,
                    photoUrl = photo?.first,
                    thumbUrl = photo?.second,
                    weekday = weekday,
                    time = time,
                    emotionName = emotionName,
                    people =
                        if (line.named.isEmpty()) {
                            null
                        } else {
                            { u: Dp ->
                                val uSp = with(density) { u.toSp().value }
                                PeopleLine(
                                    line = line,
                                    namesById = namesById,
                                    soulsById = soulsById,
                                    style = type.cardMore(uSp),
                                    glyphSize = with(density) { (u * CARD_GLYPH_UNITS).toSp() },
                                    asStrip = true,
                                    nameStyle = type.cardSoul(uSp),
                                    moreStyle = type.cardMore(uSp),
                                    othersStyle = type.cardOthers(uSp),
                                    glyphInk = colors.ink,
                                )
                            }
                        },
                )
            } else {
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
                                    soulsById = soulsById,
                                    style = type.people,
                                    glyphSize = ENTRY_GLYPH_SIZE,
                                )
                            }
                        },
                )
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

        // The stone, centred on the line at the anchor: the ripple under it, overflowing
        // freely, then the lit stone in its exact box. Neither carries a click.
        press.rippleToken?.let { token ->
            StoneRipple(
                valence = valence,
                blank = blank,
                token = token,
                onDone = press::rippleDone,
                modifier = Modifier.offset(geometry.stoneLeft, geometry.stoneTop),
            )
        }
        LitStone(
            valence = valence,
            palette = palette,
            glyph = pebble?.glyph,
            seed = seed,
            press = press,
            modifier = Modifier.offset(geometry.stoneLeft, geometry.stoneTop),
        )
        // The hit box over it, invisible and wider than the stone: the box the stone
        // draws in stays exact, so growing the target never moves it off the line. The
        // stone is its own touch feedback, so no indication here.
        Box(
            Modifier
                .offset(geometry.hitLeft, geometry.hitTop)
                .size(geometry.hitWidth, geometry.hitHeight)
                .testTag(JourneyTags.PATH_PEBBLE_STONE)
                .semantics { contentDescription = description }
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = pressStone),
        )
    }
}

/** One ask from the week's contents to press a stone without opening it; [seq] tells two asks for one stone apart. */
internal data class PressRequest(
    val momentId: String,
    val seq: Int,
)

/**
 * The contents' asks (spec D8): the week sets one, the stone it names claims it. State
 * rather than a `SharedFlow`, so a stone composed by the scroll that precedes the ask
 * still sees it; claimed, so it is pressed once.
 */
internal class StonePressRequests {
    private var seq = 0

    var pending by mutableStateOf<PressRequest?>(null)
        private set

    fun request(momentId: String) {
        pending = PressRequest(momentId, ++seq)
    }

    /** Takes [request] if it is still the pending one. */
    fun claim(request: PressRequest) {
        if (pending == request) pending = null
    }

    /** Drops a pending ask: the week it belonged to is gone. */
    fun cancel() {
        pending = null
    }
}
