package app.pbbls.android.testing

import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.people.WhoWasThereViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

fun fakeWhoWasThere(
    reads: FakeMomentReadService = FakeMomentReadService(),
    writes: FakeMomentWriteService = FakeMomentWriteService(),
    refs: FakeReferenceDataService = FakeReferenceDataService(),
    snapshots: FakeCompleteSnapshotStore = FakeCompleteSnapshotStore(),
    karma: KarmaNotificationService = KarmaNotificationService(CoroutineScope(SupervisorJob())),
    achievements: FakeAchievementsService = FakeAchievementsService(),
    peopleWrites: PeopleWrites = PeopleWrites(),
    connections: FakeConnectionsService = FakeConnectionsService(),
    declines: FakeLinkDeclines = FakeLinkDeclines(),
) = WhoWasThereViewModel(
    reads = reads,
    writes = writes,
    refs = refs,
    snapshots = snapshots,
    supabase = FakeSupabaseService(session = testSession("user-1")),
    karma = karma,
    achievements = achievements,
    haptics = HapticsPreference(inMemorySettings()),
    peopleWrites = peopleWrites,
    connections = connections,
    declines = declines,
)
