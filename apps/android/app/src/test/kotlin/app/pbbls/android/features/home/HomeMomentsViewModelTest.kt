package app.pbbls.android.features.home

import androidx.lifecycle.SavedStateHandle
import app.pbbls.android.core.data.LandedMoments
import app.pbbls.android.core.data.OnboardingHandoff
import app.pbbls.android.core.data.OnboardingHandoffNote
import app.pbbls.android.core.model.OnboardingReason
import app.pbbls.android.core.ui.ONBOARDING_PROMPT_DEFAULT_SLUG
import app.pbbls.android.testing.FakeCameraPhotos
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The onboarding's hand-off into Home's quick composer (#1510 D9). */
class HomeMomentsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val handoff = OnboardingHandoff()
    private val reference = FakeReferenceDataService()

    private val server = FakeMomentServer()
    private val photos = FakeCameraPhotos()
    private val snapRepo = FakeSnapWriteRepository()
    private val landed = LandedMoments()

    private fun viewModel(
        userId: String = "user-1",
        handle: SavedStateHandle = SavedStateHandle(),
    ) = HomeMomentsViewModel(
        savedState = handle,
        writes = server,
        reads = server,
        supabase = FakeSupabaseService(session = testSession(userId), isInitializing = false),
        snapRepo = snapRepo,
        photos = photos,
        handoff = handoff,
        reference = reference,
        landed = landed,
    )

    @Test
    fun `the first resume after the flow opens the moment page with the reason's slug and refreshes the souls`() =
        runTest {
            handoff.leave(OnboardingHandoffNote(userId = "user-1", reason = OnboardingReason.GOOD_DAYS))
            val vm = viewModel()
            val effects = recordEffects(vm.effects)

            vm.onResumed()
            advanceUntilIdle()
            effects.stop()

            assertEquals(listOf<HomeMomentEffect>(HomeMomentEffect.OpenMomentPage("good-days")), effects.values)
            assertEquals(1, reference.refreshSoulsCount)
        }

    @Test
    fun `the note is taken once, a skipped reasons step travels as the default, and a resume with no note opens nothing`() =
        runTest {
            handoff.leave(OnboardingHandoffNote(userId = "user-1", reason = null))
            val vm = viewModel()
            val effects = recordEffects(vm.effects)

            vm.onResumed()
            advanceUntilIdle()
            assertEquals(listOf<HomeMomentEffect>(HomeMomentEffect.OpenMomentPage(ONBOARDING_PROMPT_DEFAULT_SLUG)), effects.values)

            vm.onResumed()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, effects.values.size)
            assertEquals(1, reference.refreshSoulsCount)
        }

    @Test
    fun `a note left for another user is not taken, and is gone afterwards`() =
        runTest {
            handoff.leave(OnboardingHandoffNote(userId = "user-1", reason = OnboardingReason.GOOD_DAYS))

            val other = viewModel(userId = "user-2")
            val otherEffects = recordEffects(other.effects)
            other.onResumed()
            advanceUntilIdle()
            assertEquals(emptyList<HomeMomentEffect>(), otherEffects.values)
            otherEffects.stop()

            val owner = viewModel(userId = "user-1")
            val ownerEffects = recordEffects(owner.effects)
            owner.onResumed()
            advanceUntilIdle()
            assertEquals(emptyList<HomeMomentEffect>(), ownerEffects.values)
            ownerEffects.stop()
        }

    // ---- The camera ----

    @Test
    fun theCameraOpensTheKeptPageOnceTheMomentIsSaved() =
        runTest {
            val vm = viewModel()
            val effects = recordEffects(vm.effects)
            server.faults += Fault.Refused("boom")
            requireNotNull(vm.camera.start())
            vm.camera.onResult(taken = true)
            advanceUntilIdle()
            assertEquals("a failure stays on Home", emptyList<HomeMomentEffect>(), effects.values)
            assertTrue(vm.camera.state.value.canRetry)

            vm.camera.retry()
            advanceUntilIdle()
            effects.stop()
            assertEquals(listOf<HomeMomentEffect>(HomeMomentEffect.CameraKept(server.moments.single().id)), effects.values)
            assertTrue("shown to nobody", server.audiences.isEmpty())
        }

    /** [LandedMoments] is what Home reads its month on without the check that grants (see [HomeViewModelTest]). */
    @Test
    fun `a shot given up after a lost answer makes Home read again`() =
        runTest {
            val told = recordEffects(landed.flow)
            val vm = viewModel()
            server.faults += Fault.LostAnswer
            vm.camera.start()
            vm.camera.onResult(taken = true)
            advanceUntilIdle()
            assertTrue(told.values.isEmpty())
            vm.camera.discard()
            advanceUntilIdle()
            told.stop()
            assertEquals(1, told.values.size)
        }

    @Test
    fun `a kill during the camera's save is found again by the next Home`() =
        runTest {
            val handle = SavedStateHandle()
            val vm = viewModel(handle = handle)
            server.faults += Fault.LostAnswer
            vm.camera.start()
            vm.camera.onResult(taken = true)
            advanceUntilIdle()

            val copy = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
            val again = viewModel(handle = copy)
            val effects = recordEffects(again.effects)
            assertTrue(again.camera.state.value.canRetry)
            again.camera.retry()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, server.moments.size)
            assertEquals(listOf<HomeMomentEffect>(HomeMomentEffect.CameraKept(server.moments.single().id)), effects.values)
        }
}
