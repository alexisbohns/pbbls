package app.pbbls.android.features.path.batch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.PebblesTopBarTextButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.ui.Announced
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.Failure
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.kept.FailedLine

private val MIN_TARGET = 48.dp

/** What the batch became (canvas L4): the moments kept, what failed with Retry, and those still without a name. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColumnScope.BatchSummaryPage(
    uiState: BatchUiState,
    actions: BatchActions,
) {
    val colors = MaterialTheme.colorScheme
    val kept = uiState.kept
    val unnamed = uiState.unnamed.size
    PebblesTopBar(
        title = "",
        trailing = {
            if (uiState.isLeaving) {
                val waiting = stringResource(R.string.voice_loading)
                LoadingIndicator(Modifier.size(MIN_TARGET).semantics { contentDescription = waiting })
            } else {
                PebblesTopBarTextButton(
                    text = stringResource(R.string.kept_done),
                    onClick = { actions.onLeave(null) },
                    color = colors.primary,
                )
            }
        },
    )
    val trouble = troubleText(uiState)
    Column(
        modifier =
            Modifier
                .weight(1f)
                .readableWidth()
                .verticalScroll(rememberScrollState())
                .then(
                    if (unnamed == 0) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier,
                ).padding(horizontal = Spacing.lg)
                .padding(top = Spacing.xs, bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text(
                text = if (kept == 0) stringResource(R.string.batch_none_kept) else pluralStringResource(R.plurals.batch_kept, kept, kept),
                style = MaterialTheme.typography.headlineMediumEmphasized,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (kept > 0) BatchLockLine(stringResource(R.string.batch_kept_detail))
        }
        BatchGrid(uiState.items) { item, at -> SummaryTile(item, uiState, actions, at) }
        trouble?.let { Trouble(it, uiState, actions.onRetry) }
        if (unnamed > 0) {
            Text(
                text = pluralStringResource(R.plurals.batch_unnamed, unnamed, unnamed),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
    SummaryAnnounced(uiState, trouble)
    if (unnamed > 0) {
        BatchBar {
            PebblesPrimaryButton(
                text =
                    pluralStringResource(
                        if (unnamed ==
                            kept
                        ) {
                            R.plurals.batch_name_all
                        } else {
                            R.plurals.batch_name_others
                        },
                        unnamed,
                        unnamed,
                    ),
                onClick = actions.onNameOthers,
            )
        }
    }
}

/** A moment kept opens its page; a photo that failed only says so. */
@Composable
private fun SummaryTile(
    item: BatchItem,
    uiState: BatchUiState,
    actions: BatchActions,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val name = uiState.names[item.snapId]
    val momentId = item.momentId
    val failure = stringResource(if (item.status == BatchStatus.SENDING) R.string.batch_retrying else R.string.batch_not_sent)
    val spoken =
        if (momentId != null) {
            stringResource(R.string.batch_open, name ?: BatchWhen.dayAndTime(item.happenedAt, locale))
        } else {
            "${stringResource(R.string.photo_label)} $failure"
        }
    val press =
        if (momentId == null) {
            Modifier
        } else {
            Modifier.clickable(enabled = !uiState.isLeaving, role = Role.Button) { actions.onLeave(momentId) }
        }
    Column(
        modifier = modifier.clip(MaterialTheme.shapes.small).then(press).semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        BatchTile(
            id = item.snapId,
            thumb = uiState.thumbs[item.snapId],
            isFaded = momentId == null,
            status = item.status.takeIf { it == BatchStatus.SENDING },
        )
        // One line for all, so a row keeps its height.
        Box(Modifier.fillMaxWidth().clearAndSetSemantics {}, Alignment.CenterStart) {
            Text(" ", style = BatchType.name)
            when {
                momentId == null ->
                    // On its way again, the wheel says it.
                    if (item.status != BatchStatus.SENDING) Text(failure, style = BatchType.failed, color = colors.error)
                // The hand's last letter runs past its width: the space gives it room.
                name != null ->
                    Text("$name ", style = BatchType.name, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else -> Text(BatchWhen.time(item.happenedAt, locale), style = BatchType.time, color = colors.onSurface)
            }
        }
    }
}

/** How many failed, that the others did not, and the texts; null when nothing did. */
@Composable
private fun troubleText(uiState: BatchUiState): String? {
    val kept = uiState.kept
    val failed = uiState.failed
    return listOfNotNull(
        when {
            failed == 0 -> null
            kept == 0 -> stringResource(R.string.batch_all_failed)
            else ->
                pluralStringResource(R.plurals.batch_failed, failed, failed) + " " +
                    pluralStringResource(R.plurals.batch_safe, kept, kept)
        },
        pluralStringResource(R.plurals.batch_unsaved, uiState.unsaved, uiState.unsaved).takeIf { uiState.unsaved > 0 },
    ).joinToString("\n").ifEmpty { null }
}

/** One button for all that failed. */
@Composable
private fun Trouble(
    text: String,
    uiState: BatchUiState,
    onRetry: () -> Unit,
) = FailedLine(
    text = text,
    button = stringResource(R.string.action_retry),
    isBusy = uiState.isRetrying,
    enabled = !uiState.isLeaving,
    onPress = onRetry,
)

/** What failed as the summary comes, then where a retry stands and what came of it. */
@Composable
private fun SummaryAnnounced(
    uiState: BatchUiState,
    trouble: String?,
) {
    AnnouncedFailures(
        when {
            trouble == null || uiState.isRetrying -> null
            uiState.hasRetried -> failure(R.string.batch_retry_failed, uiState.retries)
            else -> Failure(trouble)
        },
    )
    val going = R.string.batch_retrying.takeIf { uiState.isRetrying }
    val done = R.string.batch_retry_done.takeIf { uiState.hasRetried && trouble == null }
    Announced((going ?: done)?.let { stringResource(it) })
}
