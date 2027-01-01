package app.pbbls.android.testing

import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.SharingViewModel

/** A [SharingViewModel] over fakes, for a screen rendered without Hilt. */
fun fakeSharing(
    connections: ConnectionsServicing = FakeConnectionsService(),
    profiles: FakeProfileService = FakeProfileService(),
    reads: FakeMomentReadService = FakeMomentReadService(),
    writes: FakeMomentWriteService = FakeMomentWriteService(),
    audiences: AudienceKnowledge = AudienceKnowledge(),
) = SharingViewModel(connections, profiles, reads, writes, audiences)

fun connection(
    id: String,
    name: String?,
) = Connection(connectionId = id, connectedAt = "2026-10-01T00:00:00Z", peer = ConnectionPeer(displayName = name))
