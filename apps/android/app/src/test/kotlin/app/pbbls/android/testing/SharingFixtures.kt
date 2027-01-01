package app.pbbls.android.testing

import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.PendingShares
import app.pbbls.android.features.path.sharing.SharingViewModel
import app.pbbls.android.features.path.sharing.ShowToOneMoreFactory
import app.pbbls.android.features.path.sharing.ShowToViewModel

/** A [SharingViewModel] over fakes, for a screen rendered without Hilt. */
fun fakeSharing(
    connections: ConnectionsServicing = FakeConnectionsService(),
    profiles: FakeProfileService = FakeProfileService(),
    reads: FakeMomentReadService = FakeMomentReadService(),
    writes: FakeMomentWriteService = FakeMomentWriteService(),
    audiences: AudienceKnowledge = AudienceKnowledge(),
) = SharingViewModel(connections, profiles, reads, writes, audiences)

/** "Show this moment to Tom too?" of the opened moment, over the same. */
fun fakeShowing(
    connections: ConnectionsServicing = FakeConnectionsService(),
    reads: MomentReadServicing = FakeMomentReadService(),
    writes: MomentWriteServicing = FakeMomentWriteService(),
    audiences: AudienceKnowledge = AudienceKnowledge(),
    pendings: PendingShares = PendingShares(),
    pathChanges: PathChanges = PathChanges(),
) = ShowToViewModel(ShowToOneMoreFactory(connections, reads, writes, audiences, pendings, pathChanges), audiences)

fun connection(
    id: String,
    name: String?,
) = Connection(connectionId = id, connectedAt = "2026-10-01T00:00:00Z", peer = ConnectionPeer(displayName = name))
