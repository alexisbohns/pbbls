package app.pbbls.android.features.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.designsystem.ListGroup
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.PebblesTopBarTextButton
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.PeerGlyphMark
import app.pbbls.android.core.ui.failure
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Which connection this person is (F16): one is picked, and nothing is written before Link. Nothing closes the sheet while
 * the link is written.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoulConnectionSheet(
    state: SoulConnectionState,
    name: String,
    onPick: (String) -> Unit,
    onLink: () -> Unit,
    onInvite: () -> Unit,
    onClose: () -> Unit,
) {
    // Kept through the slide away.
    var isShown by remember { mutableStateOf(state.isPicking) }
    LaunchedEffect(state.isPicking) { if (state.isPicking) isShown = true }
    if (!isShown) return
    val mayLeave by rememberUpdatedState(!state.isSaving)
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target -> target != SheetValue.Hidden || mayLeave },
        )
    LaunchedEffect(state.isPicking) {
        if (state.isPicking) {
            sheetState.show()
        } else {
            sheetState.hide()
            isShown = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        // The stock back would not ask whether a link is being written.
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(state = backState) { onClose() }
        SoulConnectionSheetContent(state, name, onPick, onLink, onInvite, onClose, Modifier.fillMaxHeight())
    }
}

/** The sheet's inside without the sheet, so the previews render it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulConnectionSheetContent(
    state: SoulConnectionState,
    name: String,
    onPick: (String) -> Unit,
    onLink: () -> Unit,
    onInvite: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val space = PebblesTheme.spacing
    Column(modifier.fillMaxWidth()) {
        AnnouncedFailures(failure(state.linkErrorRes, state.failures))
        PebblesTopBar(
            title = stringResource(R.string.soul_link_action),
            leading = { PebblesTopBarTextButton(stringResource(R.string.action_cancel), onClose, enabled = !state.isSaving) },
            trailing = {
                if (state.isSaving) {
                    LoadingIndicator(Modifier.size(40.dp))
                } else {
                    TextButton(onClick = onLink, enabled = state.canLink) { Text(stringResource(R.string.soul_link_action)) }
                }
            },
        )
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = space.lg)
                    .padding(top = space.sm, bottom = space.xxl),
            verticalArrangement = Arrangement.spacedBy(space.lg),
        ) {
            Text(
                text = stringResource(R.string.soul_link_which, name),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            state.linkErrorRes?.let {
                Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            ConnectionChoices(state, onPick)
            InviteRow(isEnabled = !state.isSaving, onInvite = onInvite)
            SoulLinkNote(name)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionChoices(
    state: SoulConnectionState,
    onPick: (String) -> Unit,
) {
    val someone = stringResource(R.string.connections_unnamed_peer)
    ListGroup(
        items =
            state.connections.map { connection ->
                {
                    val other = state.taken(connection.connectionId)
                    val isPicked = connection.connectionId == state.pickedId
                    val detail = connectionDetail(connection, other)
                    SegmentedListItem(
                        onClick = { onPick(connection.connectionId) },
                        shapes = shapes,
                        colors = colors,
                        enabled = other == null && !state.isSaving,
                        modifier =
                            Modifier.semantics {
                                role = Role.RadioButton
                                selected = isPicked
                            },
                        leadingContent = { PeerGlyphMark(glyph = connection.peer.glyph, side = 32.dp) },
                        supportingContent = detail?.let { { Text(it) } },
                        trailingContent =
                            if (other == null) {
                                { RadioButton(selected = isPicked, onClick = null) }
                            } else {
                                null
                            },
                    ) {
                        Text(connection.peer.displayName ?: someone)
                    }
                }
            },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InviteRow(
    isEnabled: Boolean,
    onInvite: () -> Unit,
) {
    ListGroup(
        items =
            listOf {
                SegmentedListItem(
                    onClick = onInvite,
                    shapes = shapes,
                    colors = colors,
                    enabled = isEnabled,
                    leadingContent = {
                        PbblsGlyphImage(
                            glyph = PbblsGlyph.PLUS_CIRCLE,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.soul_link_invite_detail)) },
                ) {
                    Text(stringResource(R.string.soul_link_invite))
                }
            },
    )
}

/** Whose connection it is already, else since when. */
@Composable
private fun connectionDetail(
    connection: Connection,
    other: SoulLink?,
): String? {
    if (other != null) return stringResource(R.string.soul_link_taken, other.name)
    val locale = LocalConfiguration.current.locales[0]
    return remember(connection.connectedAt, locale) { connectedOn(connection.connectedAt, locale) }
        ?.let { stringResource(R.string.soul_link_since, it) }
}

/** "3 October 2026"; null when [connectedAt] is unreadable. */
internal fun connectedOn(
    connectedAt: String,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String? =
    runCatching { OffsetDateTime.parse(connectedAt) }
        .getOrNull()
        ?.atZoneSameInstant(zone)
        ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
