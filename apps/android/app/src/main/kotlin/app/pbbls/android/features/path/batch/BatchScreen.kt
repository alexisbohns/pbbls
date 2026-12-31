package app.pbbls.android.features.path.batch

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.voice.OnAppStopped

/** What the pages of a batch report; every default is a no-op, for previews. */
class BatchActions(
    val onBack: () -> Unit = {},
    val onKeepAll: () -> Unit = {},
    /** The photo a text was typed on, and the text. */
    val onName: (String, String) -> Unit = { _, _ -> },
    val onWords: (String, String) -> Unit = { _, _ -> },
    val onNext: () -> Unit = {},
    val onSkip: () -> Unit = {},
    val onFinishLater: () -> Unit = {},
    val onNameOthers: () -> Unit = {},
    val onRetry: () -> Unit = {},
    /** To the page of one moment, or to the Path. */
    val onLeave: (String?) -> Unit = {},
    val onLeaveAnyway: (BatchQuestion) -> Unit = {},
    val onStay: (BatchQuestion) -> Unit = {},
)

/**
 * Several photos at once (F6): the board, naming, the summary, over the start page. [onBack] is back from the board,
 * before anything is kept; [onExit] leaves for the Path or for the page of one moment; [onLost] closes a batch whose
 * photos are gone with the process that held them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchScreen(
    onBack: () -> Unit,
    onExit: (BatchExit) -> Unit,
    onLost: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BatchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = rememberTapHaptics { viewModel.hapticsOn }
    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is BatchEffect.Haptic -> haptic(effect.flavor)
            is BatchEffect.Leave -> onExit(effect.exit)
            BatchEffect.Back -> onBack()
            BatchEffect.Lost -> onLost()
        }
    }
    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.onBack() }
    // It may not come back.
    OnAppStopped(viewModel::onAppStopped)
    BatchContent(uiState, viewModel.actions, modifier, isKeyboardUp = WindowInsets.isImeVisible)
}

/** Stateless: what the previews render. [initialField] is the field focused before any is, for them. */
@Composable
internal fun BatchContent(
    uiState: BatchUiState,
    actions: BatchActions,
    modifier: Modifier = Modifier,
    isKeyboardUp: Boolean = false,
    initialField: MomentField? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Lost with its process: the screen is only on its way out.
        if (uiState.items.isEmpty()) return@Column
        when (uiState.phase) {
            BatchPhase.BOARD, BatchPhase.KEEPING -> BatchBoardPage(uiState, actions)
            BatchPhase.NAMING -> uiState.naming?.let { BatchNamingPage(uiState, it, actions, isKeyboardUp, initialField) }
            BatchPhase.SUMMARY -> BatchSummaryPage(uiState, actions)
        }
    }
    when (uiState.question) {
        BatchQuestion.PHOTOS ->
            LeaveDialog(
                title = stringResource(R.string.batch_leave_title),
                detail = R.string.batch_leave_detail,
                onLeave = { actions.onLeaveAnyway(BatchQuestion.PHOTOS) },
                onStay = { actions.onStay(BatchQuestion.PHOTOS) },
            )
        BatchQuestion.TEXTS -> {
            val unsaved = uiState.unsaved.coerceAtLeast(1)
            LeaveDialog(
                title = pluralStringResource(R.plurals.batch_unsaved, unsaved, unsaved),
                detail = null,
                onLeave = { actions.onLeaveAnyway(BatchQuestion.TEXTS) },
                onStay = { actions.onStay(BatchQuestion.TEXTS) },
            )
        }
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LeaveDialog(
    title: String,
    @StringRes detail: Int?,
    onLeave: () -> Unit,
    onStay: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        // A tap outside loses nothing.
        onDismissRequest = onStay,
        containerColor = colors.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurface) },
        text = detail?.let { { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) } },
        confirmButton = {
            TextButton(onClick = onLeave) {
                Text(stringResource(R.string.kept_leave), style = MaterialTheme.typography.bodyLarge, color = colors.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onStay) {
                Text(stringResource(R.string.batch_stay), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            }
        },
    )
}
