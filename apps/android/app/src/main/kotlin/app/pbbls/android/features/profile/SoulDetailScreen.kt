package app.pbbls.android.features.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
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
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.ui.GlyphView
import app.pbbls.android.core.ui.GlyphViewCase
import app.pbbls.android.core.ui.MomentDeleteDialog
import app.pbbls.android.core.ui.PebbleRow
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies

/**
 * Pushed detail for one soul — ports iOS `SoulDetailView.swift`: compact
 * header (56dp glyph + name + live pebble count), the moments whose pebble is
 * tagged with the soul on the shared [PebbleRow] (tap → the moment's read page,
 * R9; long-press → the R8 delete choice), and an Edit top-bar action opening
 * [SoulFormScreen] as a cover (D9 surface swap). The NavHost passes only the
 * soul id, so [SoulDetailViewModel] fetches the soul itself (iOS receives the
 * row from the list; deviation noted in the plan).
 *
 * @param onOpenMoment Opens the moment's read page (R9). It is path's screen,
 *   so it is reached through navigation rather than composed here (#914); this
 *   screen's resume refresh re-reads the list when it pops.
 * @param onInvite Opens the invite, from the sheet that says which connection they are.
 * @param showBack False beside its list on a large screen (#940): the list is
 *   the way back, and system back still pops.
 */
@Composable
fun SoulDetailScreen(
    soulId: String,
    onBack: () -> Unit,
    onEditSoul: () -> Unit,
    onOpenMoment: (String) -> Unit,
    onInvite: () -> Unit,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
    viewModel: SoulDetailViewModel = hiltViewModel(),
    connection: SoulConnectionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    val palettes = LocalEmotionPaletteService.current

    // Guarded on the id, so a rotation re-runs this without re-fetching.
    LaunchedEffect(soulId) {
        viewModel.start(soulId)
        connection.start(soulId)
    }

    // Returning from the edit form must re-read the soul: the ViewModel is
    // scoped to the back stack entry, which survives the round trip.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    SoulDetailContent(
        uiState = uiState,
        onBack = onBack,
        onEditSoul = onEditSoul,
        showBack = showBack,
        onRetry = viewModel::retry,
        onOpenMoment = onOpenMoment,
        onDeletePebble = viewModel::requestDelete,
        familiesFor = palettes::familiesOf,
        modifier = modifier,
        hapticsOn = viewModel.hapticsOn,
        connection = { SoulConnection(viewModel = connection, name = it.name, onInvite = onInvite) },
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
 * One soul without its ViewModel (#940): top bar, header and the moments they were at.
 * [SoulDetailScreen] wires it and owns the delete dialogs.
 *
 * @param showBack False beside its list on a large screen (#940): the list is
 *   the way back, and system back still pops.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23), for the rows' long press.
 * @param connection Which connection they are (F16), under the header.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoulDetailContent(
    uiState: SoulDetailUiState,
    onBack: () -> Unit,
    onEditSoul: () -> Unit,
    onRetry: () -> Unit,
    onOpenMoment: (String) -> Unit,
    onDeletePebble: (PathMoment) -> Unit,
    familiesFor: (PathMoment) -> List<String>?,
    hapticsOn: Boolean,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
    connection: @Composable (SoulWithGlyph) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme

    PebblesScreen(
        modifier = modifier,
        topBar = {
            PebblesTopBar(
                title = (uiState as? SoulDetailUiState.Content)?.soul?.name.orEmpty(),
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
                    if (uiState is SoulDetailUiState.Content) {
                        PebblesTopBarTextButton(
                            text = stringResource(R.string.pebble_detail_edit),
                            onClick = onEditSoul,
                        )
                    }
                },
            )
        },
    ) {
        // Exhaustive with no `else`: a new SoulDetailUiState case must be rendered.
        when (val state = uiState) {
            SoulDetailUiState.Loading ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }

            is SoulDetailUiState.Error ->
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

            is SoulDetailUiState.Content ->
                Column(Modifier.fillMaxSize()) {
                    SoulHeader(soul = state.soul, momentCount = state.moments.size)
                    if (state.moments.isEmpty()) {
                        Box(Modifier.padding(horizontal = 16.dp)) { connection(state.soul) }
                        ProfileEmptyState(
                            title = stringResource(R.string.soul_detail_empty_message),
                        )
                    } else {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 32.dp),
                        ) {
                            connection(state.soul)
                            PebblesListSection(
                                rows =
                                    state.moments.map { moment ->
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

/** Compact identity header — 56dp glyph + hand-face name + live moment count. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SoulHeader(
    soul: SoulWithGlyph,
    momentCount: Int,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphView(
            case = GlyphViewCase.DEFAULT,
            strokes = soul.glyph.strokes,
            viewBox = soul.glyph.viewBox,
            side = 56.dp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = soul.name,
                style = PebblesTheme.hand.bodyLeadHand,
                color = colors.onSurface,
            )
            // iOS uses the system caption face; the closest role is
            // labelMediumEmphasized (also the shared PebbleRow date treatment).
            Text(
                text = pluralStringResource(R.plurals.moments_count, momentCount, momentCount),
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
