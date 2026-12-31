package app.pbbls.android.features.path.batch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.ui.Announced
import java.time.ZoneId

private const val COUNTING_ALPHA = 0.8f

/** The photos picked, by day, and one button that keeps them all for their owner (canvas L2). They stay in place while they go. */
@Composable
internal fun ColumnScope.BatchBoardPage(
    uiState: BatchUiState,
    actions: BatchActions,
) {
    val isKeeping = uiState.phase == BatchPhase.KEEPING
    val count = uiState.items.size
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    PebblesTopBar(
        title = pluralStringResource(R.plurals.batch_title, count, count),
        leading = {
            IconButton(onClick = actions.onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.record_back_a11y))
            }
        },
    )
    Column(
        modifier =
            Modifier
                .weight(1f)
                .readableWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(top = Spacing.xs, bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        if (uiState.left > 0) {
            Text(
                text = pluralStringResource(R.plurals.batch_left_out, uiState.left, uiState.left),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        if (uiState.isRead) {
            byDay(uiState.items, ZoneId.systemDefault()).forEach { (day, items) ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(
                        text = BatchWhen.day(day, locale).uppercase(locale),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.semantics { heading() },
                    )
                    BoardGrid(items, uiState, isKeeping)
                }
            }
        } else {
            BoardGrid(uiState.items, uiState, isKeeping)
        }
    }
    // About four times in a batch.
    val announced = announcedKept(uiState.kept, count)
    Announced(pluralStringResource(R.plurals.batch_progress, announced, announced, count).takeIf { isKeeping && announced > 0 })
    BatchBar {
        BatchLockLine(stringResource(R.string.batch_secret_for_now))
        val keep = pluralStringResource(R.plurals.batch_keep_all, count, count)
        val progress = pluralStringResource(R.plurals.batch_progress, uiState.kept, uiState.kept, count)
        // Reading the dates first.
        val reading = stringResource(R.string.voice_loading)
        PebblesPrimaryButton(
            text = if (isKeeping) progress else keep,
            onClick = actions.onKeepAll,
            isLoading = !uiState.isRead,
            modifier =
                when {
                    !uiState.isRead ->
                        Modifier.semantics {
                            contentDescription = keep
                            stateDescription = reading
                        }
                    // Only a count by then: it does nothing, but it must stay readable.
                    isKeeping -> Modifier.alpha(COUNTING_ALPHA).semantics { disabled() }
                    else -> Modifier
                },
        )
    }
}

@Composable
private fun BoardGrid(
    items: List<BatchItem>,
    uiState: BatchUiState,
    isKeeping: Boolean,
) {
    val locale = LocalConfiguration.current.locales[0]
    val photo = stringResource(R.string.photo_label)
    BatchGrid(items) { item, at ->
        // Its line is there before the date is read.
        val caption =
            when {
                !uiState.isRead -> ""
                item.fromPhoto -> BatchWhen.time(item.happenedAt, locale)
                else -> stringResource(R.string.batch_now)
            }
        // Read when it is reached, never announced: the count is.
        val state =
            when (item.status) {
                BatchStatus.KEPT -> stringResource(R.string.batch_tile_kept)
                BatchStatus.SENDING -> stringResource(R.string.batch_tile_going)
                BatchStatus.WAITING, BatchStatus.FAILED -> null
            }
        Column(
            modifier =
                at.clearAndSetSemantics {
                    contentDescription = "$photo $caption".trim()
                    state?.let { stateDescription = it }
                },
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            BatchTile(
                id = item.snapId,
                thumb = uiState.thumbs[item.snapId],
                isFaded = isKeeping && item.status != BatchStatus.KEPT,
                status = item.status,
            )
            Text(caption, style = BatchType.time, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
