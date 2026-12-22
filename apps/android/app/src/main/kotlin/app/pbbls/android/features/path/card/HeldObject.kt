package app.pbbls.android.features.path.card

import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.features.path.objects.DrawnObject
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.ASPECT_MS
import app.pbbls.android.features.path.spine.logic.CardSizes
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
    // Apart from the landing, which changes every frame of a print.
    val glyphs = remember(soulsById) { slotSouls(soulsById) }
    return remember(palette, glyphs, souls, markLanding) {
        MomentObjectContext(
            palette = palette,
            soulsById = glyphs,
            soulOrder = souls.orEmpty().map { it.id.lowercase() },
            namedInFull = PeopleLines.NAMED_ON_CARD,
            form = MomentObjectForm.OPENED,
            markLanding = markLanding,
        )
    }
}

/**
 * The held card's recto, or a bare page's object, for a model that brings its own ground: the object at the page's width, in its opened form, at its own
 * size and at the top (a landscape cassette is never stretched to the verso's height), carrying the flight's shared bounds.
 *
 * One node for TalkBack: the model's own picture label (title, day, people, emotion) wears the page's one heading, on a wrapper
 * outside the model so its label is kept. `classic` never comes here: it keeps its card and its own title heading.
 *
 * @param modifier goes on the object itself, never on the area it sits in: the page puts the flight's shared bounds here.
 * @param announce the object has just been printed: it is a polite live region, so its arrival is said once.
 */
@Composable
internal fun HeldObject(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    width: Dp,
    context: MomentObjectContext,
    drawing: (MomentObjectSpec) -> MomentObject?,
    modifier: Modifier = Modifier,
    announce: Boolean = false,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.semantics(mergeDescendants = true) {
                heading()
                role = Role.Image
                if (announce) liveRegion = LiveRegionMode.Polite
            },
        ) {
            DrawnObject(spec, snapshot, width, context, modifier = modifier, drawing = drawing)
        }
    }
}

/**
 * The model a held page draws and the snapshot it hands it. The model is the settled [ratio]'s, so it cannot change while the
 * field eases; the drawing follows the eased one (as the Path's slot does). With a [seed] (the Path's pressed moment, while the
 * moment loads) both are read from that row, as the Path read them: a detail made of less would resolve another proposal.
 *
 * @param skin the stored model's slug; null for a moment with no pebble, which draws its proposal.
 */
@Composable
internal fun rememberHeldLook(
    detail: MomentDetail,
    seed: PathMoment?,
    ratio: Float?,
    skin: String?,
    reduceMotion: Boolean,
): Pair<MomentObjectSpec, MomentObjectSnapshot> {
    val hasPhoto = detail.sortedSnaps.firstOrNull() != null
    val spec =
        remember(detail, seed, ratio, skin) {
            MomentObjects.resolve(
                skin,
                { if (seed != null) MomentObjectSnapshot.from(seed, ratio) else MomentObjectSnapshot.from(detail, ratio) },
            )
        }
    val eased by animateFloatAsState(
        targetValue = ratio ?: CardSizes.PENDING_RATIO,
        animationSpec = if (reduceMotion) snap() else tween(ASPECT_MS, easing = EaseOut),
        label = "held-object-aspect",
    )
    val snapshot =
        remember(detail, seed, eased, hasPhoto) {
            val shownRatio = if (hasPhoto) eased else null
            if (seed != null) MomentObjectSnapshot.from(seed, shownRatio) else MomentObjectSnapshot.from(detail, shownRatio)
        }
    return spec to snapshot
}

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
