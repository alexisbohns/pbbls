package app.pbbls.android.features.path.card

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.features.path.card.logic.CardFlight
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.resolveDrawing
import app.pbbls.android.features.path.spine.SpineCardShell
import java.time.ZoneId

/** The card's shell, for tests: its own content has no text to find it by. */
internal const val PEBBLE_CARD_TAG = "pebble_card"

/**
 * The held card (iOS `HeldCardPage`): the moment's object at the page's width, unturnable. What the pebble carries besides
 * is the page's, under it ([PebblePageBlocks]).
 *
 * `classic` wears the Spine card's shell round its print and its leaf. Every other model brings its own ground
 * ([MomentObjectSpec.wearsCardShell] false): the object itself, bare at the card's width and at its own size (the same
 * drawing the Path made, so the flight runs object to object), with its dateline under it.
 *
 * @param detail a moment with a pebble: only a pebble has a card.
 * @param ratio the photo's width / height; null until probed.
 * @param photoUrl the signed original; null until signed.
 * @param thumbUrl the signed thumb, the photo's placeholder.
 * @param soulsById the souls cache, for the card's marks.
 * @param zone where the card's day, time and dateline fall, as `SpineWeek` takes its own.
 * @param printing the mark is printing onto this object ([MarkPrint]): it holds no shared bounds (the bare object under
 *   the print is the other one of its key), a model change is at once, and a bare model is the object alone, its dateline
 *   being the print's block ([PebbleCardBlocks]). `classic` keeps it, inside its shell.
 * @param leaving the moment has been deleted and its page is closing: the card fades rather
 *   than fly back into the slot of a row that is gone.
 * @param markLanding how far the pebble's mark has landed on the object, 0 (absent) to 1 (laid): the print's, handed to the
 *   models that carry a mark. `classic` carries none.
 * @param underChrome the alpha of what a bare model prints under its object (its leaf), which does not fly with it
 *   ([rememberPageChrome]). `classic`'s flies inside its shell.
 * @param seed the Path's pressed moment while the moment loads, when [detail] is only what the Path knew of it. The object is
 *   resolved and drawn from this row, as the Path did ([MomentObjectSnapshot.from]): a detail made up of less (it cannot
 *   hold a voice note) would resolve another proposal, and the object that flew in would swap.
 * @param drawing the models' pictures; a seam for tests and the lab, never passed by the page.
 *
 * The card is the far end of the Spine card's shared bounds (`sharedCardBounds`, pebble card spec §Behaviour): it flies in
 * from its slot and flies home on back. Never while it prints ([printing]), nor once [leaving]
 * ([CardFlight.heldCardFlies]).
 */
@Composable
internal fun PebbleCard(
    detail: MomentDetail,
    palette: EmotionPalette?,
    ratio: Float?,
    photoUrl: String?,
    thumbUrl: String?,
    soulsById: Map<String, SoulWithGlyph>,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    printing: Boolean = false,
    leaving: Boolean = false,
    markLanding: Float = 1f,
    underChrome: () -> Float = { 1f },
    seed: PathMoment? = null,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val pebble = requireNotNull(detail.pebble) { "only a pebble has a card" }
    val reduceMotion = rememberReduceMotion()
    val (spec, snapshot) = rememberHeldLook(detail, seed, ratio, pebble.skin, reduceMotion)
    val objectContext = rememberOpenedContext(detail, palette, soulsById, markLanding)

    // A card changed elsewhere (or picked on this page) brings another model: the whole card cross-fades to it, whether it wears
    // the classic shell or not, its height easing with the fade so the words below never jump. One model, the usual case: one card.
    // Under a print the page is already changing: a second fade on top of it would show a third object.
    ModelCrossfade(target = spec, reduceMotion = reduceMotion || printing, modifier = modifier.fillMaxWidth()) { shownSpec, incoming ->
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(if (incoming) Modifier else Modifier.clearAndSetSemantics {}),
            contentAlignment = Alignment.TopCenter,
        ) {
            val width = CardLayout.cardWidth(maxWidth)
            val u = width / CardLayout.U_DIVISOR
            val flies = incoming && CardFlight.heldCardFlies(printing = printing, leaving = leaving)
            if (resolveDrawing(shownSpec, drawing).spec.wearsCardShell) {
                SpineCardShell(
                    palette = palette,
                    polarity = pebble.valence.polarity,
                    intensity = pebble.valence.intensity,
                    modifier =
                        sharedCardBounds(detail.id, width, enabled = flies)
                            .width(width)
                            .testTag(PEBBLE_CARD_TAG),
                ) {
                    CardRecto(detail, palette, u, ratio, photoUrl, thumbUrl, soulsById, zone = zone)
                }
            } else {
                Column(Modifier.width(width).testTag(PEBBLE_CARD_TAG)) {
                    HeldObject(
                        spec = shownSpec,
                        snapshot = snapshot,
                        width = width,
                        context = objectContext,
                        drawing = drawing,
                        // The shared bounds sit on the object, never on the area it is placed in.
                        modifier = sharedCardBounds(detail.id, width, enabled = flies),
                    )
                    if (!printing) {
                        HeldObjectLeaf(detail, u, zone, Modifier.pageChrome(underChrome))
                    }
                }
            }
        }
    }
}

/**
 * A bare model's dateline apart from its object, for the print's blocks ([MarkPrint]): what [PebbleCard] shows under the
 * object at rest, at the same width. Seen only under a print, so neither pressed nor read.
 */
@Composable
internal fun PebbleCardBlocks(
    detail: MomentDetail,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val width = CardLayout.cardWidth(maxWidth)
        HeldObjectLeaf(detail, width / CardLayout.U_DIVISOR, zone, Modifier.width(width))
    }
}
