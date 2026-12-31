package app.pbbls.android.core.ui.souls

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.SoulMark

private val FADE_WIDTH = 24.dp
private val CHIP_MAX_WIDTH = 200.dp
private val CHIP_GLYPH = 20.dp
private val CLEAR_ICON = 18.dp
private const val WRAP_FONT_SCALE = 1.5f

/**
 * The pick-mode bar under the list: the chosen souls as chips (each removes itself), then the
 * button that confirms. At large font the chips wrap above the button (S8). Hosts decide the button
 * through [SoulChooserState.button]; a browse chooser draws no tray at all. The tint runs to the
 * bottom edge and the content sits above the gesture bar, unless a host already consumed that inset
 * (then it adds nothing); a raised keyboard replaces the bar, so it is not counted twice. The last write's [error] sits
 * over them, and the button retries it; [isSaving] rests the button, and so does a person being
 * created: the choice would leave without them. Over the chips, whether someone just chosen is a connection ([linking]);
 * nothing else moves while that is written.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoulChooserTray(
    state: SoulChooserState,
    onDone: () -> Unit,
    onHaptic: (TapHaptic) -> Unit,
    modifier: Modifier = Modifier,
    isSaving: Boolean = false,
    error: String? = null,
    linking: SoulLinking? = null,
) {
    val button = state.button ?: return
    val trayInsets = WindowInsets.navigationBars.exclude(WindowInsets.ime)
    val colors = MaterialTheme.colorScheme
    val chosen = state.selection.mapNotNull { id -> state.souls.firstOrNull { it.id == id } }
    val wraps = LocalDensity.current.fontScale >= WRAP_FONT_SCALE
    val space = PebblesTheme.spacing
    val chips: @Composable () -> Unit = {
        chosen.forEach { soul ->
            SoulChip(
                soul = soul,
                onRemove = {
                    onHaptic(TapHaptic.SELECTION)
                    state.remove(soul.id)
                },
            )
        }
    }
    val doneButton: @Composable () -> Unit = {
        Button(
            enabled = !isSaving && !state.isCreating && linking?.isSaving != true,
            onClick = {
                onHaptic(TapHaptic.ADVANCE)
                onDone()
            },
        ) {
            Text(
                text =
                    when {
                        error != null -> stringResource(R.string.profile_retry)
                        button is SoulChooserButton.Done -> stringResource(R.string.souls_done_count, button.count)
                        button == SoulChooserButton.DoneEmpty -> stringResource(R.string.souls_done)
                        else -> stringResource(R.string.record_action_skip)
                    },
            )
        }
    }
    val lines: @Composable () -> Unit = {
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // The search is about someone else, and the keyboard needs the room.
        if (linking != null && !state.isSearching) LinkQuestionLine(linking, state, isEnabled = !isSaving)
    }
    if (wraps) {
        Column(
            modifier =
                modifier
                    .fillMaxWidth()
                    .background(colors.surfaceContainer)
                    .windowInsetsPadding(trayInsets)
                    .padding(space.lg),
            verticalArrangement = Arrangement.spacedBy(space.sm),
        ) {
            lines()
            if (chosen.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(space.sm)) { chips() }
            }
            Box(Modifier.align(Alignment.End)) { doneButton() }
        }
    } else {
        Column(
            modifier =
                modifier
                    .fillMaxWidth()
                    .background(colors.surfaceContainer)
                    .windowInsetsPadding(trayInsets)
                    .padding(horizontal = space.lg, vertical = space.md),
            verticalArrangement = Arrangement.spacedBy(space.sm),
        ) {
            lines()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space.md),
            ) {
                ChipScroller(fade = colors.surfaceContainer) { chips() }
                doneButton()
            }
        }
    }
}

/** A horizontally scrolling chip line that dissolves at its right edge, never a hard clip. */
@Composable
private fun RowScope.ChipScroller(
    fade: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    Box(modifier = Modifier.weight(1f)) {
        Row(
            modifier = Modifier.horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
            Box(Modifier.width(FADE_WIDTH))
        }
        Box(
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(width = FADE_WIDTH, height = 32.dp)
                    .background(Brush.horizontalGradient(listOf(fade.copy(alpha = 0f), fade))),
        )
    }
}

@Composable
private fun SoulChip(
    soul: SoulWithGlyph,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val removeLabel = stringResource(R.string.souls_remove_named, soul.name)
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(text = soul.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        avatar = { SoulMark(glyph = soul.glyph, ink = colors.onPrimaryContainer, modifier = Modifier.size(CHIP_GLYPH)) },
        trailingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_x_circle),
                contentDescription = null,
                modifier = Modifier.size(CLEAR_ICON),
            )
        },
        colors =
            InputChipDefaults.inputChipColors(
                selectedContainerColor = colors.primaryContainer,
                selectedLabelColor = colors.onPrimaryContainer,
                selectedTrailingIconColor = colors.onPrimaryContainer,
            ),
        border = null,
        modifier = Modifier.widthIn(max = CHIP_MAX_WIDTH).semantics { contentDescription = removeLabel },
    )
}
