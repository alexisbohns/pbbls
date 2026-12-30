package app.pbbls.android.features.path.flow.steps

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.ListGroup
import app.pbbls.android.core.designsystem.ListGroupHeader
import app.pbbls.android.core.designsystem.ListGroupItemScope
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.MomentNameText
import app.pbbls.android.core.ui.stones.MomentStone
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyColumn
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyFrame
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyHapticPlaying
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyLayout
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyPlaces
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonySkipArea
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyStage
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyState
import app.pbbls.android.features.path.complete.ceremony.SuccessStone
import app.pbbls.android.features.path.complete.ceremony.rememberStoneCeremony
import app.pbbls.android.features.path.complete.ceremony.rememberStoneCeremonyVibrator
import java.time.LocalDate

private val ChevronSize = 16.dp

private val ValueWidth = 140.dp

/**
 * Make it richer (record-flow D12), entered through the stone reveal ceremony (#1692), ports iOS `CompleteRicherStep`: the
 * finished stone is set down large, born, held on Continue, then sent to its day in the week while the page comes in under
 * it: the name, "+N karma", the week, then rows that each edit the finished pebble. Android draws them as M3 grouped list
 * items, not iOS's rows. The second Continue ([onDone]) opens "Sa carte", or lands the flow when there is none;
 * [onRecordAnother] is null when the host cannot start another capture (the held card). [onSettled] is told once the
 * ceremony has come to rest.
 *
 * A high-distress pebble ([quiet]) stays quiet: the calm sentence replaces the karma line, and "Get support" is within reach
 * from the pause on. The rows still show.
 *
 * The emotions' [families], the collections and every value arrive as parameters, and each row reports its
 * tap up ([onEditCollection] with null removes), so previews drive it without a client. [nameLoaded] is false
 * until the moment has been read, so a name that is still on its way is not drawn as "Untitled".
 */
