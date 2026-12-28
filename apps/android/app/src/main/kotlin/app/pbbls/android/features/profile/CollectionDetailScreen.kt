package app.pbbls.android.features.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.R
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.designsystem.DeleteErrorDialog
import app.pbbls.android.core.designsystem.PebblesListSection
import app.pbbls.android.core.designsystem.PebblesScreen
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.PebblesTopBarTextButton
import app.pbbls.android.core.designsystem.ProfileEmptyState
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.ui.MomentDeleteDialog
import app.pbbls.android.core.ui.PebbleRow
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.features.profile.components.CollectionModeBadge
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pushed detail for one collection — ports iOS `CollectionDetailView.swift`:
 * a subheader row (mode badge + live pebble count), the moments whose pebble is
 * in the collection, grouped by calendar month with locale-formatted headers
 * (D14), tap → the moment's read page (R9), long-press → the R8 delete
 * choice, and an Edit top-bar action opening [CollectionFormScreen] as a cover (D9 surface
 * swap). The NavHost passes only the collection id, so
 * [CollectionDetailViewModel] fetches the collection itself (same named
 * deviation as the soul detail), and it owns the month grouping — only the
 * locale-dependent header formatting lives in [CollectionDetailContent],
 * because only the view knows the active locale.
 *
 * @param onOpenMoment Opens the moment's read page through navigation, as on
 *   the soul detail (#914, R9).
 * @param showBack False beside its list on a large screen (#940): the list is
 *   the way back, and system back still pops.
 */
@Composable
fun CollectionDetailScreen(
    collectionId: String,
    onBack: () -> Unit,
    onEditCollection: () -> Unit,
    onOpenMoment: (String) -> Unit,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
    viewModel: CollectionDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    val palettes = LocalEmotionPaletteService.current

    // Guarded on the id, so a rotation re-runs this without re-fetching.
    LaunchedEffect(collectionId) { viewModel.start(collectionId) }

    // Returning from the edit form must re-read the collection: the ViewModel
    // is scoped to the back stack entry, which survives the round trip.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    CollectionDetailContent(
        uiState = uiState,
        onBack = onBack,
        onEditCollection = onEditCollection,
        showBack = showBack,
        onRetry = viewModel::retry,
        onOpenMoment = onOpenMoment,
        onDeletePebble = viewModel::requestDelete,
        familiesFor = palettes::familiesOf,
        modifier = modifier,
        hapticsOn = viewModel.hapticsOn,
    )

    covers.pendingDeletion?.let { target ->
        MomentDeleteDialog(
            hasPebble = target.isCompleted,
            isShared = target.pebble != null && target.pebble.visibility != Visibility.SECRET,
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::cancelDelete,
        )
    }
    if (covers.didDeleteFail) {
        DeleteErrorDialog(message = stringResource(R.string.moment_delete_error), onDismiss = viewModel::dismissDeleteError)
    }
}

/**
 * One collection without its ViewModel (#940): top bar and the month-grouped
 * pebbles. [CollectionDetailScreen] wires it and owns the covers and dialogs.
 *
 * @param showBack False beside its list on a large screen (#940): the list is
 *   the way back, and system back still pops.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23), for the rows' long press.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CollectionDetailContent(
    uiState: CollectionDetailUiState,
    onBack: () -> Unit,
    onEditCollection: () -> Unit,
    onRetry: () -> Unit,
    onOpenMoment: (String) -> Unit,
    onDeletePebble: (PathMoment) -> Unit,
    familiesFor: (PathMoment) -> List<String>?,
    hapticsOn: Boolean,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val locale = Locale.getDefault()
    val monthFormatter = remember(locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }

    PebblesScreen(
        modifier = modifier,
        topBar = {
            PebblesTopBar(
                title = (uiState as? CollectionDetailUiState.Content)?.collection?.name.orEmpty(),
                leading = {
                    if (showBack) {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.profile_back_a11y),
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                },
                trailing = {
                    if (uiState is CollectionDetailUiState.Content) {
                        PebblesTopBarTextButton(
                            text = stringResource(R.string.pebble_detail_edit),
                            onClick = onEditCollection,
                        )
                    }
                },
            )
        },
    ) {
        // Exhaustive with no `else`: a new CollectionDetailUiState case must be rendered.
        when (val state = uiState) {
            CollectionDetailUiState.Loading ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }

            is CollectionDetailUiState.Error ->
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(state.messageRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                    TextButton(onClick = onRetry) {
                        Text(
                            text = stringResource(R.string.profile_retry),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                        )
                    }
                }

            is CollectionDetailUiState.Content ->
                if (state.moments.isEmpty()) {
                    ProfileEmptyState(
                        title = stringResource(R.string.soul_detail_empty_title),
                        message = stringResource(R.string.collection_detail_empty_message),
                    )
                } else {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.xl),
                    ) {
                        PebblesListSection(
                            rows =
                                listOf(
                                    {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            CollectionModeBadge(mode = state.collection.mode)
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                text = pebbleCountLabel(state.moments.size),
                                                style = MaterialTheme.typography.labelMediumEmphasized,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    },
                                ),
                        )
                        state.groups.forEach { (month, monthPebbles) ->
                            PebblesListSection(
                                header = month.format(monthFormatter),
                                rows =
                                    monthPebbles.map { moment ->
                                        {
                                            PebbleRow(
                                                moment = moment,
                                                families = rememberFamilies(moment, familiesFor),
                                                onTap = { onOpenMoment(moment.id) },
                                                onDelete = { onDeletePebble(moment) },
                                                hapticsOn = hapticsOn,
                                            )
                                        }
                                    },
                            )
                        }
                    }
                }
        }
    }
}
