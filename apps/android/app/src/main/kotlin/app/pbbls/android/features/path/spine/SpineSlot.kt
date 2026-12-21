package app.pbbls.android.features.path.spine

import android.icu.text.ListFormatter
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import app.pbbls.android.R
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
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.features.path.card.logic.CardFlight
import app.pbbls.android.features.path.spine.logic.PeopleLines
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val TAG = "spine-pebble"

/** The card's people strip: glyphs of `4u`, type in card units. */
internal const val CARD_GLYPH_UNITS = 4f

/**
 * One moment's slot on the Path (iOS `SpineSlot`): the Deck card when it has a photo, or the
 * entry set as type when it has not, as one button read once. A tap plays the selection haptic,
 * lets the row press ([onPress]) and opens ([onOpen]); a long press offers to delete. The row
 * around it (the rail's [SpinePebble]) owns the stone and the leader.
 *
 * @param palette the pebble's emotion palette; null for a blank stone.
 * @param personsOrder soul ids in persons-of-the-week order, for the people line.
 * @param aspect the session's ratio cache; null in previews.
 * @param zone the zone the date and time print in: the week's.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23): asked at the tap and for the long press's own buzz.
 * @param onPress the row's own press, played before [onOpen] (the rail presses its stone).
 * @param ratioOverride a primed photo ratio, for previews with no cache.
 * @param photoOverride `(original, thumb)` URLs for previews; `null to null`
 *   shows the tinted field and never signs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpineSlot(
    moment: PathMoment,
    palette: EmotionPalette?,
    soulsById: Map<String, SoulWithGlyph>,
    personsOrder: List<String>,
    aspect: SnapAspectCache?,
    zone: ZoneId,
    hapticsOn: () -> Boolean,
    onPress: () -> Unit,
    onOpen: (PathMoment) -> Unit,
    onRequestDelete: (PathMoment) -> Unit,
    modifier: Modifier = Modifier,
    ratioOverride: Float? = null,
    photoOverride: Pair<String?, String?>? = null,
) {
    val colors = PebblesTheme.spine.colors
    val type = PebblesTheme.spine.type
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales[0]
    val haptics = rememberTapHaptics(hapticsOn)

    val pebble = moment.pebble
    val prefix = moment.firstSnapPath
    val hasCard = prefix != null

    val zoned = remember(moment.happenedAt, zone) { moment.happenedAt.atZoneSameInstant(zone) }
    val time = remember(zoned, locale) { zoned.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)) }
    val weekday = remember(zoned, locale) { CalendarLabels.shortWeekday(zoned.dayOfWeek, locale) }

    val emotionName = pebble?.emotion?.let { ReferenceStrings.referenceName(ReferenceType.EMOTION, it.slug, it.name) } ?: ""
    val emotionInk = remember(palette, colors) { palette?.let { StoneTones.spot(it.toStonePalette(), colors.isNight) } ?: colors.ink2 }

    val souls = pebble?.souls ?: emptyList()
    val line = remember(souls, personsOrder, locale) { PeopleLines.of(souls.map { it.id }, personsOrder, locale) }
    val namesById = remember(souls) { souls.associate { it.id to it.name } }

    val deleteLabel = stringResource(R.string.pebble_delete)
    val description = rememberSlotDescription(moment, zone)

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

    val openNow = {
        haptics(TapHaptic.SELECTION)
        onPress()
        onOpen(moment)
    }
    var menu by remember { mutableStateOf(false) }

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
        modifier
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
                // flies: an entry has no card, so it opens with the page's fade-through. A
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
}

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
