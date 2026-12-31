package app.pbbls.android.features.path

import androidx.lifecycle.ViewModelStore
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDeleteChoice
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

/** The moment read page's load, resume-refresh and delete contract (#849, #852, #1048). */
class PebbleDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private fun machines() = FakeVoiceMachineFactory(mainDispatcherRule.dispatcher, folder.root)

    /** Never reached from a ViewModel test: the ratio probe belongs to the card. */
    private fun snapAspect(): SnapAspectCache {
        val scope = CoroutineScope(SupervisorJob())
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return SnapAspectCache(
            urls = SnapURLCache(provider, scope, nowMillis = { 0L }),
            scope = scope,
            decoder = SnapBoundsDecoder { null },
        )
    }

    @Test
    fun `loads the moment`() =
        runTest {
            val moment = UiFixtures.momentDetail()
            val service = FakeMomentReadService(moments = mapOf("moment-1" to moment))
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )

            viewModel.start("moment-1")
            assertEquals(PebbleDetailUiState.Loading, viewModel.uiState.value)
            advanceUntilIdle()

            assertEquals(moment, (viewModel.uiState.value as PebbleDetailUiState.Content).detail)
        }

    /** A photo-only capture with no pebble yet is a moment the page must open (D3). */
    @Test
    fun `loads a moment without a pebble or a name`() =
        runTest {
            val bare = UiFixtures.momentDetail(pebble = null, name = null)
            val service = FakeMomentReadService(moments = mapOf("moment-1" to bare))
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )

            viewModel.start("moment-1")
            advanceUntilIdle()

            val detail = (viewModel.uiState.value as PebbleDetailUiState.Content).detail
            assertNull(detail.pebble)
            assertNull(detail.name)
        }

    @Test
    fun `a failed load is the error state and retry recovers`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail()))
            service.failNext = IOException("offline")
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )

            viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(PebbleDetailUiState.Error, viewModel.uiState.value)

            viewModel.retry()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value is PebbleDetailUiState.Content)
        }

    @Test
    fun `after a sharing without an answer the page says nothing until the moment is read, and a save then still counts`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail()))
            val changes = PathChanges()
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    changes,
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            viewModel.start("moment-1")
            advanceUntilIdle()

            service.failMoment = IOException("offline")
            viewModel.onAudienceUnknown()
            assertEquals(PebbleDetailUiState.Loading, viewModel.uiState.value)
            advanceUntilIdle()
            assertEquals(PebbleDetailUiState.Error, viewModel.uiState.value)

            // The sheet is still up over the page, and its next save lands.
            val public = MomentSharing.of(MomentAudience.PUBLIC)
            service.failMoment = null
            service.moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = public))
            viewModel.onAudienceSaved()
            advanceUntilIdle()
            assertEquals(public, (viewModel.uiState.value as PebbleDetailUiState.Content).detail.sharing)
        }

    /** Rotation, as far as a JVM test carries it: re-running `start` with the same id does not refetch. */
    @Test
    fun `starting with the same id does not refetch`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail()))
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )

            viewModel.start("moment-1")
            advanceUntilIdle()
            viewModel.start("moment-1")
            advanceUntilIdle()

            assertEquals(1, service.loadedMomentIds.size)
        }

    /**
     * Edit moment and Edit pebble are separate entries with no callback back
     * into this instance (#852) — an edit saved there has to be picked up on resume.
     */
    @Test
    fun `resuming after the first time refetches the same moment`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "A walk")))
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            viewModel.start("moment-1")
            advanceUntilIdle()

            // First resume: `start` already loaded, so this is a no-op.
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(1, service.loadedMomentIds.size)

            service.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "A longer walk"))
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(listOf("moment-1", "moment-1"), service.loadedMomentIds)
            assertEquals(
                "A longer walk",
                (viewModel.uiState.value as PebbleDetailUiState.Content).detail.name,
            )
        }

    @Test
    fun `opening a different moment loads it`() =
        runTest {
            val service =
                FakeMomentReadService(
                    moments =
                        mapOf(
                            "moment-1" to UiFixtures.momentDetail(id = "moment-1"),
                            "moment-2" to UiFixtures.momentDetail(id = "moment-2", name = "Another"),
                        ),
                )
            val viewModel =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            viewModel.start("moment-1")
            advanceUntilIdle()

            viewModel.start("moment-2")
            advanceUntilIdle()

            assertEquals(listOf("moment-1", "moment-2"), service.loadedMomentIds)
        }

    // MARK: - Completion (pebble card spec §Completion)

    private val PebbleDetailViewModel.completing: Boolean
        get() = (uiState.value as PebbleDetailUiState.Content).completing

    /** A bare moment `m1` loaded and resumed once (the first resume is skipped), its pebble then saved. */
    private fun TestScope.bareThenCompleted(service: FakeMomentReadService): PebbleDetailViewModel {
        val vm =
            PebbleDetailViewModel(
                service,
                FakeMomentWriteService(),
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                snapAspect(),
                machines(),
                HapticsPreference(inMemorySettings()),
                PathChanges(),
                PathSeeds(),
                FakeReferenceDataService(),
                mainDispatcherRule.dispatcher,
            )
        vm.start("m1")
        advanceUntilIdle()
        vm.onResumed()
        advanceUntilIdle()
        service.moments = mapOf("m1" to UiFixtures.momentDetail(id = "m1"))
        return vm
    }

    private fun bareService() = FakeMomentReadService(moments = mapOf("m1" to UiFixtures.momentDetail(id = "m1", pebble = null)))

    /** Complete is its own entry: the resume refresh is what finds the new pebble, and publishes it completing. */
    @Test
    fun `a resume that finds a pebble on a bare moment publishes it completing`() =
        runTest {
            val vm = bareThenCompleted(bareService())
            assertFalse(vm.completing)

            vm.onResumed()
            advanceUntilIdle()

            val content = vm.uiState.value as PebbleDetailUiState.Content
            assertTrue(content.completing)
            assertEquals("pebble-1", content.detail.pebble?.id)
        }

    /** Rotation mid-print, a menu opened and closed: the completion waits for the screen. */
    @Test
    fun `a completion holds through a later refresh until it is shown`() =
        runTest {
            val vm = bareThenCompleted(bareService())
            vm.onResumed()
            advanceUntilIdle()

            vm.onResumed()
            advanceUntilIdle()
            assertTrue(vm.completing)

            vm.onCompletionShown()
            assertFalse(vm.completing)
        }

    @Test
    fun `a second resume after a shown completion is no completion`() =
        runTest {
            val vm = bareThenCompleted(bareService())
            vm.onResumed()
            advanceUntilIdle()
            vm.onCompletionShown()

            vm.onResumed()
            advanceUntilIdle()

            assertFalse(vm.completing)
        }

    @Test
    fun `a failed refresh of a bare moment is no completion`() =
        runTest {
            val service = bareService()
            val vm = bareThenCompleted(service)
            service.failNext = IOException("offline")

            vm.onResumed()
            advanceUntilIdle()

            val content = vm.uiState.value as PebbleDetailUiState.Content
            assertFalse(content.completing)
            assertNull(content.detail.pebble)
        }

    @Test
    fun `a pebble that was already there is no completion`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("m1" to UiFixtures.momentDetail(id = "m1")))
            val vm =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            val effects = recordEffects(vm.effects)
            vm.start("m1")
            advanceUntilIdle()
            vm.onResumed()
            advanceUntilIdle()
            vm.onResumed()
            advanceUntilIdle()

            assertFalse(vm.completing)
            assertTrue(effects.values.isEmpty())
            effects.stop()
        }

    /** `start` with another id loads it in place: a pebble there is not a completion. */
    @Test
    fun `opening a pebble after a bare moment is no completion`() =
        runTest {
            val service =
                FakeMomentReadService(
                    moments =
                        mapOf(
                            "m1" to UiFixtures.momentDetail(id = "m1", pebble = null),
                            "m2" to UiFixtures.momentDetail(id = "m2"),
                        ),
                )
            val vm =
                PebbleDetailViewModel(
                    service,
                    FakeMomentWriteService(),
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            vm.start("m1")
            advanceUntilIdle()
            vm.start("m2")
            advanceUntilIdle()

            assertFalse(vm.completing)
        }

    // MARK: - Delete (R7, R8)

    @Test
    fun `deleting the moment from the read page closes it`() =
        runTest {
            val read = FakeMomentReadService(moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1")))
            val write = FakeMomentWriteService()
            val vm =
                PebbleDetailViewModel(
                    read,
                    write,
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            val effects = recordEffects(vm.effects)
            vm.start("m-1")
            advanceUntilIdle()

            vm.requestDelete()
            assertTrue(vm.pendingDelete.value)
            vm.confirmDelete(MomentDeleteChoice.MOMENT)
            advanceUntilIdle()

            assertEquals(listOf("m-1"), write.deletedMoments)
            assertFalse(vm.pendingDelete.value)
            assertEquals(listOf(PebbleDetailEffect.MomentDeleted), effects.values)
            effects.stop()
        }

    @Test
    fun `deleting only the pebble reloads the page as a bare moment`() =
        runTest {
            val read = FakeMomentReadService(moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1")))
            val write = FakeMomentWriteService()
            val vm =
                PebbleDetailViewModel(
                    read,
                    write,
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            val effects = recordEffects(vm.effects)
            vm.start("m-1")
            advanceUntilIdle()

            read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null))
            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.PEBBLE_ONLY)
            advanceUntilIdle()

            assertEquals(listOf("pebble-1"), write.deletedPebbles)
            assertTrue(write.deletedMoments.isEmpty())
            assertNull((vm.uiState.value as PebbleDetailUiState.Content).detail.pebble)
            assertTrue(effects.values.isEmpty())
            effects.stop()
        }

    private fun TestScope.deleteRig(changes: PathChanges): PebbleDetailViewModel {
        val read = readForDelete
        read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1"))
        val vm =
            PebbleDetailViewModel(
                read,
                writeForDelete,
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                snapAspect(),
                machines(),
                HapticsPreference(inMemorySettings()),
                changes,
                PathSeeds(),
                FakeReferenceDataService(),
                mainDispatcherRule.dispatcher,
            )
        vm.start("m-1")
        advanceUntilIdle()
        read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null))
        return vm
    }

    private val writeForDelete = FakeMomentWriteService()
    private val readForDelete = FakeMomentReadService()

    /** The pebble is gone on the server, but the page shows it until the reload: nothing of it may be opened. */
    @Test
    fun `a pebble delete stays in flight until the reload lands`() = inFlightUntilTheReload()

    @Test
    fun `a pebble delete stays in flight until the reload fails`() =
        inFlightUntilTheReload { readForDelete.failNext = IOException("offline") }

    /** A resume during the wait starts the reload over: the delete waits for the one that answers. */
    @Test
    fun `a reload started over keeps the delete in flight`() =
        inFlightUntilTheReload { vm ->
            vm.onResumed()
            vm.onResumed()
            runCurrent()
            assertTrue(vm.isDeleting.value)
        }

    private fun inFlightUntilTheReload(whileParked: TestScope.(PebbleDetailViewModel) -> Unit = {}) =
        runTest {
            val vm = deleteRig(PathChanges())
            val gate = CompletableDeferred<Unit>()
            readForDelete.momentGate = gate

            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.PEBBLE_ONLY)
            advanceUntilIdle()
            assertTrue("live over a pebble that is gone", vm.isDeleting.value)
            whileParked(vm)

            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(vm.isDeleting.value)
        }

    @Test
    fun `deleting only the pebble tells the path`() =
        runTest {
            val changes = PathChanges()
            val seen = heard(changes)
            val vm = deleteRig(changes)

            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.PEBBLE_ONLY)
            advanceUntilIdle()

            assertEquals(listOf<PathChange>(PathChange.PebbleDeleted("m-1")), seen)
        }

    @Test
    fun `deleting the whole moment tells the path`() =
        runTest {
            val changes = PathChanges()
            val seen = heard(changes)
            val vm = deleteRig(changes)

            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.MOMENT)
            advanceUntilIdle()

            assertEquals(listOf<PathChange>(PathChange.MomentDeleted("m-1")), seen)
        }

    @Test
    fun `a pebble delete that failed tells the path nothing`() =
        runTest {
            val changes = PathChanges()
            val seen = heard(changes)
            val vm = deleteRig(changes)
            writeForDelete.failNext = IOException("offline")

            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.PEBBLE_ONLY)
            advanceUntilIdle()

            assertTrue(seen.isEmpty())
        }

    @Test
    fun `a delete is in flight from the choice until the server answers`() =
        runTest {
            val vm = deleteRig(PathChanges())
            writeForDelete.failNext = IOException("offline")
            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.MOMENT)
            assertTrue(vm.isDeleting.value)

            advanceUntilIdle()

            assertFalse(vm.isDeleting.value)
        }

    /** R15: a failed delete keeps the page and says "Couldn't delete". */
    @Test
    fun `a failed delete keeps the page and reports`() =
        runTest {
            val read = FakeMomentReadService(moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1")))
            val write = FakeMomentWriteService()
            val vm =
                PebbleDetailViewModel(
                    read,
                    write,
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            val effects = recordEffects(vm.effects)
            vm.start("m-1")
            advanceUntilIdle()

            write.failNext = IOException("offline")
            vm.requestDelete()
            vm.confirmDelete(MomentDeleteChoice.MOMENT)
            advanceUntilIdle()

            assertTrue(vm.didDeleteFail.value)
            assertTrue(vm.uiState.value is PebbleDetailUiState.Content)
            assertTrue(effects.values.isEmpty())

            vm.dismissDeleteError()
            assertFalse(vm.didDeleteFail.value)
            effects.stop()
        }

    @Test
    fun `cancelling a delete writes nothing`() =
        runTest {
            val read = FakeMomentReadService(moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1")))
            val write = FakeMomentWriteService()
            val vm =
                PebbleDetailViewModel(
                    read,
                    write,
                    FakeCompleteSnapshotStore(),
                    FakeSupabaseService(session = testSession("user-1")),
                    snapAspect(),
                    machines(),
                    HapticsPreference(inMemorySettings()),
                    PathChanges(),
                    PathSeeds(),
                    FakeReferenceDataService(),
                    mainDispatcherRule.dispatcher,
                )
            vm.start("m-1")
            advanceUntilIdle()

            vm.requestDelete()
            vm.cancelDelete()
            advanceUntilIdle()

            assertFalse(vm.pendingDelete.value)
            assertTrue(write.deletedMoments.isEmpty())
            assertTrue(write.deletedPebbles.isEmpty())
        }

    // ---- D14: a bare moment with Complete answers kept on the device says "You started this" ----

    private fun draftSnapshots(
        momentId: String,
        owner: String = "user-1",
        answers: SentenceDraft = SentenceDraft(intensity = 2, positiveness = 1),
    ) = FakeCompleteSnapshotStore().also { it.save(momentId, owner, CompleteSnapshot.from(answers)) }

    private fun detailViewModel(
        service: FakeMomentReadService,
        snapshots: FakeCompleteSnapshotStore,
        audiences: AudienceKnowledge = AudienceKnowledge(),
    ) = PebbleDetailViewModel(
        service,
        FakeMomentWriteService(),
        snapshots,
        FakeSupabaseService(session = testSession("user-1")),
        snapAspect(),
        machines(),
        HapticsPreference(inMemorySettings()),
        PathChanges(),
        PathSeeds(),
        FakeReferenceDataService(),
        mainDispatcherRule.dispatcher,
        audiences = audiences,
    )

    @Test
    fun `a bare moment with a kept draft has one, and one without does not`() =
        runTest {
            val bare = UiFixtures.momentDetail(pebble = null)
            val service = FakeMomentReadService(moments = mapOf("moment-1" to bare))

            val drafted = detailViewModel(service, draftSnapshots("moment-1"))
            drafted.start("moment-1")
            advanceUntilIdle()
            assertTrue((drafted.uiState.value as PebbleDetailUiState.Content).hasDraft)

            val plain = detailViewModel(service, FakeCompleteSnapshotStore())
            plain.start("moment-1")
            advanceUntilIdle()
            assertFalse((plain.uiState.value as PebbleDetailUiState.Content).hasDraft)
        }

    @Test
    fun `a snapshot with nothing in it is not a draft, and another account's is not mine`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null)))

            val empty = detailViewModel(service, draftSnapshots("moment-1", answers = SentenceDraft()))
            empty.start("moment-1")
            advanceUntilIdle()
            assertFalse((empty.uiState.value as PebbleDetailUiState.Content).hasDraft)

            val foreign = detailViewModel(service, draftSnapshots("moment-1", owner = "user-2"))
            foreign.start("moment-1")
            advanceUntilIdle()
            assertFalse((foreign.uiState.value as PebbleDetailUiState.Content).hasDraft)
        }

    @Test
    fun `a moment with a pebble has no draft whatever is kept`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail()))
            val vm = detailViewModel(service, draftSnapshots("moment-1"))
            vm.start("moment-1")
            advanceUntilIdle()
            assertFalse((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)
        }

    /** They would come back as "You started this" once the pebble alone is deleted. */
    @Test
    fun `the answers go once the moment is read with its pebble, the people not yet written stay`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail()))
            val people = listOf("s-tom")
            for ((answers, left) in listOf(
                SentenceDraft(intensity = 2, positiveness = 1) to null,
                SentenceDraft(intensity = 2, pendingSoulIds = people) to CompleteSnapshot(soulIds = people),
            )) {
                val snapshots = draftSnapshots("moment-1", answers = answers)
                detailViewModel(service, snapshots).start("moment-1")
                advanceUntilIdle()
                assertEquals(left, snapshots.stored["moment-1"]?.second)
            }
        }

    @Test
    fun `the draft is read again on resume, once the flow has kept or dropped its answers`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null)))
            val snapshots = FakeCompleteSnapshotStore()
            val vm = detailViewModel(service, snapshots)
            vm.start("moment-1")
            vm.onResumed()
            advanceUntilIdle()
            assertFalse((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)

            // ✕ from Complete keeps the answers; the page comes back to the foreground.
            snapshots.save("moment-1", "user-1", CompleteSnapshot.from(SentenceDraft(intensity = 2, positiveness = 1)))
            vm.onResumed()
            advanceUntilIdle()
            assertTrue((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)

            snapshots.clear("moment-1")
            vm.onResumed()
            advanceUntilIdle()
            assertFalse((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)
        }

    @Test
    fun `a resume updates the draft from the device even when the load fails`() =
        runTest {
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null)))
            val snapshots = FakeCompleteSnapshotStore()
            val vm = detailViewModel(service, snapshots)
            vm.start("moment-1")
            vm.onResumed()
            advanceUntilIdle()
            assertFalse((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)

            snapshots.save("moment-1", "user-1", CompleteSnapshot.from(SentenceDraft(intensity = 2, positiveness = 1)))
            service.failNext = IOException("offline")
            vm.onResumed()

            // Before the network answers, and after it has failed: the kicker is already right.
            assertTrue((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)
            advanceUntilIdle()
            assertTrue((vm.uiState.value as PebbleDetailUiState.Content).hasDraft)
        }

    // ---- The voice (#1729) ----

    private val note = VoiceNote(id = "voice-1", storagePath = "user-1/voice-1/voice.m4a", durationMs = 12_000)
    private val withVoice get() = UiFixtures.momentDetail(voice = note)

    private class VoiceRig(
        val viewModel: PebbleDetailViewModel,
        val machines: FakeVoiceMachineFactory,
        val service: FakeMomentReadService,
    ) {
        val player get() = viewModel.player
        val state get() = player.state.value
    }

    /** A playing voice has a ticker that never ends: the player is let go of before `runTest` waits for idle. */
    private fun voiceTest(block: suspend TestScope.(VoiceRig) -> Unit) =
        runTest {
            val rig = voiceRig()
            try {
                block(rig)
            } finally {
                rig.player.release()
            }
        }

    private fun TestScope.voiceRig(moment: MomentDetail = withVoice): VoiceRig {
        val factory = machines()
        val service = FakeMomentReadService(moments = mapOf("moment-1" to moment))
        val viewModel =
            PebbleDetailViewModel(
                service,
                FakeMomentWriteService(),
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                snapAspect(),
                factory,
                HapticsPreference(inMemorySettings()),
                PathChanges(),
                PathSeeds(),
                FakeReferenceDataService(),
                mainDispatcherRule.dispatcher,
            )
        viewModel.start("moment-1")
        advanceUntilIdle()
        return VoiceRig(viewModel, factory, service)
    }

    /** What the system calls when the screen is gone for good. */
    private fun clear(viewModel: PebbleDetailViewModel) {
        val store = ViewModelStore()
        store.put("detail", viewModel)
        store.clear()
    }

    @Test
    fun `nothing is signed, fetched or opened before the first play`() =
        voiceTest { rig ->
            advanceTimeBy(5.seconds)

            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(
                rig.machines.fetcher.urls
                    .isEmpty(),
            )
            assertTrue(
                rig.machines.engines.files
                    .isEmpty(),
            )
        }

    @Test
    fun `the first play loads the stored voice, then plays it`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)

            assertEquals(1, rig.machines.fetcher.urls.size)
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(1, rig.machines.engines.last.playCalls)
        }

    @Test
    fun `offline the voice reads unavailable, and play tries again`() =
        voiceTest { rig ->
            rig.machines.fetcher.results
                .add(IOException("offline"))
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            assertEquals(VoicePlayerState.Unavailable, rig.state)

            rig.player.play()
            advanceTimeBy(1.seconds)
            assertEquals(2, rig.machines.fetcher.urls.size)
            assertEquals(VoicePlayerState.Playing, rig.state)
        }

    @Test
    fun `a stop during the load, then play, loads again`() =
        voiceTest { rig ->
            rig.machines.fetcher.gate = CompletableDeferred()
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            assertEquals(VoicePlayerState.Loading, rig.state)

            rig.viewModel.stopVoice()
            assertEquals(VoicePlayerState.Idle, rig.state)
            rig.machines.fetcher.gate = null
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(2, rig.machines.fetcher.urls.size)
        }

    @Test
    fun `stopping silences the voice and keeps it ready`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            rig.viewModel.stopVoice()
            assertEquals(VoicePlayerState.Ready, rig.state)
            assertFalse(rig.machines.engines.last.isPlaying)
            // The copy it has is played again, not fetched again.
            rig.player.play()
            advanceTimeBy(1.seconds)
            assertEquals(1, rig.machines.fetcher.urls.size)
        }

    @Test
    fun `asking to delete silences the voice`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            rig.viewModel.requestDelete()
            assertEquals(VoicePlayerState.Ready, rig.state)
            assertTrue(rig.viewModel.pendingDelete.value)
        }

    @Test
    fun `a refresh with the same voice leaves it playing`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)

            rig.service.moments = mapOf("moment-1" to withVoice.copy(name = "Renamed"))
            rig.viewModel.onResumed()
            rig.viewModel.onResumed()
            advanceTimeBy(1.seconds)

            assertEquals("Renamed", (rig.viewModel.uiState.value as PebbleDetailUiState.Content).detail.name)
            assertEquals(VoicePlayerState.Playing, rig.state)
        }

    @Test
    fun `a refresh that brings another voice, or none, silences the old one`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            val first = rig.machines.engines.last

            rig.service.moments = mapOf("moment-1" to UiFixtures.momentDetail(voice = note.copy(id = "voice-2")))
            rig.viewModel.onResumed()
            rig.viewModel.onResumed()
            advanceTimeBy(1.seconds)
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(first.isReleased)

            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            assertEquals("the new voice is fetched, not the old copy", 2, rig.machines.fetcher.urls.size)
            assertEquals(VoicePlayerState.Playing, rig.state)

            rig.service.moments = mapOf("moment-1" to UiFixtures.momentDetail(voice = null))
            rig.viewModel.onResumed()
            advanceTimeBy(1.seconds)
            assertEquals(VoicePlayerState.Idle, rig.state)
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            assertEquals("a moment with no voice has nothing to play", VoicePlayerState.Idle, rig.state)
        }

    @Test
    fun `another moment in the same pane silences the voice`() =
        voiceTest { rig ->
            rig.service.moments = rig.service.moments + ("moment-2" to UiFixtures.momentDetail(id = "moment-2"))
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)

            rig.viewModel.start("moment-2")
            assertEquals(VoicePlayerState.Idle, rig.state)
            advanceUntilIdle()
            assertEquals(VoicePlayerState.Idle, rig.state)
        }

    @Test
    fun `leaving for good lets go of the voice`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            val engine = rig.machines.engines.last

            clear(rig.viewModel)
            assertTrue(engine.isReleased)
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(
                "the copy it downloaded is gone",
                rig.machines.fetcher.files
                    .none { it.exists() },
            )
        }

    // ---- Change card (moment objects stack 2, Task 7) ----

    private class CardRig(
        private val scope: TestScope,
        val viewModel: PebbleDetailViewModel,
        val read: FakeMomentReadService,
        val write: FakeMomentWriteService,
        val changes: PathChanges,
        val people: PeopleWrites,
    ) {
        /** The picker as the sheet sees it: the ViewModel's collector has run what is ready. */
        val choice: CardChoiceState?
            get() {
                scope.runCurrent()
                return viewModel.cardChoice.value
            }
    }

    private fun TestScope.cardRig(
        moment: MomentDetail = UiFixtures.momentDetail(description = "Rain."),
        snapAspect: SnapAspectCache = snapAspect(),
        changes: PathChanges = PathChanges(),
    ): CardRig {
        val read = FakeMomentReadService(moments = mapOf("moment-1" to moment))
        val write = FakeMomentWriteService()
        val people = PeopleWrites()
        val viewModel =
            PebbleDetailViewModel(
                read,
                write,
                FakeCompleteSnapshotStore(),
                FakeSupabaseService(session = testSession("user-1")),
                snapAspect,
                machines(),
                HapticsPreference(inMemorySettings()),
                changes,
                PathSeeds(),
                FakeReferenceDataService(),
                mainDispatcherRule.dispatcher,
                people,
            )
        viewModel.start("moment-1")
        advanceUntilIdle()
        return CardRig(this, viewModel, read, write, changes, people)
    }

    private fun withSkin(skin: String?) =
        UiFixtures.momentDetail(description = "Rain.", pebble = UiFixtures.momentPebble().copy(skin = skin))

    @Test
    fun `change card opens on what the page draws`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)

            val choice = rig.choice!!
            assertEquals(MomentObjects.TELEGRAM.slug, choice.drawn)
            assertEquals(MomentObjects.TELEGRAM.slug, choice.selection)
            assertEquals(listOf(MomentObjects.TAG.slug, MomentObjects.TELEGRAM.slug, MomentObjects.CLASSIC.slug), choice.options)
            assertEquals("moment-1", choice.momentId)
        }

    @Test
    fun `a stored model opens on itself`() =
        runTest {
            val rig = cardRig(withSkin(MomentObjects.TAG.slug))
            rig.viewModel.openCardChoice(null)

            assertEquals(MomentObjects.TAG.slug, rig.choice!!.drawn)
            assertEquals(MomentObjects.TAG.slug, rig.choice!!.selection)
        }

    @Test
    fun `a bare moment has no card to change`() =
        runTest {
            val rig = cardRig(UiFixtures.momentDetail(pebble = null))
            rig.viewModel.openCardChoice(null)

            assertNull(rig.choice)
        }

    @Test
    fun `opening the card silences the voice`() =
        voiceTest { rig ->
            rig.viewModel.playVoice()
            advanceTimeBy(1.seconds)
            rig.viewModel.openCardChoice(null)

            assertEquals(VoicePlayerState.Ready, rig.state)
        }

    @Test
    fun `keeping the drawn model saves nothing and closes`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val reads = rig.read.loadedMomentIds.size

            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertTrue(rig.write.completed.isEmpty())
            assertNull(rig.choice)
            assertEquals(reads, rig.read.loadedMomentIds.size)
        }

    @Test
    fun `the page keeps the seed the path handed it, for its own moment`() =
        runTest {
            val seeds = PathSeeds()
            val pressed = UiFixtures.pathMoment(id = "moment-1")
            seeds.put(pressed)
            val vm = detailViewModel(seeds)

            // Asked before start (the first frame), again after, and after a recreation: the same moment, taken once.
            assertEquals(pressed, vm.seedFor("moment-1"))
            vm.start("moment-1")
            advanceUntilIdle()
            assertEquals(pressed, vm.seedFor("moment-1"))
            assertNull(seeds.take("moment-1"))
            assertNull("another moment has none", vm.seedFor("moment-2"))
        }

    @Test
    fun `a press of the moment already open leaves no seed for a later page`() =
        runTest {
            val seeds = PathSeeds()
            val vm = detailViewModel(seeds)
            vm.seedFor("moment-1")

            // Two panes: the Path presses the moment the page is open on.
            seeds.put(UiFixtures.pathMoment(id = "moment-1"))

            assertNull(seeds.take("moment-1"))
        }

    @Test
    fun `a page opened without a press has no seed`() =
        runTest {
            assertNull(detailViewModel(PathSeeds()).seedFor("moment-1"))
        }

    private fun TestScope.detailViewModel(seeds: PathSeeds) =
        PebbleDetailViewModel(
            FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail())),
            FakeMomentWriteService(),
            FakeCompleteSnapshotStore(),
            FakeSupabaseService(session = testSession("user-1")),
            snapAspect(),
            machines(),
            HapticsPreference(inMemorySettings()),
            PathChanges(),
            seeds,
            FakeReferenceDataService(),
            mainDispatcherRule.dispatcher,
        )

    @Test
    fun `a change sends moment_id and skin, then reloads in place`() =
        runTest {
            val rig = cardRig()
            val seen = mutableListOf<PebbleDetailUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { rig.viewModel.uiState.toList(seen) }
            rig.viewModel.openCardChoice(null)
            val reads = rig.read.loadedMomentIds.size

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertEquals(listOf(PebbleCompletePayload.skinOnly("moment-1", MomentObjects.CLASSIC.slug)), rig.write.completed)
            assertNull(rig.choice)
            assertEquals(reads + 1, rig.read.loadedMomentIds.size)
            assertTrue("the page never went back to Loading", seen.drop(1).none { it is PebbleDetailUiState.Loading })
            assertTrue(rig.viewModel.uiState.value is PebbleDetailUiState.Content)
        }

    /** What the Path hears, collected from the shared instance as a live Path does. */
    private fun TestScope.heard(changes: PathChanges): List<PathChange> {
        val seen = mutableListOf<PathChange>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { changes.changes.toList(seen) }
        return seen
    }

    @Test
    fun `a saved card is told to the path with the stored slug`() =
        runTest {
            val rig = cardRig()
            val seen = heard(rig.changes)
            rig.viewModel.openCardChoice(null)

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertEquals(listOf<PathChange>(PathChange.Skin("moment-1", MomentObjects.CLASSIC.slug)), seen)
        }

    @Test
    fun `keeping the drawn card tells the path nothing`() =
        runTest {
            val rig = cardRig()
            val seen = heard(rig.changes)
            rig.viewModel.openCardChoice(null)

            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertTrue(seen.isEmpty())
        }

    @Test
    fun `a card save that failed tells the path nothing`() =
        runTest {
            val rig = cardRig()
            val seen = heard(rig.changes)
            rig.viewModel.openCardChoice(null)
            rig.write.failNext = IOException("offline")

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertTrue(seen.isEmpty())
        }

    @Test
    fun `the arrow row steps the selection`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)

            rig.viewModel.stepCard(-1)
            assertEquals(MomentObjects.TAG.slug, rig.choice!!.selection)
            rig.viewModel.stepCard(5)
            assertEquals(MomentObjects.CLASSIC.slug, rig.choice!!.selection)
        }

    @Test
    fun `a failed change keeps the sheet, and closing it reloads what may have landed`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val reads = rig.read.loadedMomentIds.size

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.write.failOnComplete = IOException("offline")
            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertEquals(CardChoicePhase.FAILED, rig.choice!!.phase)
            assertEquals(MomentObjects.CLASSIC.slug, rig.choice!!.selection)
            assertEquals(reads, rig.read.loadedMomentIds.size)

            // A lost answer may be a write that landed: the page below must not stay on the old skin.
            rig.viewModel.closeCardChoice()
            advanceUntilIdle()
            assertNull(rig.choice)
            assertEquals(reads + 1, rig.read.loadedMomentIds.size)
        }

    // The model writes after a lost save even when the selection is what was drawn: the page must reload then too.
    @Test
    fun `going back to the drawn model after a lost save writes it and reloads`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val reads = rig.read.loadedMomentIds.size

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.write.failOnComplete = IOException("offline")
            rig.viewModel.confirmCard()
            advanceUntilIdle()
            rig.viewModel.selectCard(MomentObjects.TELEGRAM.slug)
            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertEquals(listOf(PebbleCompletePayload.skinOnly("moment-1", MomentObjects.TELEGRAM.slug)), rig.write.completed)
            assertNull(rig.choice)
            assertEquals(reads + 1, rig.read.loadedMomentIds.size)
        }

    @Test
    fun `the sheet stays while the change saves`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val gate = CompletableDeferred<Unit>()
            rig.write.gate = gate

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.viewModel.confirmCard()
            runCurrent()
            assertEquals(CardChoicePhase.SAVING, rig.choice!!.phase)

            rig.viewModel.closeCardChoice()
            assertEquals(CardChoicePhase.SAVING, rig.choice!!.phase)

            gate.complete(Unit)
            advanceUntilIdle()
            assertNull(rig.choice)
            assertEquals(1, rig.write.completed.size)
        }

    @Test
    fun `Looks good twice writes once`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val gate = CompletableDeferred<Unit>()
            rig.write.gate = gate

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.viewModel.confirmCard()
            rig.viewModel.confirmCard()
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, rig.write.completed.size)
        }

    @Test
    fun `a refused change closes without a reload`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val reads = rig.read.loadedMomentIds.size

            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            rig.viewModel.confirmCard()
            advanceUntilIdle()
            assertEquals(CardChoicePhase.FAILED, rig.choice!!.phase)
            rig.viewModel.closeCardChoice()
            advanceUntilIdle()

            assertNull(rig.choice)
            assertEquals(reads, rig.read.loadedMomentIds.size)
        }

    // ---- A change that the page could not confirm by reading ----

    @Test
    fun `a card saved, then a reload that fails, stays the one the page draws`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.read.failNext = IOException("offline")
            rig.viewModel.confirmCard()
            advanceUntilIdle()
            assertEquals(
                MomentObjects.CLASSIC.slug,
                (rig.viewModel.uiState.value as PebbleDetailUiState.Content).detail.pebble!!.skin,
            )

            rig.viewModel.openCardChoice(null)
            assertEquals(MomentObjects.CLASSIC.slug, rig.choice!!.drawn)
        }

    @Test
    fun `a lost answer, the sheet closed and the reload failed, reopens not knowing what is stored`() =
        runTest {
            val rig = cardRig(withSkin(MomentObjects.TAG.slug))
            rig.viewModel.openCardChoice(null)
            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.write.failOnComplete = IOException("offline")
            rig.viewModel.confirmCard()
            advanceUntilIdle()
            rig.read.failNext = IOException("offline")
            rig.viewModel.closeCardChoice()
            advanceUntilIdle()

            rig.viewModel.openCardChoice(null)
            assertTrue(rig.choice!!.storedUnknown)
            rig.viewModel.confirmCard()
            advanceUntilIdle()

            assertEquals(listOf(PebbleCompletePayload.skinOnly("moment-1", MomentObjects.TAG.slug)), rig.write.completed)
        }

    // ---- An open picker follows a re-read ----

    /** The page came back to the foreground: a second resume reloads (the first is skipped). */
    private fun CardRig.reread(moment: MomentDetail?) {
        moment?.let { read.moments = mapOf("moment-1" to it) }
        viewModel.onResumed()
        viewModel.onResumed()
    }

    @Test
    fun `another device's skin moves a selection nobody touched`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            assertEquals(MomentObjects.TELEGRAM.slug, rig.choice!!.selection)

            rig.reread(withSkin(MomentObjects.TAG.slug))
            advanceUntilIdle()

            assertEquals(MomentObjects.TAG.slug, rig.choice!!.drawn)
            assertEquals(MomentObjects.TAG.slug, rig.choice!!.selection)
        }

    @Test
    fun `another device's skin does not move a touched selection`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)

            rig.reread(withSkin(MomentObjects.TAG.slug))
            advanceUntilIdle()

            assertEquals(MomentObjects.TAG.slug, rig.choice!!.drawn)
            assertEquals(MomentObjects.CLASSIC.slug, rig.choice!!.selection)
        }

    @Test
    fun `the pebble gone closes the picker`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)

            rig.reread(UiFixtures.momentDetail(pebble = null))
            advanceUntilIdle()

            assertNull(rig.choice)
        }

    @Test
    fun `the pebble gone does not close a picker that is saving`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.openCardChoice(null)
            val gate = CompletableDeferred<Unit>()
            rig.write.gate = gate
            rig.viewModel.selectCard(MomentObjects.CLASSIC.slug)
            rig.viewModel.confirmCard()
            runCurrent()

            rig.reread(UiFixtures.momentDetail(pebble = null))
            runCurrent()

            assertEquals(CardChoicePhase.SAVING, rig.choice!!.phase)
            gate.complete(Unit)
            advanceUntilIdle()
        }

    // ---- The photo's shape settles after the sheet is up ----

    private fun TestScope.probing(
        gates: Map<String, CompletableDeferred<Unit>> = emptyMap(),
        ratios: Map<String, Pair<Int, Int>>,
    ): SnapAspectCache {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "o/$storagePrefix", thumb = "t/$storagePrefix")
            }
        return SnapAspectCache(
            urls = SnapURLCache(provider, scope, nowMillis = { 0L }),
            scope = scope,
            decoder =
                SnapBoundsDecoder { url ->
                    val prefix = url.removePrefix("t/")
                    gates[prefix]?.await()
                    ratios[prefix]
                },
        )
    }

    private fun photoMoment(path: String) = UiFixtures.momentDetail(snaps = listOf(MomentSnap("snap-$path", path, 0)))

    @Test
    fun `change card tapped before the probe lands settles the ratio after`() =
        runTest {
            val held = CompletableDeferred<Unit>()
            val rig = cardRig(photoMoment("u/a"), probing(gates = mapOf("u/a" to held), ratios = mapOf("u/a" to (300 to 200))))
            rig.viewModel.openCardChoice(null)
            assertNull(rig.choice!!.snapshot.photoRatio)
            val selection = rig.choice!!.selection

            held.complete(Unit)
            advanceUntilIdle()

            assertEquals(1.5f, rig.choice!!.snapshot.photoRatio)
            assertEquals(selection, rig.choice!!.selection)
        }

    @Test
    fun `a known ratio is used at once`() =
        runTest {
            val rig = cardRig(photoMoment("u/a"), probing(ratios = mapOf("u/a" to (300 to 200))))
            rig.viewModel.openCardChoice(1.5f)

            assertEquals(1.5f, rig.choice!!.snapshot.photoRatio)
        }

    @Test
    fun `a probe for another photo is not applied`() =
        runTest {
            val held = CompletableDeferred<Unit>()
            val rig =
                cardRig(
                    photoMoment("u/a"),
                    probing(gates = mapOf("u/a" to held), ratios = mapOf("u/a" to (300 to 200), "u/b" to (200 to 300))),
                )
            rig.viewModel.openCardChoice(null)
            rig.viewModel.closeCardChoice()

            rig.read.moments = mapOf("moment-1" to photoMoment("u/b"))
            rig.viewModel.retry()
            advanceUntilIdle()
            rig.viewModel.openCardChoice(null)
            advanceUntilIdle()
            held.complete(Unit)
            advanceUntilIdle()

            assertEquals("u/b", rig.choice!!.snapshot.photoPath)
            assertEquals(200f / 300, rig.choice!!.snapshot.photoRatio)
        }

    /** Complete closed on a write of the people that had no answer (#1915). */
    @Test
    fun `back on a page whose people are unsure, it loads afresh rather than show the old list`() =
        runTest {
            val rig = cardRig()
            rig.viewModel.onResumed()
            rig.people.pageIsStale("moment-1")
            rig.read.failMoment = java.io.IOException("offline")
            rig.viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(PebbleDetailUiState.Error, rig.viewModel.uiState.value)

            rig.read.failMoment = null
            rig.viewModel.retry()
            advanceUntilIdle()
            assertTrue(rig.viewModel.uiState.value is PebbleDetailUiState.Content)
        }

    @Test
    fun `a page opened during a save of its people waits for it, so it never shows the older list after`() =
        runTest {
            val rig = cardRig()
            val running = rig.people.lockOf("moment-1")
            running.lock()
            rig.viewModel.retry()
            advanceUntilIdle()
            assertEquals(PebbleDetailUiState.Loading, rig.viewModel.uiState.value)
            running.unlock()
            advanceUntilIdle()
            assertTrue(rig.viewModel.uiState.value is PebbleDetailUiState.Content)
        }

    // ---- Who sees the moment: never fewer people than the truth ----

    private class Opened(
        val service: FakeMomentReadService,
        val audiences: AudienceKnowledge,
        val viewModel: PebbleDetailViewModel,
    ) {
        /** What the page says; the page itself is there. */
        val label get() = (viewModel.uiState.value as PebbleDetailUiState.Content).detail.sharing

        fun readAgain(gate: CompletableDeferred<Unit>?) {
            service.momentGate = gate
            viewModel.onResumed()
        }
    }

    private val public = MomentSharing.of(MomentAudience.PUBLIC)

    /** An opened moment only its person sees. */
    private fun TestScope.opened(): Opened {
        val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = MomentSharing.ONLY_ME)))
        val audiences = AudienceKnowledge()
        val page = Opened(service, audiences, detailViewModel(service, FakeCompleteSnapshotStore(), audiences))
        page.viewModel.start("moment-1")
        page.viewModel.onResumed()
        advanceUntilIdle()
        assertEquals(MomentSharing.ONLY_ME, page.label)
        return page
    }

    @Test
    fun `after a saved sharing the page says it, even when the read after it fails`() =
        runTest {
            val page = opened()
            page.service.failMoment = IOException("offline")
            page.audiences.send("moment-1", public) {}
            page.viewModel.onAudienceSaved()
            advanceUntilIdle()
            assertEquals(public, page.label)
            page.viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(public, page.label)
        }

    @Test
    fun `while a sharing waits for its answer, and once it is lost, the page names nobody`() =
        runTest {
            val page = opened()
            val answer = CompletableDeferred<Unit>()
            launch { runCatching { page.audiences.send("moment-1", public) { answer.await() } } }
            runCurrent()
            assertNull(page.label)
            page.readAgain(gate = null)
            advanceUntilIdle()
            assertNull("read before the answer", page.label)

            // The page has not been told yet, as when it is behind another app: it says nothing either.
            answer.completeExceptionally(IOException("lost"))
            page.service.failMoment = IOException("offline")
            page.readAgain(gate = null)
            advanceUntilIdle()
            assertNull(page.label)

            page.service.failMoment = null
            page.service.moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = public))
            page.viewModel.onAudienceUnknown()
            advanceUntilIdle()
            assertEquals(public, page.label)
        }

    @Test
    fun `a read of the page that a sharing crossed does not change who sees the moment`() =
        runTest {
            val page = opened()
            val old = CompletableDeferred<Unit>()
            page.readAgain(old)
            runCurrent()
            page.audiences.send("moment-1", public) {}
            // It answers before the page has heard of the sharing.
            old.complete(Unit)
            advanceUntilIdle()
            assertEquals(public, page.label)
        }

    /** The page is there and says nobody: it offers to check. */
    private val Opened.offersToCheck get() = (viewModel.uiState.value as PebbleDetailUiState.Content).isAudienceUnsure

    @Test
    fun `after a lost sharing the page's own reads leave the doubt, and Check again ends it`() =
        runTest {
            val page = opened()
            assertFalse(page.offersToCheck)
            runCatching { page.audiences.send("moment-1", public) { throw IOException("lost") } }
            page.viewModel.onAudienceUnknown()
            advanceUntilIdle()
            assertNull("it may still land", page.label)
            assertTrue(page.offersToCheck)
            page.viewModel.onResumed()
            advanceUntilIdle()
            assertNull(page.label)
            page.viewModel.checkAudience()
            assertTrue((page.viewModel.uiState.value as PebbleDetailUiState.Content).isCheckingAudience)
            advanceUntilIdle()
            assertEquals(MomentSharing.ONLY_ME, page.label)
            assertFalse(page.offersToCheck)
            assertFalse((page.viewModel.uiState.value as PebbleDetailUiState.Content).isCheckingAudience)
        }

    @Test
    fun `opening the moment ends the doubt of a sharing lost before`() =
        runTest {
            val audiences = AudienceKnowledge()
            runCatching { audiences.send("moment-1", public) { throw IOException("lost") } }
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = MomentSharing.ONLY_ME)))
            val page = Opened(service, audiences, detailViewModel(service, FakeCompleteSnapshotStore(), audiences))
            page.viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(MomentSharing.ONLY_ME, page.label)
        }

    @Test
    fun `a page the app landed on leaves the doubt of a lost sharing, and offers to check`() =
        runTest {
            val audiences = AudienceKnowledge()
            runCatching { audiences.send("moment-1", public) { throw IOException("lost") } }
            val service = FakeMomentReadService(moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = MomentSharing.ONLY_ME)))
            val page = Opened(service, audiences, detailViewModel(service, FakeCompleteSnapshotStore(), audiences))
            page.viewModel.start("moment-1", isAsked = false)
            advanceUntilIdle()
            assertNull(page.label)
            assertTrue(page.offersToCheck)
        }

    @Test
    fun `an audience only read is not named once a newer read fails, and the page offers to check`() =
        runTest {
            val page = opened()
            page.service.failMoment = IOException("offline")
            page.viewModel.onResumed()
            advanceUntilIdle()
            assertNull(page.label)
            assertTrue(page.offersToCheck)
            page.service.failMoment = null
            page.viewModel.checkAudience()
            advanceUntilIdle()
            assertEquals(MomentSharing.ONLY_ME, page.label)
        }

    @Test
    fun `a check that fails too is counted, to be said again, and one that works is not`() =
        runTest {
            val page = opened()
            page.service.failMoment = IOException("offline")
            page.viewModel.onResumed()
            advanceUntilIdle()

            fun checks() = (page.viewModel.uiState.value as PebbleDetailUiState.Content).failedChecks
            assertEquals("the page's own read is no check", 0, checks())
            repeat(2) {
                page.viewModel.checkAudience()
                advanceUntilIdle()
                assertEquals(it + 1, checks())
            }
            page.service.failMoment = null
            page.viewModel.checkAudience()
            advanceUntilIdle()
            assertEquals(2, checks())
        }
}
