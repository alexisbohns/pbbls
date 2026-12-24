package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.AcceptInviteResult
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionInvite
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.InvitePreview
import app.pbbls.android.core.data.PeerGlyph
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.model.SharedPhoto
import app.pbbls.android.core.model.SharedPhotoAuthor
import app.pbbls.android.features.connections.AcceptInviteContent
import app.pbbls.android.features.connections.AcceptInviteUiState
import app.pbbls.android.features.connections.ConnectionDetailContent
import app.pbbls.android.features.connections.ConnectionDetailUiState
import app.pbbls.android.features.connections.ConnectionsContent
import app.pbbls.android.features.connections.ConnectionsUiState
import app.pbbls.android.features.connections.InviteContent
import app.pbbls.android.features.connections.InviteUiState
import app.pbbls.android.features.connections.NextPage
import com.android.tools.screenshot.PreviewTest
import java.time.OffsetDateTime

/**
 * Render-to-view previews for the M49 connections surfaces — the SDK-less
 * maintainer reviews these as the `ui-screenshots` CI artifact. Drives the
 * stateless `*Content` layers, never the service-reading screens.
 *
 * Since #849 each one takes its screen's sealed `UiState` rather than a bag of
 * nullables and flags, so a preview now names the case it renders instead of
 * spelling it out as "not loading, did not fail, these rows".
 */
private val sampleGlyph =
    PeerGlyph(
        strokes =
            listOf(
                GlyphStroke(d = "M 40,150 L 100,50 L 160,150", width = 8.0),
                GlyphStroke(d = "M 70,110 L 130,110", width = 8.0),
            ),
        viewBox = "0 0 200 200",
    )

private fun peer(name: String?) = ConnectionPeer(displayName = name, glyph = sampleGlyph)

private val sampleConnections =
    listOf(
        Connection("c1", "2026-07-28T10:00:00+00:00", peer("Lea")),
        Connection("c2", "2026-07-24T18:30:00+00:00", peer("Marc")),
        // A peer who never set a display name falls back to the generic label.
        Connection("c3", "2026-07-20T09:15:00+00:00", ConnectionPeer(displayName = null, glyph = null)),
    )

private val sampleInvite =
    ConnectionInvite(token = "iH8sK2mQ4tZ9pL3vB6nX1cR5wY7dF0gJ2kM", expiresAt = "2026-08-06T10:00:00+00:00")

@PreviewTest
// No `name`: it would land in the render's file name.
@Preview(showBackground = true)
@PreviewLargeFont
@Composable
private fun ConnectionsListPreview() {
    PebblesTheme {
        ConnectionsContent(
            uiState = ConnectionsUiState.Content(sampleConnections),
            onRetry = {},
            onOpenConnection = {},
            onRemoveRequest = {},
            onReport = {},
            onOpenInvite = {},
            onDismiss = {},
        )
    }
}

@PreviewTest
@Preview(name = "Connections · empty", showBackground = true)
@Composable
private fun ConnectionsEmptyPreview() {
    PebblesTheme {
        ConnectionsContent(
            uiState = ConnectionsUiState.Content(emptyList()),
            onRetry = {},
            onOpenConnection = {},
            onRemoveRequest = {},
            onReport = {},
            onOpenInvite = {},
            onDismiss = {},
        )
    }
}

@PreviewTest
@Preview(name = "Connections · list dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ConnectionsListDarkPreview() {
    PebblesTheme {
        ConnectionsContent(
            uiState = ConnectionsUiState.Content(sampleConnections),
            onRetry = {},
            onOpenConnection = {},
            onRemoveRequest = {},
            onReport = {},
            onOpenInvite = {},
            onDismiss = {},
        )
    }
}

@PreviewTest
@Preview(name = "Connections · row menu", showBackground = true)
@Composable
private fun ConnectionsRowMenuPreview() {
    PebblesTheme {
        ConnectionsContent(
            uiState = ConnectionsUiState.Content(sampleConnections),
            onRetry = {},
            onOpenConnection = {},
            onRemoveRequest = {},
            onReport = {},
            onOpenInvite = {},
            onDismiss = {},
            initialMenuFor = "c1",
        )
    }
}

