package app.pbbls.android.features.path.card

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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

/** The card's shell, for tests: its own content has no text to find it by. */
internal const val PEBBLE_CARD_TAG = "pebble_card"

/**
 * The held card (iOS `HeldCardPage`): the moment's object at the page's width, unturnable, with nothing printed under it.
 * The date is in the page's header, and what the pebble carries besides is the page's too ([PebblePageBlocks]).
 *
 * `classic` wears the Spine card's shell round its print. Every other model brings its own ground
 * ([MomentObjectSpec.wearsCardShell] false): the object itself, bare at the card's width and at its own size (the same
 * drawing the Path made, so the flight runs object to object).
 *
 * @param detail a moment with a pebble: only a pebble has a card.
 * @param families the pebble's emotions', for the stone an object may lay; null while they are not loaded.
 * @param ratio the photo's width / height; null until probed.
 * @param soulsById the souls cache, for the card's marks.
 * @param printing the mark is printing onto this object ([MarkPrint]): it holds no shared bounds (the bare object under
 *   the print is the other one of its key) and a model change is at once.
 * @param leaving the moment has been deleted and its page is closing: the card fades rather
 *   than fly back into the slot of a row that is gone.
 * @param markLanding how far the pebble's mark has landed on the object, 0 (absent) to 1 (laid): the print's, handed to the
 *   models that carry a mark. `classic` carries none.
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
    families: List<String>?,
    ratio: Float?,
    soulsById: Map<String, SoulWithGlyph>,
    modifier: Modifier = Modifier,
    printing: Boolean = false,
    leaving: Boolean = false,
    markLanding: Float = 1f,
    seed: PathMoment? = null,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val pebble = requireNotNull(detail.pebble) { "only a pebble has a card" }
    val reduceMotion = rememberReduceMotion()
    val (spec, snapshot) = rememberHeldLook(detail, seed, ratio, pebble.skin, reduceMotion)
    val objectContext = rememberOpenedContext(detail, palette, families, soulsById, markLanding)

    // A card changed elsewhere (or picked on this page) brings another model: the whole card cross-fades to it, whether it wears
    // the classic shell or not, its height easing with the fade so the words below never jump. One model, the usual case: one card.
    // Under a print the page is already changing: a second fade on top of it would show a third object.
    ModelCrossfade(target = spec, reduceMotion = reduceMotion || printing, modifier = modifier.fillMaxWidth()) { shownSpec, incoming ->
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(if (incoming) Modifier else Modifier.clearAndSetSemantics {}),
            contentAlignment = Alignment.TopCenter,
        ) {
            val width = CardLayout.cardWidth(maxWidth)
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
                    // The form alone: [DrawnObject] would wrap it in a shell of its own.
                    resolveDrawing(shownSpec, drawing).Draw(snapshot, width, objectContext, Modifier)
                }
            } else {
                Box(Modifier.width(width).testTag(PEBBLE_CARD_TAG)) {
                    HeldObject(
                        spec = shownSpec,
                        snapshot = snapshot,
                        width = width,
                        context = objectContext,
                        drawing = drawing,
                        // The shared bounds sit on the object, never on the area it is placed in.
                        modifier = sharedCardBounds(detail.id, width, enabled = flies),
                    )
                }
            }
        }
    }
}
