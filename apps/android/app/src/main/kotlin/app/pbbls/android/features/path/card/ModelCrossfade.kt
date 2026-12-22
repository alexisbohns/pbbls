package app.pbbls.android.features.path.card

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.core.ui.SHADOW_ROOM_SHARE
import kotlinx.coroutines.flow.first

/** How long one model takes to give way to another, in the held card and the card picker's preview alike. */
internal const val MODEL_SWAP_MS = 250

/** What a fading card's layer holds past it, for its shadow and an object's tilted corners: the flight's own share, at the widest card. */
internal val FADE_ROOM = CardLayout.MAX_WIDTH * SHADOW_ROOM_SHARE

/**
 * The held card changing model (a card changed on another device, or picked on this page): the old card fades out and the new one
 * in over [MODEL_SWAP_MS], the container's height easing from one to the other over the same time, so what lies below never jumps.
 * The two cards may be of any kind, one with the classic shell and one without. Never a blank frame: the old stays until the new
 * has appeared; under Reduce Motion (and under a print, which passes it) the swap is at once.
 *
 * A change that lands while the card flies in from the Path (or home) waits for the flight to end: the bounds in flight are the old
 * card's, and a card that left them part way would jump to its place on the page and show beside the new one. The fade then starts
 * two frames after the new card is first composed, so a heavy first composition does not eat it.
 *
 * Each card is a key of its own, so one that stays keeps its state through the load (a node that is one from the first loading
 * frame). A card fades as one picture, in a layer [FADE_ROOM] larger than it on every side: faded drawing by drawing, its paper
 * would let the dark shadow under it through, and in a layer of its own size the shadow would be cut at its frame.
 *
 * @param content draws the card for a target; [incoming] is false for the one leaving (silent, and holding no shared bounds).
 */
@Composable
internal fun <T> ModelCrossfade(
    target: T,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (target: T, incoming: Boolean) -> Unit,
) {
    var shown by remember { mutableStateOf(target) }
    var leaving by remember { mutableStateOf<T?>(null) }
    val progress = remember { Animatable(1f) }
    val flight by rememberUpdatedState(LocalSharedTransitionScope.current)
    LaunchedEffect(target) {
        if (target != shown) {
            snapshotFlow { flight?.isTransitionActive == true }.first { !it }
            if (reduceMotion) {
                // At once, with no frame holding both cards.
                leaving = null
                shown = target
                progress.snapTo(1f)
                return@LaunchedEffect
            }
            leaving = shown
            shown = target
            progress.snapTo(0f)
            // The new card is composed and drawn once, under the old one, before the fade runs: a model's first composition can take
            // longer than the fade itself, which would then be over before it was seen.
            repeat(2) { withFrameNanos { } }
            progress.animateTo(1f, tween(MODEL_SWAP_MS))
            leaving = null
        }
    }
    Layout(
        content = {
            // One keyed loop, the leaving card first: a card that goes from arriving to leaving is moved, not made again.
            listOfNotNull(leaving, shown).forEach { card ->
                key(card) {
                    // The layer goes offscreen by itself below alpha 1, and only then: at rest it costs and cuts nothing.
                    Box(
                        Modifier
                            .graphicsLayer { alpha = if (card == shown) progress.value else 1f - progress.value }
                            .padding(FADE_ROOM),
                    ) { content(card, card == shown) }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        // Each card has the room round it for its layer alone: it is measured and placed as if there were none.
        val room = FADE_ROOM.roundToPx()
        val loose = Constraints(minWidth = constraints.minWidth, maxWidth = constraints.maxWidth).offset(2 * room, 2 * room)
        val placeables = measurables.map { it.measure(loose) }
        val heights = placeables.map { it.height - 2 * room }
        // Leaving first (when there is one), arriving last: the height runs from the first's to the last's with the fade.
        val height =
            if (heights.size > 1) lerp(heights.first().toFloat(), heights.last().toFloat(), progress.value).toInt() else heights.last()
        layout(placeables.maxOf { it.width } - 2 * room, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            placeables.forEach { it.place(-room, -room) }
        }
    }
}
