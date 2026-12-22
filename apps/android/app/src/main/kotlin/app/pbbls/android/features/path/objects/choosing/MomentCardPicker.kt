package app.pbbls.android.features.path.objects.choosing

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.objects.DrawnObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.forms.pathWidth
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.resolveDrawing
import app.pbbls.android.features.path.spine.logic.PeopleLines
import kotlinx.coroutines.flow.first
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** What a test finds the picker's parts by. */
object PickerTags {
    fun option(slug: String): String = "picker-option-$slug"

    const val ROW = "picker-row"
    const val BUTTON = "picker-button"
}

/** Every thumbnail's height: the objects keep their aspect under it. */
private val THUMB_HEIGHT = 132.dp
private val RING_WIDTH = 2.dp

// The ring's outer edge is 5 dp from the object, as on iOS: the stroke, then this gap.
private val RING_GAP = 3.dp
private const val SWAP_MILLIS = 200
private const val SCROLL_MILLIS = 250

/**
 * "Its card": the moment drawn large in the selected model, the row of the models it meets to swipe or tap, and
 * one button. Port of iOS `MomentCardPicker`. Stateless over [CardChoiceState]: the host owns the
 * [CardChoiceModel], launches its confirm from [onConfirm] in its own scope and leaves when that returns true (once).
 *
 * Weight: each option is drawn once at the Path's width and scaled into its slot, and a selection change redraws
 * the ring, not the objects (stable inputs, keyed items). Nothing animates at rest; Reduce Motion cuts the
 * preview's crossfade and the row's animated scroll.
 */
@Composable
fun MomentCardPicker(
    state: CardChoiceState,
    context: MomentObjectContext,
    onSelect: (String) -> Unit,
    onStep: (Int) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.path_objects_its_card)
    val openedContext = remember(context) { context.copy(form = MomentObjectForm.OPENED, namedInFull = PeopleLines.NAMED_ON_CARD) }
    val rowContext = remember(context) { context.copy(form = MomentObjectForm.PATH, namedInFull = PeopleLines.NAMED_IN_FULL) }
    BoxWithConstraints(modifier.readableWidth().semantics { paneTitle = title }) {
        val available = maxWidth
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(top = Spacing.lg, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            Header(title, Modifier.padding(horizontal = CardLayout.PAGE_MARGIN))
            Preview(state, openedContext, available)
            OptionsRow(state, rowContext, column = available.value - 2 * CardLayout.PAGE_MARGIN.value, onSelect, onStep)
            Footer(state.phase, onConfirm, Modifier.padding(horizontal = CardLayout.PAGE_MARGIN))
        }
    }
}

@Composable
private fun Header(
    title: String,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.path_objects_pick_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** The selected model, large, at the held card's width: the form the opened page draws. */
@Composable
private fun Preview(
    state: CardChoiceState,
    context: MomentObjectContext,
    maxWidth: Dp,
) {
    val reduceMotion = rememberReduceMotion()
    val width = ObjectSizes.openedWidth(maxWidth)
    Crossfade(
        targetState = state.selection,
        modifier = Modifier.fillMaxWidth(),
        animationSpec = if (reduceMotion) snap() else tween(SWAP_MILLIS),
        label = "card-preview",
    ) { slug ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            MomentObjects.registered(slug)?.let { PreviewObject(it, state.snapshot, width, context) }
        }
    }
}

/**
 * The large model. The other models read as one picture with their own label; the classic card brings none (its host
 * gives it one), so the preview reads it as one node too: TalkBack must not walk the card's inside.
 */
@Composable
private fun PreviewObject(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    width: Dp,
    context: MomentObjectContext,
) {
    var label: String? = null
    if (spec.wearsCardShell) {
        val resources = LocalResources.current
        val locale = LocalConfiguration.current.locales[0]
        val modelName = stringResource(spec.displayName)
        label =
            remember(snapshot, context.soulsById, context.soulOrder, context.namedInFull, locale, modelName) {
                ObjectSpeech.label(
                    modelName = modelName,
                    snapshot = snapshot,
                    soulNames = context.soulsById.mapValues { it.value.name },
                    soulOrder = context.soulOrder,
                    resources = resources,
                    locale = locale,
                    carries = false,
                    namedInFull = context.namedInFull,
                )
            }
    }
    DrawnObject(spec, snapshot, width, context, label = label)
}

/**
 * The row: every option drawn at the Path's width, scaled to one height, its name under it, the selection ringed.
 * One adjustable element for TalkBack ("Card", the selected name, a slider's range); the options are hidden from it.
 */
