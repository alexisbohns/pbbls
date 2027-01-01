package app.pbbls.android.features.path.card

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.features.path.card.block.PebbleBlock
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.people.WhoWasThereLine
import app.pbbls.android.features.path.sharing.SharingLine

private val CALL_PAD_V = 8.dp
private val KICKER_TO_CTA = 14.dp
private val CTA_TO_WORDS = 4.dp

/**
 * A bare moment's proposal, unsealed, at the page's width (iOS `BareMomentPage`'s object): the very object the Path drew, so
 * the flight runs object to object. One TalkBack picture, and the page's one heading. A change of what it draws (an edit, a
 * load that brings words the Path's row did not have) cross-fades, as the held card's does ([ModelCrossfade]).
 *
 * It is unsealed whatever [detail] holds: while a completion prints, the pebble has arrived in the detail and the object
 * the mark prints over stays unsealed.
 *
 * @param printing the mark is printing ([MarkPrint]): a model change is at once, under no second fade.
 * @param modifier goes on the object itself, never on the area it sits in: the page puts the flight's shared bounds here.
 * @param seed the Path's pressed moment while the moment loads, when [detail] is only what the Path knew of it.
 * @param drawing the models' pictures; a seam for tests and the lab, never passed by the page.
 */
@Composable
internal fun BareObject(
    detail: MomentDetail,
    ratio: Float?,
    soulsById: Map<String, SoulWithGlyph>,
    modifier: Modifier = Modifier,
    seed: PathMoment? = null,
    printing: Boolean = false,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val bare = remember(detail) { if (detail.pebble == null) detail else detail.copy(pebble = null) }
    val reduceMotion = rememberReduceMotion()
    val (spec, snapshot) = rememberHeldLook(bare, seed, ratio, skin = null, reduceMotion = reduceMotion)
    val context = rememberOpenedContext(bare, palette = null, families = null, soulsById = soulsById, markLanding = 1f)
    ModelCrossfade(target = spec, reduceMotion = reduceMotion || printing, modifier = Modifier.fillMaxWidth()) { shown, incoming ->
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(if (incoming) Modifier else Modifier.clearAndSetSemantics {}),
            contentAlignment = Alignment.TopCenter,
        ) {
            HeldObject(
                spec = shown,
                snapshot = snapshot,
                width = CardLayout.cardWidth(maxWidth),
                context = context,
                drawing = drawing,
                modifier = if (incoming) modifier else Modifier,
            )
        }
    }
}

/**
 * The bare page's blocks under its object (iOS `BareMomentBlocks`): the words, who can see it and the voice ([MomentPageBlocks]), the
 * empty [PebbleBlock], each cell asking its question, then the call ([BareCall]), in the same column and one
 * [CardLayout.BLOCKS_GAP] apart as the pebble's blocks ([PebblePageBlocks]), so the two boxes change places in a print.
 *
 * @param hasDraft Complete answers are kept on this device (record-flow D14).
 * @param onAddWords opens Edit moment; offered while the moment has no words, and absent once it has some or when null.
 * @param voice the moment's voice machine, under the words; null draws none.
 * @param blockWidth the column's width, [PebbleBlockLayout.boxWidth].
 */
@Composable
internal fun BareMomentBlocks(
    detail: MomentDetail,
    onComplete: () -> Unit,
    hasDraft: Boolean,
    onAddWords: (() -> Unit)?,
    voice: (@Composable () -> Unit)?,
    blockWidth: Dp,
    modifier: Modifier = Modifier,
    sharing: SharingLine? = null,
    people: WhoWasThereLine? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .width(blockWidth),
    ) {
        MomentPageBlocks(
            detail = detail,
            voice = voice?.let { draw -> { draw() } },
            sharing = sharing,
            people = people,
            modifier = Modifier.padding(bottom = CardLayout.BLOCKS_GAP),
        )
        // A tap anywhere on the empty box asks to fill it; the button under it is TalkBack's route.
        PebbleBlock(
            content = PebbleBlockContent.EMPTY,
            pebble = null,
            palette = null,
            families = null,
            domains = emptyList(),
            width = blockWidth,
            onEmptyTap = onComplete,
        )
        BareCall(
            onComplete = onComplete,
            hasDraft = hasDraft,
            onAddWords = onAddWords.takeIf { detail.description.isNullOrBlank() },
            modifier = Modifier.padding(top = CardLayout.BLOCKS_GAP),
        )
    }
}