@PreviewTest
@Preview(name = "Invite · link and QR", showBackground = true)
@Composable
private fun InviteLinkPreview() {
    PebblesTheme {
        InviteContent(
            uiState = InviteUiState.Content(sampleInvite),
            onRetry = {},
            onCopy = {},
            onShare = {},
            onRotate = {},
            onDismiss = {},
        )
    }
}

@PreviewTest
@Preview(name = "Accept · valid invite", showBackground = true)
@Composable
private fun AcceptValidPreview() {
    PebblesTheme {
        AcceptInviteContent(
            uiState =
                AcceptInviteUiState.Ready(
                    InvitePreview(status = "valid", inviter = peer("Lea")),
                ),
            onAccept = {},
            onRetry = {},
            onDismiss = {},
            onReport = {},
        )
    }
}

@PreviewTest
@Preview(name = "Accept · valid invite, accepting", showBackground = true)
@Composable
private fun AcceptValidAcceptingPreview() {
    PebblesTheme {
        AcceptInviteContent(
            // Both buttons are disabled while the accept is in flight.
            uiState =
                AcceptInviteUiState.Ready(
                    InvitePreview(status = "valid", inviter = peer("Lea")),
                    isAccepting = true,
                ),
            onAccept = {},
            onRetry = {},
            onDismiss = {},
            onReport = {},
        )
    }
}

@PreviewTest
@Preview(name = "Accept · already connected", showBackground = true)
@Composable
private fun AcceptAlreadyConnectedPreview() {
    PebblesTheme {
        AcceptInviteContent(
            // A repeat accept is a success state, never an error.
            uiState =
                AcceptInviteUiState.Accepted(
                    AcceptInviteResult("c1", alreadyConnected = true, peer = peer("Lea")),
                ),
            onAccept = {},
            onRetry = {},
            onDismiss = {},
            onReport = {},
        )
    }
}

@PreviewTest
@Preview(name = "Accept · unusable invite", showBackground = true)
@Composable
private fun AcceptUnusablePreview() {
    PebblesTheme {
        AcceptInviteContent(
            // Expired, revoked and blocked all render this one dark state.
            uiState = AcceptInviteUiState.Ready(InvitePreview(status = "expired", inviter = null)),
            onAccept = {},
            onRetry = {},
            onDismiss = {},
            onReport = {},
        )
    }
}

private val sampleShared =
    listOf(
        SharedMoment(
            id = "767f209a-b3a8-47e4-8362-6b08750afe32",
            name = "Coffee",
            description = "The first one outside since October.",
            happenedAt = OffsetDateTime.parse("2026-12-20T09:12:00Z"),
            sharedAs = "you",
            photos = listOf(SharedPhoto("p1", "u/p1", SharedPhotoAuthor("Tom"))),
        ),
        SharedMoment(
            id = "c4818cc0-1596-4e86-96d6-5e487b4d84ff",
            description = "No name, just words.",
            happenedAt = OffsetDateTime.parse("2026-12-19T18:00:00Z"),
            sharedAs = "connections",
        ),
        SharedMoment(
            id = "5dabcb08-96a0-4ee0-8ae6-c247aec58ca8",
            name = "No words",
            happenedAt = OffsetDateTime.parse("2026-12-18T07:30:00Z"),
            sharedAs = "public",
        ),
    )

@Composable
private fun ConnectionDetailSample(uiState: ConnectionDetailUiState) {
    PebblesTheme {
        ConnectionDetailContent(
            uiState = uiState,
            onBack = {},
            onRetry = {},
            onRefresh = {},
            onLoadMore = {},
            onReport = {},
            loadPhoto = { null },
        )
    }
}

@PreviewTest
@Preview(showBackground = true)
@PreviewLargeFont
@PreviewFrench
@Composable
private fun ConnectionDetailPreview() =
    ConnectionDetailSample(ConnectionDetailUiState.Content(sampleConnections.first(), sampleShared, NextPage.READY))

@PreviewTest
@Preview(name = "Connection · dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ConnectionDetailDarkPreview() =
    ConnectionDetailSample(ConnectionDetailUiState.Content(sampleConnections.last(), sampleShared, NextPage.FAILED))

@PreviewTest
@Preview(name = "Connection · empty", showBackground = true)
@Composable
private fun ConnectionDetailEmptyPreview() =
    ConnectionDetailSample(ConnectionDetailUiState.Content(sampleConnections.first(), emptyList(), NextPage.NONE))