@Composable
fun RecordRicherStep(
    pebbleId: String,
    name: String?,
    nameLoaded: Boolean,
    happenedAt: LocalDate?,
    glyph: PebbleGlyph?,
    karmaDelta: Int?,
    valence: Valence,
    families: List<String>?,
    collections: List<PebbleCollection>,
    collectionId: String?,
    sharing: String?,
    hasWords: Boolean,
    hasVoice: Boolean,
    isEditing: Boolean,
    editError: String?,
    quiet: Boolean,
    hapticsOn: () -> Boolean,
    onEditCollection: (String?) -> Unit,
    onWhoCanSee: () -> Unit,
    onAddWords: () -> Unit,
    onDone: () -> Unit,
    onOpenSupport: () -> Unit,
    modifier: Modifier = Modifier,
    onSettled: () -> Unit = {},
    onRecordAnother: (() -> Unit)? = null,
    haptics: StoneCeremonyHapticPlaying = rememberStoneCeremonyVibrator(hapticsOn),
) {
    val stone = remember(pebbleId, valence, glyph, families) { SuccessStone(pebbleId, valence, glyph, families) }
    val markedDay = remember(happenedAt) { happenedAt?.let { date -> richerWeek(date).indexOfFirst { it.isMarked } } ?: 0 }
    val ceremony = rememberStoneCeremony(stone, markedDay, haptics, onSettled)
    val places = remember { StoneCeremonyPlaces() }
    val hero = StoneCeremonyLayout.heroSize(stone.size)
    val landing = StoneCeremonyLayout.landingSize(stone.size)

    // The landed stone: the flying one goes to its place, and gives way to it once all is still.
    val landed: @Composable () -> Unit = {
        Box(
            Modifier.onGloballyPositioned { places.cell = it }.graphicsLayer {
                alpha = ceremony.frame.cellStoneOpacity
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) { MomentStone(valence, pebbleId, families, glyph, landing.width) }
    }

    Column(
        modifier
            .fillMaxSize()
            // A tap that no control takes skips to the next rest. Once still, the controls alone listen.
            .then(
                if (ceremony.isRunning) {
                    Modifier.pointerInput(ceremony) { detectTapGestures { ceremony.tapOutside() } }
                } else {
                    Modifier
                },
            ),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val regionHeight = maxHeight
            Column(
                Modifier
                    .fillMaxSize()
                    // Still while the ceremony plays: the column places the hero from the page's top.
                    .verticalScroll(rememberScrollState(), enabled = ceremony.acceptsInput)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            ) {
                StoneCeremonyColumn(
                    regionHeight = regionHeight,
                    regionTop = Spacing.lg,
                    hero = hero,
                    textDrop = { ceremony.frame.textDrop },
                    stone = { if (happenedAt == null) Box(Modifier.clearAndSetSemantics {}) { landed() } },
                    text = { NameAndKarma(ceremony, name, nameLoaded, karmaDelta, quiet) },
                    week = {
                        happenedAt?.let {
                            RicherWeekRow(
                                date = it,
                                slotHeight = StoneCeremonyLayout.slotHeight(stone.size),
                                dayOpacity = { day -> ceremony.frame.dayOpacity[day] },
                                modifier = Modifier.padding(top = Spacing.sm).silentUnless(ceremony.acceptsInput),
                                stone = landed,
                            )
                        }
                    },
                    rows = {
                        Column(
                            Modifier.fillMaxWidth().silentUnless(ceremony.acceptsInput),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            RicherRows(
                                ceremony = ceremony,
                                collections = collections,
                                collectionId = collectionId,
                                sharing = sharing,
                                hasWords = hasWords,
                                wordsEarn = !hasVoice && !quiet,
                                enabled = !isEditing,
                                onEditCollection = onEditCollection,
                                onWhoCanSee = onWhoCanSee,
                                onAddWords = onAddWords,
                            )
                            editError?.let {
                                Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    },
                    centre = { Spacer(Modifier.size(hero).onGloballyPositioned { places.centre = it }) },
                )
            }
            StoneCeremonyStage(
                state = ceremony,
                stone = stone,
                places = places,
                followsPhone = true,
                modifier = Modifier.matchParentSize().onGloballyPositioned { places.stage = it },
            )
            StoneCeremonySkipArea(ceremony, hero, places)
        }
        RicherBar(ceremony, quiet, onDone, onOpenSupport, onRecordAnother)
    }
}

/** The name, then what the pebble earned, or the calm sentence. Read aloud where the ceremony rests. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NameAndKarma(
    ceremony: StoneCeremonyState,
    name: String?,
    nameLoaded: Boolean,
    karmaDelta: Int?,
    quiet: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val isShown by remember(ceremony) { derivedStateOf { ceremony.frame.nameOpacity > 0f } }
    Column(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.silentUnless(isShown),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // User-authored, so never localized; a photo-only moment reads "Untitled" (R3, R12), but only once the moment is read.
        if (nameLoaded) {
            Box(Modifier.graphicsLayer { alpha = ceremony.frame.nameOpacity }) {
                MomentNameText(
                    name = name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
        val fades = Modifier.graphicsLayer { alpha = ceremony.frame.karmaOpacity }
        if (quiet) {
            // A high-distress pebble: no karma line, no celebration, support one tap away.
            Text(
                text = stringResource(R.string.record_success_quiet),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = fades,
            )
        } else if (karmaDelta != null && karmaDelta > 0) {
            val karmaLabel = stringResource(R.string.record_karma_a11y, karmaDelta)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = fades.clearAndSetSemantics { contentDescription = karmaLabel },
            ) {
                PbblsGlyphImage(
                    glyph = PbblsGlyph.KARMA_DOT,
                    size = PbblsGlyphSize.INLINE,
                    contentDescription = null,
                    tint = colors.primary,
                )
                Text(
                    text = stringResource(R.string.record_karma, karmaDelta),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colors.onSurface,
                )
            }
        }
    }
}

/**
 * One button from the pause to the end: Continue, and Continue again once the page is in, which goes on to the card. A
 * quiet pebble's "Get support" sits under it at the pause, then above it, with no instant where neither shows; "Record
 * another" takes the place under it. Every place is held, so nothing moves. What is not shown takes a tap as the page does.
 */
@Composable
private fun RicherBar(
    ceremony: StoneCeremonyState,
    quiet: Boolean,
    onDone: () -> Unit,
    onOpenSupport: () -> Unit,
    onRecordAnother: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val support = stringResource(R.string.record_success_get_support)
        if (quiet) FadingLink(support, ceremony, { it.actionsOpacity }, onOpenSupport)
        val isShown by remember(ceremony) { derivedStateOf { ceremony.frame.buttonOpacity > 0f } }
        PebblesPrimaryButton(
            text = stringResource(R.string.record_action_continue),
            // Before the page is in, Continue moves the ceremony on; it takes the tap from the first frame.
            onClick = { if (ceremony.acceptsInput) onDone() else ceremony.tapContinue() },
            modifier = Modifier.graphicsLayer { alpha = ceremony.frame.buttonOpacity }.silentUnless(isShown),
        )
        Box {
            onRecordAnother?.let {
                FadingLink(
                    text = stringResource(R.string.richer_record_another),
                    ceremony = ceremony,
                    opacity = { frame -> if (ceremony.acceptsInput) 1f else frame.actionsOpacity },
                    onClick = { if (ceremony.acceptsInput) it() else ceremony.tapOutside() },
                )
            }
            if (quiet) FadingLink(support, ceremony, { it.supportUnderContinue }, onOpenSupport, leaves = true)
        }
    }
}

/** Takes touches as soon as it shows. [leaves]: gone for good at the end, so that it covers nothing. */
@Composable
private fun FadingLink(
    text: String,
    ceremony: StoneCeremonyState,
    opacity: (StoneCeremonyFrame) -> Float,
    onClick: () -> Unit,
    leaves: Boolean = false,
) {
    val isShown by remember(ceremony, opacity) { derivedStateOf { opacity(ceremony.frame) > 0f } }
    if (leaves && !isShown) return
    TextButton(
        onClick = { if (isShown) onClick() else ceremony.tapOutside() },
        modifier = Modifier.graphicsLayer { alpha = opacity(ceremony.frame) }.silentUnless(isShown),
    ) { Text(text) }
}

/** Out of a screen reader's reach until it shows. */
private fun Modifier.silentUnless(isShown: Boolean): Modifier = if (isShown) this else clearAndSetSemantics {}

/** The rows' cascade: each comes in with a small rise. 0 is the header. */
private fun Modifier.cascade(
    ceremony: StoneCeremonyState,
    index: Int,
): Modifier =
    graphicsLayer {
        alpha = ceremony.frame.rowOpacity[index]
        translationY =
            ceremony.frame.rowRise[index]
                .dp
                .toPx()
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RicherRows(
    ceremony: StoneCeremonyState,
    collections: List<PebbleCollection>,
    collectionId: String?,
    sharing: String?,
    hasWords: Boolean,
    wordsEarn: Boolean,
    enabled: Boolean,
    onEditCollection: (String?) -> Unit,
    onWhoCanSee: () -> Unit,
    onAddWords: () -> Unit,
) {
    // Until the page is in, a tap on a row is a tap on the page.
    fun once(act: () -> Unit): () -> Unit = { if (ceremony.acceptsInput) act() else ceremony.tapOutside() }
    val items = mutableListOf<@Composable ListGroupItemScope.() -> Unit>()

    fun row(content: @Composable ListGroupItemScope.() -> Unit) {
        val index = items.size + 1
        items += {
            val scope = this
            Box(Modifier.cascade(ceremony, index)) { scope.content() }
        }
    }
    if (collections.isNotEmpty()) row { CollectionRow(collections, collectionId, enabled, ::once, onEditCollection) }
    row {
        RicherRow(
            icon = PbblsGlyph.ABSTRACT_KEY,
            title = stringResource(R.string.richer_who_can_see),
            value = sharing,
            enabled = enabled,
            onClick = once(onWhoCanSee),
        )
    }
    if (!hasWords) {
        row {
            RicherRow(
                icon = PbblsGlyph.ABSTRACT_PEN,
                title = stringResource(R.string.richer_add_words),
                // A voice has already earned it, and a high-distress pebble is paid without a word (#1944).
                value = if (wordsEarn) stringResource(R.string.richer_words_karma) else null,
                enabled = enabled,
                onClick = once(onAddWords),
            )
        }
    }
    Column {
        ListGroupHeader(stringResource(R.string.richer_section), Modifier.cascade(ceremony, 0))
        ListGroup(items = items)
    }
}

@Composable
private fun ListGroupItemScope.CollectionRow(
    collections: List<PebbleCollection>,
    collectionId: String?,
    enabled: Boolean,
    once: (() -> Unit) -> () -> Unit,
    onEdit: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RicherRow(
            icon = PbblsGlyph.COLLECTION,
            title = stringResource(R.string.richer_add_collection),
            value = collections.firstOrNull { it.id == collectionId }?.name,
            enabled = enabled,
            onClick = once { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            collections.forEach { collection ->
                CheckedMenuItem(text = collection.name, checked = collection.id == collectionId) {
                    expanded = false
                    onEdit(collection.id)
                }
            }
            if (collectionId != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.richer_remove_collection)) },
                    onClick = {
                        expanded = false
                        onEdit(null)
                    },
                )
            }
        }
    }
}

/** A menu item whose current choice carries the icon set's tick. */
@Composable
private fun CheckedMenuItem(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        modifier = Modifier.semantics { selected = checked },
        text = { Text(text) },
        trailingIcon =
            if (checked) {
                {
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.CHECKMARK_DOT,
                        size = PbblsGlyphSize.INLINE,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                null
            },
        onClick = onClick,
    )
}

/** One row: leading icon, the title, then the current value and a chevron. Greyed while an edit runs. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ListGroupItemScope.RicherRow(
    icon: PbblsGlyph,
    title: String,
    value: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = colors,
        enabled = enabled,
        leadingContent = {
            PbblsGlyphImage(
                glyph = icon,
                size = PbblsGlyphSize.ROW,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (value != null) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Two names must leave the title its line.
                        modifier = Modifier.widthIn(max = ValueWidth),
                    )
                }
                // Mirrored in RTL by the drawable's autoMirrored.
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.size(ChevronSize),
                )
            }
        },
    ) {
        Text(title)
    }
}
