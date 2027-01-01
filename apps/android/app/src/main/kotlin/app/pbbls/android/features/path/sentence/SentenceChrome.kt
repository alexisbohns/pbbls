package app.pbbls.android.features.path.sentence

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesActionHeight
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.rememberTouchExploration
import app.pbbls.android.features.path.sharing.LARGE_TEXT

private val TARGET = 48.dp
private val QUIET_WIDTH = 104.dp

/** A finger that moved this far up or down swiped. */
private val SWIPE = 60.dp

/** In one column from here. */
@Composable
internal fun isLargeText(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT

/** Back, what is being written, and ✕ where leaving would take several presses. */
@Composable
internal fun SentenceHeader(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs), verticalAlignment = Alignment.Top) {
        FilledIconButton(
            onClick = onBack,
            modifier = Modifier.size(TARGET),
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
        ) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.record_back_a11y))
        }
        Box(
            Modifier.weight(1f).heightIn(min = TARGET).padding(horizontal = Spacing.sm),
            contentAlignment = Alignment.Center,
        ) { content() }
        // Its room is kept, so that the middle is the page's.
        Box(Modifier.size(TARGET)) {
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(TARGET)) {
                    Icon(
                        painterResource(R.drawable.ic_x_circle),
                        stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The stem, then its answer on a line of its own (F27). */
@Composable
internal fun SentenceLineText(
    line: SentenceLine,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(line.stem, style = style, textAlign = TextAlign.Center)
        line.answer?.let { Text(it, style = style, textAlign = TextAlign.Center) }
    }
}

/** A heading that takes the focus as its screen opens, so that a screen reader starts from it. */
internal fun Modifier.screenHeading(focus: FocusRequester): Modifier =
    focusRequester(focus).focusable().semantics(mergeDescendants = true) { heading() }

/**
 * A button that can take the focus back from what it opened. Under a finger a button takes none, which leaves a screen
 * reader at the top of the page: with one on, this button does. Without one nothing is asked, as the focus would show.
 */
@Composable
internal fun Modifier.returnsFocus(focus: FocusRequester): Modifier {
    val isRead = rememberTouchExploration()
    return focusRequester(focus).then(if (isRead) Modifier.focusProperties { canFocus = true } else Modifier)
}

/** The buttons at the bottom, which never scroll away. In a large text, one over the other. */
@Composable
internal fun SentenceBar(
    modifier: Modifier = Modifier,
    isRuled: Boolean = false,
    quiet: (@Composable (Modifier) -> Unit)? = null,
    main: @Composable (Modifier) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (isRuled) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val room = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md)
        if (isLargeText()) {
            Column(room, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                quiet?.invoke(Modifier.fillMaxWidth())
                main(Modifier)
            }
        } else {
            Row(room, horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                quiet?.invoke(Modifier)
                main(Modifier.weight(1f))
            }
        }
    }
}

/** "All", beside the main button. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SentenceAllButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapesFor(PebblesActionHeight),
        modifier = modifier.widthIn(min = QUIET_WIDTH).heightIn(min = PebblesActionHeight),
        enabled = enabled,
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        contentPadding = ButtonDefaults.contentPaddingFor(PebblesActionHeight),
    ) {
        Text(text, style = ButtonDefaults.textStyleFor(PebblesActionHeight), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun ValidateButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = PebblesPrimaryButton(stringResource(R.string.sentence_validate), onClick, modifier, enabled)

/**
 * One swipe up or down, told as the finger lifts (F21). What scrolls under the finger keeps it, and a press that became a
 * swipe is no longer a tap on what it started from.
 */
@Composable
internal fun Modifier.swipes(
    onUp: () -> Unit = {},
    onDown: () -> Unit = {},
): Modifier {
    val threshold = with(LocalDensity.current) { SWIPE.toPx() }
    val up by rememberUpdatedState(onUp)
    val down by rememberUpdatedState(onDown)
    var travel by remember { mutableFloatStateOf(0f) }
    return draggable(
        state = rememberDraggableState { travel += it },
        orientation = Orientation.Vertical,
        onDragStarted = { travel = 0f },
        onDragStopped = {
            if (travel <= -threshold) {
                up()
            } else if (travel >= threshold) {
                down()
            }
        },
    )
}

/** This page is the one the fade is taking away. */
internal val AnimatedVisibilityScope.isLeaving: Boolean get() = transition.targetState == EnterExitState.PostExit
