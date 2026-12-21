package app.pbbls.android.features.path.card

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.features.path.objects.DrawnObject
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.spine.logic.PeopleLines
import app.pbbls.android.features.path.spine.slotSouls
import java.time.ZoneId

/**
 * What the opened page hands a model besides its snapshot: the pebble's palette (always, so the mark is never blank), the souls'
 * glyphs by lowercased id, the pebble's own souls in their own order (the page has no week to order them by), every soul named up
 * to the card's count, and how far the mark has landed. Only [markLanding] changes in a print.
 */
@Composable
internal fun rememberOpenedContext(
    detail: MomentDetail,
    palette: EmotionPalette?,
    soulsById: Map<String, SoulWithGlyph>,
    markLanding: Float,
): MomentObjectContext {
    val souls = detail.pebble?.souls
    return remember(palette, soulsById, souls, markLanding) {
        MomentObjectContext(
            palette = palette,
            soulsById = slotSouls(soulsById),
            soulOrder = souls.orEmpty().map { it.id.lowercase() },
            namedInFull = PeopleLines.NAMED_ON_CARD,
            form = MomentObjectForm.OPENED,
            markLanding = markLanding,
        )
    }
}

/**
 * The held card's recto for a model that brings its own ground: the object at the page's width, in its opened form, at its own
 * size and at the top (a landscape cassette is never stretched to the verso's height), carrying the flight's shared bounds.
 *
 * One node for TalkBack: the model's own picture label (title, day, people, emotion) wears the page's one heading, on a wrapper
 * outside the model so its label is kept. `classic` never comes here: it keeps its card and its own title heading.
 *
 * @param modifier goes on the object itself, never on the area it sits in: the page puts the flight's shared bounds here.
 */
@Composable
internal fun HeldObject(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    width: Dp,
    context: MomentObjectContext,
    drawing: (MomentObjectSpec) -> MomentObject?,
    modifier: Modifier = Modifier,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.semantics(mergeDescendants = true) {
                heading()
                role = Role.Image
            },
        ) {
            // A card changed elsewhere brings another model with the load: the object cross-fades (a plain swap under Reduce Motion),
            // the outgoing one silent. One model, the usual case: one child, the same node through the load.
            Crossfade(
                targetState = spec,
                modifier = modifier,
                animationSpec = if (rememberReduceMotion()) snap() else tween(SWAP_MS),
                label = "held-object",
            ) { shown ->
                Box(if (shown == spec) Modifier else Modifier.clearAndSetSemantics {}) {
                    DrawnObject(shown, snapshot, width, context, drawing = drawing)
                }
            }
        }
    }
}

/** The cross-fade between two models of one moment, as the picker's preview swaps its own. */
private const val SWAP_MS = 250

/**
 * The words under a drawn object (the dateline and the description), where the turn's footer follows. Shown while the recto is in
 * front and gone from the layout while the verso is, so a card at rest on its verso has no gap; seen and heard by neither while
 * it turns. Read from [turn] here, so the half recomposes this and the footer alone. The dateline is shown and not read: the
 * object's label already says the day and the time. No dashed score under a bare object: only the space it takes.
 * The words wait for the load ([showWords]).
 */
@Composable
internal fun HeldObjectLeaf(
    turn: CardTurnState,
    detail: MomentDetail,
    u: Dp,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    showWords: Boolean = true,
) {
    if (turn.face == CardFace.VERSO) return
    val locale = LocalConfiguration.current.locales[0]
    val dateline = remember(detail.happenedAt, locale, zone) { cardDateline(detail.happenedAt, locale, zone) }
    val onRecto = turn.front == CardFace.RECTO
    Box(
        modifier
            .graphicsLayer { alpha = if (onRecto) 1f else 0f }
            .then(if (onRecto) Modifier else Modifier.clearAndSetSemantics {}),
    ) {
        CardLeaf(
            dateline = dateline,
            description = detail.description.takeIf { showWords },
            u = u,
            datelineSilent = true,
            score = false,
        )
    }
}