@Composable
private fun OptionsRow(
    state: CardChoiceState,
    context: MomentObjectContext,
    column: Float,
    onSelect: (String) -> Unit,
    onStep: (Int) -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val index = state.options.indexOf(state.selection).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = index)
    // The chosen model opens centred (no animation), and follows every change.
    // Keyed on the index too: new content can insert an option before the selected one.
    LaunchedEffect(state.selection, index) { listState.centerItem(index, animate = !reduceMotion && listState.hasLaidOut()) }
    val rowLabel = stringResource(R.string.path_objects_card_row)
    val selectedName = stringResource(MomentObjectNames.nameRes(state.selection))
    val lastIndex = state.options.lastIndex
    Box(
        Modifier
            .fillMaxWidth()
            .testTag(PickerTags.ROW)
            .semantics {
                contentDescription = rowLabel
                stateDescription = selectedName
                progressBarRangeInfo =
                    ProgressBarRangeInfo(index.toFloat(), 0f..max(lastIndex, 0).toFloat(), max(0, state.options.size - 2))
                setProgress { target ->
                    // TalkBack asks for a fraction of the range when there are no steps: round away from where it is.
                    val delta = target - index
                    val offset = (if (delta > 0f) ceil(delta) else floor(delta)).toInt()
                    if (offset != 0) onStep(offset)
                    true
                }
            },
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = CardLayout.PAGE_MARGIN),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            items(state.options, key = { it }) { slug ->
                val spec = MomentObjects.registered(slug)
                if (spec != null) {
                    Option(spec, state.snapshot, context, column, selected = slug == state.selection, onSelect = { onSelect(slug) })
                }
            }
        }
    }
}

@Composable
private fun Option(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    context: MomentObjectContext,
    column: Float,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Column(
        Modifier.clickable(onClick = onSelect).clearAndSetSemantics { testTag = PickerTags.option(spec.slug) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
        Box(Modifier.border(BorderStroke(RING_WIDTH, ring), MaterialTheme.shapes.small).padding(RING_WIDTH + RING_GAP)) {
            Thumbnail(spec, snapshot, context, column)
        }
        Text(
            stringResource(MomentObjectNames.nameRes(spec.slug)),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.SemiBold else null,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** One option drawn once at its Path width, then scaled to [THUMB_HEIGHT]; it never sees the ring, so a selection change does not redraw it. */
@Composable
private fun Thumbnail(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    context: MomentObjectContext,
    column: Float,
) {
    val width = remember(spec, snapshot, column) { resolveDrawing(spec).pathWidth(snapshot, column) }
    DrawnObject(spec, snapshot, width, context, Modifier.scaledToHeight(THUMB_HEIGHT, width))
}

/**
 * Lays the child out at [width], whatever box it is in, then scales the drawing so it is [height] tall: the object is
 * never squeezed by a smaller box, and its height is what it measured (the card's aspect is approximate).
 */
private fun Modifier.scaledToHeight(
    height: Dp,
    width: Dp,
): Modifier =
    layout { measurable, _ ->
        val fixed = width.roundToPx()
        val placeable = measurable.measure(Constraints(minWidth = fixed, maxWidth = fixed))
        val target = height.roundToPx()
        val scale = if (placeable.height > 0) target.toFloat() / placeable.height else 1f
        layout((placeable.width * scale).roundToInt(), target) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }

@Composable
private fun Footer(
    phase: CardChoicePhase,
    onConfirm: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (phase == CardChoicePhase.FAILED) {
            Text(
                stringResource(R.string.path_objects_card_save_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                // A failed save is spoken, not only shown.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        PebblesPrimaryButton(
            text = stringResource(if (phase == CardChoicePhase.FAILED) R.string.action_retry else R.string.path_objects_looks_good),
            onClick = onConfirm,
            modifier = Modifier.testTag(PickerTags.BUTTON),
            enabled = phase != CardChoicePhase.SAVING && phase != CardChoicePhase.DONE,
            isLoading = phase == CardChoicePhase.SAVING,
        )
    }
}

private fun LazyListState.hasLaidOut(): Boolean = layoutInfo.visibleItemsInfo.isNotEmpty()

/** Centres item [index] in the viewport, waiting for the first layout; animated only when asked. */
private suspend fun LazyListState.centerItem(
    index: Int,
    animate: Boolean,
) {
    snapshotFlow { layoutInfo.viewportSize.width > 0 && layoutInfo.totalItemsCount > 0 }.first { it }
    var item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        scrollToItem(index)
        item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    }
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
    val delta = item.offset + item.size / 2f - viewportCenter
    if (animate) {
        animateScrollBy(delta, tween(SCROLL_MILLIS))
    } else {
        scrollBy(delta)
    }
}
