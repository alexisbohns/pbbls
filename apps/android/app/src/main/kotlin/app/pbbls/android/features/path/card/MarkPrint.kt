package app.pbbls.android.features.path.card

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import app.pbbls.android.features.path.card.logic.MarkPrintMotion

/** The page while a print runs, for tests: everything on it is silent. */
internal const val MARK_PRINT_TAG = "mark_print"

/**
 * The completion seen on the page (iOS `MarkPrint`): the bare object crossfades into the pebble's object and its mark
 * lands; the bare page's blocks give way to the pebble's. Two [PrintSlot]s, the objects' and the blocks', so the object's
 * top never moves and at the end the layout is the page at rest's. Hidden from TalkBack and untouchable while it runs.
 *
 * It is also what holds the page at rest, one side absent: the side that stays is composed at one call site before, during
 * and after the print, so nothing on it is made again (a remade object decodes its photo again and blinks). Every ramp is
 * read in a layer or a measure, so a frame recomposes nothing but what draws the landing mark.
 *
 * @param state the print under way; null at rest.
 * @param wordsOnCard the pebble's side carries the words on its card (`classic`): the bare ones leave as it arrives.
 */
@Composable
internal fun MarkPrint(
    state: MarkPrintState?,
    unsealed: (@Composable () -> Unit)?,
    sealed: (@Composable (markLanding: Float) -> Unit)?,
    bareBlocks: (@Composable () -> Unit)?,
    pebbleBlocks: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    wordsOnCard: Boolean = false,
) {
    val ramps = { state?.let { PrintRamps.at(it.progress, it.crossfade, wordsOnCard) } }
    // `classic` carries no mark: held at 1, so its card is not recomposed by every frame.
    val landing by remember(state, wordsOnCard) {
        derivedStateOf { if (state == null || state.crossfade || wordsOnCard) 1f else MarkPrintMotion.mark(state.progress) }
    }
    Column(modifier.fillMaxWidth().then(if (state == null) Modifier else Modifier.printing(state))) {
        PrintSlot({ ramps()?.objects ?: 1f }) {
            if (unsealed != null) {
                PrintLayer(
                    alpha = { ramps()?.let { 1f - it.objects } ?: 1f },
                    // The one node the print's start measures and scrolls to.
                    modifier = if (state == null) Modifier else Modifier.markPrintObject(state),
                    content = unsealed,
                )
            }
            if (sealed != null) {
                PrintLayer(alpha = { ramps()?.objects ?: 1f }) { sealed(landing) }
            }
        }
        PrintSlot({ ramps()?.blocks ?: 1f }) {
            if (bareBlocks != null) PrintLayer(alpha = { ramps()?.bareAlpha ?: 1f }, content = bareBlocks)
            if (pebbleBlocks != null) PrintLayer(alpha = { ramps()?.pebbleAlpha ?: 1f }, content = pebbleBlocks)
        }
    }
}

/** Silent, unfocusable and untouchable: nothing under a print is pressed, dragged or read. */
private fun Modifier.printing(state: MarkPrintState): Modifier =
    testTag(MARK_PRINT_TAG)
        .clearAndSetSemantics {}
        .focusProperties { onEnter = { cancelFocusChange() } }
        .focusGroup()
        .pointerInput(state) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }

/**
 * Where the print's parts stand at one instant (iOS `MarkPrint.body`): the two slots' height ramps and the blocks' alphas.
 * The unsealed object is drawn at `1 - objects`, the sealed one at `objects`.
 *
 * A crossfade runs the objects and both slots on the whole timeline, only the blocks by halves, so an object is always
 * shown. Where the card carries the words ([at]'s `wordsOnCard`), they never show twice: the bare blocks leave whole in
 * the swap's first half, and the card's leaf ([leafAlpha]) comes only once they are gone, the card itself crossfading in
 * all along.
 */
internal data class PrintRamps(
    val objects: Float,
    val blocks: Float,
    val bareAlpha: Float,
    val pebbleAlpha: Float,
    val leafAlpha: Float,
) {
    companion object {
        fun at(
            t: Float,
            crossfade: Boolean,
            wordsOnCard: Boolean,
        ): PrintRamps {
            val objects = if (crossfade) t else MarkPrintMotion.swap(t)
            val bareOut = if (crossfade) MarkPrintMotion.firstHalf(t) else MarkPrintMotion.bareBlocksOut(t)
            return PrintRamps(
                objects = objects,
                blocks = if (crossfade) t else MarkPrintMotion.blocks(t),
                bareAlpha = 1f - if (wordsOnCard) MarkPrintMotion.firstHalf(objects) else bareOut,
                pebbleAlpha = if (crossfade) MarkPrintMotion.secondHalf(t) else MarkPrintMotion.pebbleBlocksIn(t),
                leafAlpha = if (wordsOnCard) MarkPrintMotion.secondHalf(objects) else 1f,
            )
        }
    }
}

/**
 * Lays its children from the same top, and is as tall as the way from the first's height to the last's at [ramp]. With
 * one child it is that child's height. [ramp] is read in the measure, so a print re-lays the slot and recomposes nothing.
 */
@Composable
internal fun PrintSlot(
    ramp: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val height =
            if (placeables.isEmpty()) {
                0
            } else {
                lerp(placeables.first().height.toFloat(), placeables.last().height.toFloat(), ramp()).toInt()
            }
        layout(placeables.maxOfOrNull { it.width } ?: constraints.minWidth, height) {
            placeables.forEach { it.place(0, 0) }
        }
    }
}

/**
 * One side of a slot, faded as one picture: in a layer [FADE_ROOM] larger than it on every side, as [ModelCrossfade]
 * fades a card, so no shadow is cut at its frame or shows through its half-faded paper. The room is the layer's alone:
 * the content is measured and placed as if there were none, and at full alpha the layer draws nothing of its own.
 */
@Composable
private fun PrintLayer(
    alpha: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .layout { measurable, constraints ->
                val room = FADE_ROOM.roundToPx()
                val placeable = measurable.measure(constraints.offset(2 * room, 2 * room))
                layout(placeable.width - 2 * room, placeable.height - 2 * room) { placeable.place(-room, -room) }
            }.graphicsLayer { this.alpha = alpha() }
            .padding(FADE_ROOM),
    ) { content() }
}
