package app.pbbls.android.features.path.card

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec

/** Between the object and the blocks under it (iOS `CardLayout.blocksGap`). */
private val BLOCKS_GAP = 20.dp

/** Under the bare page's last block. */
private val PAGE_FOOT = 24.dp
private val VOICE_GAP = 16.dp
private val PLACE_GAP = 28.dp
private val PLACE_PAD_H = 20.dp
private val KICKER_TO_BODY = 8.dp
private val BODY_PAD_H = 24.dp
private val BODY_TO_CTA = 22.dp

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
    val context = rememberOpenedContext(bare, palette = null, soulsById = soulsById, markLanding = 1f)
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
 * Everything under the bare object: the words, the voice's machine, then the place kept for the pebble: its kicker, one
 * sentence, **Make it a pebble** ([onComplete]) and "Add a few words".
 *
 * @param hasDraft Complete answers are kept on this device (record-flow D14): the kicker reads "You started this" and the
 *   button "Continue".
 * @param onAddWords opens Edit moment; "Add a few words" sits under the button while the moment has no words, and is absent
 *   once it has some or when null.
 * @param voice the moment's voice machine, under the words; null draws none.
 */
@Composable
internal fun BareMomentBlocks(
    detail: MomentDetail,
    onComplete: () -> Unit,
    hasDraft: Boolean,
    onAddWords: (() -> Unit)?,
    voice: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = PebblesTheme.spine.colors
    val description = detail.description?.takeIf { it.isNotBlank() }
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = CardLayout.PAGE_MARGIN)
            .wrapContentWidth()
            .widthIn(max = CardLayout.MAX_WIDTH),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (description != null) {
            Text(
                text = description,
                style = SpineTypography.cardLeafBody,
                color = colors.ink,
                // From the leading edge, inset as the card's leaf is (iOS `MomentPageBlocks`).
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CardLayout.FOOTER_PADDING_H, vertical = CardLayout.FOOTER_PADDING_V),
            )
        }
        if (voice != null) {
            Box(Modifier.fillMaxWidth().padding(top = if (description != null) VOICE_GAP else 0.dp)) { voice() }
        }
        BarePlace(
            onComplete = onComplete,
            hasDraft = hasDraft,
            onAddWords = onAddWords.takeIf { description == null },
            modifier = Modifier.padding(top = if (description != null || voice != null) PLACE_GAP else 0.dp),
        )
    }
}

/**
 * A moment with no pebble has no card (pebble card spec §Bare moment): its object at the top ([BareObject]), then
 * [BareMomentBlocks]. The ⋮ menu (Edit moment, Delete) stays the top bar's.
 *
 * TalkBack reads the object (the page's heading), the words, the voice's machine, the place's kicker (a heading) and
 * sentence, and the button.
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
 * @param bare whether the bare object and blocks are on the page.
 * @param print the print under way; null at rest.
 * @param wordsOnCard the pebble's side carries the words on its card (`classic`).
 * @param sealed the pebble's object (`classic`: its card), its mark landed as far as it is told.
 * @param pebbleBlocks what the pebble's page prints under its object.
 */
@Composable
internal fun BareMomentPage(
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
    print: MarkPrintState? = null,
    wordsOnCard: Boolean = false,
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
                    BareMomentBlocks(
                        detail = detail,
                        onComplete = onComplete,
                        hasDraft = hasDraft,
                        onAddWords = onAddWords,
                        voice = voice,
                        modifier = Modifier.padding(top = BLOCKS_GAP, bottom = PAGE_FOOT),
                    )
                }
            } else {
                null
            },
        pebbleBlocks = pebbleBlocks,
        modifier = modifier,
        wordsOnCard = wordsOnCard,
    )
}

/** "Not a pebble yet": the place kept for the card, and the one call to action. */
@Composable
private fun BarePlace(
    onComplete: () -> Unit,
    hasDraft: Boolean,
    onAddWords: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = PebblesTheme.spine.colors
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = PLACE_PAD_H),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(if (hasDraft) R.string.bare_place_started else R.string.bare_place_kicker),
            style = SpineTypography.sectionLabel,
            color = colors.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.bare_place_body),
            style = SpineTypography.placeBody,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = KICKER_TO_BODY).padding(horizontal = BODY_PAD_H),
        )
        Button(
            onClick = onComplete,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.padding(top = BODY_TO_CTA),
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
            TextButton(onClick = addWords, modifier = Modifier.padding(top = KICKER_TO_BODY / 2)) {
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
