package app.pbbls.android.features.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.designsystem.PebblesScreen
import app.pbbls.android.core.designsystem.PebblesSectionHeader
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.model.SharedPhoto
import app.pbbls.android.core.ui.PeerGlyphMark

/**
 * A connection's page (#1852, ports iOS `ConnectionDetailView`): who they are, and the moments they share
 * with me. Pushed from the Circle list. Nothing here notifies or marks as new.
 */
@Composable
fun ConnectionDetailScreen(
    connectionId: String,
    onBack: () -> Unit,
    onReport: (SharedMoment) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConnectionDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(connectionId) { viewModel.start(connectionId) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ConnectionDetailContent(
        uiState = uiState,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onReport = onReport,
        loadPhoto = viewModel::photo,
        modifier = modifier,
    )
}

/** Stateless connection page: what the screenshot previews drive. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectionDetailContent(
    uiState: ConnectionDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onReport: (SharedMoment) -> Unit,
    loadPhoto: suspend (SharedPhoto) -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val peerName =
        (uiState as? ConnectionDetailUiState.Content)
            ?.let { it.connection.peer.displayName ?: stringResource(R.string.connections_unnamed_peer) }
            .orEmpty()

    PebblesScreen(
        modifier = modifier,
        topBar = {
            PebblesTopBar(
                title = peerName,
                leading = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.profile_back_a11y),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                },
            )
        },
    ) {
        // Exhaustive with no `else`: a new ConnectionDetailUiState case must be rendered.
        when (uiState) {
            ConnectionDetailUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
            ConnectionDetailUiState.Gone -> CenteredMessage(stringResource(R.string.connection_detail_gone))
            is ConnectionDetailUiState.Error -> CenteredMessage(stringResource(uiState.messageRes), onRetry)
            is ConnectionDetailUiState.Content ->
                PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                    SharedMomentsList(uiState, onLoadMore, onReport, loadPhoto)
                }
        }
    }
}

@Composable
private fun CenteredMessage(
    message: String,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = PebblesTheme.spacing.xxl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        onRetry?.let { TextButton(onClick = it) { Text(stringResource(R.string.action_retry)) } }
    }
}

@Composable
private fun SharedMomentsList(
    state: ConnectionDetailUiState.Content,
    onLoadMore: () -> Unit,
    onReport: (SharedMoment) -> Unit,
    loadPhoto: suspend (SharedPhoto) -> ByteArray?,
) {
    val spacing = PebblesTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = spacing.lg, end = spacing.lg, bottom = spacing.xxl),
    ) {
        item(key = "header") {
            ConnectionHeader(state.connection)
            PebblesSectionHeader(
                text = stringResource(R.string.connection_detail_section),
                modifier = Modifier.padding(top = spacing.lg, bottom = spacing.sm).semantics { heading() },
            )
        }
        if (state.moments.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.connection_detail_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = spacing.md),
                )
            }
        }
        itemsIndexed(state.moments, key = { _, moment -> moment.id }) { index, moment ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SharedMomentRow(
                moment = moment,
                ownerName = state.connection.peer.displayName,
                onReport = { onReport(moment) },
                loadPhoto = loadPhoto,
                modifier = Modifier.padding(vertical = spacing.lg),
            )
        }
        if (state.next != NextPage.NONE) {
            item(key = "more") { MoreFooter(state.next, onLoadMore) }
        }
    }
}

@Composable
private fun ConnectionHeader(connection: Connection) {
    val locale = LocalConfiguration.current.locales[0]
    val since = remember(connection.connectedAt, locale) { connectedSince(connection.connectedAt, locale = locale) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md),
        modifier = Modifier.padding(vertical = PebblesTheme.spacing.sm),
    ) {
        PeerGlyphMark(glyph = connection.peer.glyph, side = 40.dp)
        since?.let {
            Text(
                text = stringResource(R.string.connection_detail_since, it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MoreFooter(
    next: NextPage,
    onLoadMore: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (next == NextPage.FAILED) {
            Text(
                text = stringResource(R.string.connection_detail_more_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        if (next == NextPage.LOADING) {
            LoadingIndicator(modifier = Modifier.size(48.dp))
        } else {
            TextButton(onClick = onLoadMore) { Text(stringResource(R.string.connection_detail_load_more)) }
        }
    }
}