/**
 * A moment with no pebble has no card (pebble card spec §Bare moment): its object at the top ([BareObject]), then
 * [BareMomentBlocks]. The ⋮ menu (Edit moment, Delete) stays the top bar's.
 *
 * TalkBack reads the object (the page's heading), the words, the voice's machine, the empty block's five cells, then the
 * call: a draft's kicker (a heading) and the buttons.
 *
 * While the moment loads ([seed] set) the page is the object alone: what the Path did not know waits, and nothing on the
 * page acts. The object is the same node when the load lands.
 *
 * It is also the page a completion turns into the pebble's ([MarkPrint]), so that neither side is made again: under a
 * print [sealed] and [pebbleBlocks] join the bare object and blocks, and at rest on a pebble ([bare] false) they are all
 * there is.
 *
 * @param detail the bare side: the moment as it was, under a print.
 * @param objectModifier goes on the object: the flight's shared bounds.
 * @param sharing who can see the moment, for the bare blocks.
 * @param people who was there, for the bare blocks.
 * @param bare whether the bare object and blocks are on the page.
 * @param print the print under way; null at rest.
 * @param blocksModifier goes on the bare blocks: the page's chrome.
 * @param marked the pebble's object takes a mark (`classic` does not).
 * @param sealed the pebble's object (`classic`: its card), its mark landed as far as it is told.
 * @param pebbleBlocks what the pebble's page prints under its object.
 */
@Composable
internal fun OpenedPage(
    detail: MomentDetail,
    ratio: Float?,
    soulsById: Map<String, SoulWithGlyph>,
    onComplete: () -> Unit,
    hasDraft: Boolean,
    onAddWords: (() -> Unit)?,
    voice: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    objectModifier: Modifier = Modifier,
    seed: PathMoment? = null,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
    bare: Boolean = true,
    sharing: SharingLine? = null,
    people: WhoWasThereLine? = null,
    print: MarkPrintState? = null,
    blocksModifier: Modifier = Modifier,
    marked: Boolean = true,
    sealed: (@Composable (markLanding: Float) -> Unit)? = null,
    pebbleBlocks: (@Composable () -> Unit)? = null,
) {
    MarkPrint(
        state = print,
        unsealed =
            if (bare) {
                {
                    BareObject(
                        detail,
                        ratio,
                        soulsById,
                        objectModifier,
                        seed = seed,
                        printing = print != null,
                        drawing = drawing,
                    )
                }
            } else {
                null
            },
        sealed = sealed,
        bareBlocks =
            if (bare && seed == null) {
                {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        BareMomentBlocks(
                            detail = detail,
                            onComplete = onComplete,
                            hasDraft = hasDraft,
                            onAddWords = onAddWords,
                            voice = voice,
                            blockWidth = PebbleBlockLayout.boxWidth(maxWidth),
                            sharing = sharing,
                            people = people,
                            modifier = blocksModifier.padding(top = CardLayout.BLOCKS_GAP, bottom = CardLayout.PAGE_FOOT),
                        )
                    }
                }
            } else {
                null
            },
        pebbleBlocks = pebbleBlocks,
        modifier = modifier,
        marked = marked,
    )
}

/**
 * The call under the empty block (iOS `BareCall`): **Make it a pebble**, the page's one call to action, and "Add a few
 * words" under it. With a draft waiting, "You started this" stands over the button, which reads "Continue".
 */
@Composable
private fun BareCall(
    onComplete: () -> Unit,
    hasDraft: Boolean,
    onAddWords: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = CardLayout.FOOTER_PADDING_H, vertical = CALL_PAD_V),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasDraft) {
            Text(
                text = stringResource(R.string.bare_place_started),
                style = SpineTypography.sectionLabel,
                color = PebblesTheme.spine.colors.ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = KICKER_TO_CTA).semantics { heading() },
            )
        }
        Button(
            onClick = onComplete,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            PbblsGlyphImage(
                glyph = PbblsGlyph.PLUS_CIRCLE,
                contentDescription = null,
                size = ButtonDefaults.IconSize,
            )
            Text(
                stringResource(if (hasDraft) R.string.record_action_continue else R.string.complete_cta),
                modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
            )
        }
        onAddWords?.let { addWords ->
            TextButton(onClick = addWords, modifier = Modifier.padding(top = CTA_TO_WORDS)) {
                PbblsGlyphImage(
                    glyph = PbblsGlyph.ABSTRACT_PEN,
                    contentDescription = null,
                    size = ButtonDefaults.IconSize,
                )
                Text(stringResource(R.string.richer_add_words), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
}
