package app.pbbls.android.features.path.capture

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.pbbls.android.core.data.LandedMoments
import app.pbbls.android.core.data.OnboardingHandoff
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.features.home.HomeMomentsViewModel
import app.pbbls.android.testing.FakeCameraPhotos
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home's camera and a moment page, both with a photo no moment has yet, on one phone (iOS case 2). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TwoUnsavedPhotosTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val server = FakeMomentServer()
    private val disk = FakeCameraPhotos()
    private val storage = FakeSnapWriteRepository()

    private fun home(handle: SavedStateHandle) =
        HomeMomentsViewModel(
            savedState = handle,
            writes = server,
            reads = server,
            supabase = FakeSupabaseService(session = testSession("user-1"), isInitializing = false),
            snapRepo = storage,
            photos = disk,
            handoff = OnboardingHandoff(),
            reference = FakeReferenceDataService(),
            landed = LandedMoments(),
        )

    private fun page(handle: SavedStateHandle) = Harness(handle, server, photos = disk, snapRepo = storage)

    private val Harness.photoId get() = (ui.snap as FormSnap.Pending).snap.id

    /** Both cameras are out: each has its own file, and an answer or a cancel touches that one alone. */
    @Test
    fun eachCameraHasItsOwnFile() =
        runTest {
            val home = home(SavedStateHandle())
            val page = page(SavedStateHandle())
            page.viewModel.machine().setName("Le marché")
            val homes = requireNotNull(home.camera.start())
            val pages = requireNotNull(page.viewModel.onCameraRequested())
            assertNotEquals(homes.substringAfterLast("/"), pages.lastPathSegment)
            home.camera.onResult(taken = false)
            assertEquals(
                "the page's file is still there",
                setOf(pages.lastPathSegment),
                disk.onDisk.map { it.substringAfterLast("/") }.toSet(),
            )
            page.viewModel.onCameraResult(taken = true)
            advanceUntilIdle()
            settle()
            assertTrue(disk.onDisk.isEmpty())
            assertEquals(storage.uploaded.single(), page.photoId)
        }

    /** Home's save is unanswered and the page's photo waits: after a kill each has its own, whichever ends first. */
    @Test
    fun afterAKillEachComesBackWithItsOwnPhoto() =
        runTest {
            for (homeFirst in listOf(true, false)) {
                for (given in listOf(true, false)) {
                    storage.uploaded.clear()
                    storage.deletedSnapIds.clear()
                    server.moments.clear()
                    val homeHandle = SavedStateHandle()
                    val pageHandle = SavedStateHandle()
                    val home = home(homeHandle)
                    val page = page(pageHandle)
                    page.viewModel.machine().setName("Le marché")
                    page.viewModel.onCameraRequested()
                    shoot(page.viewModel)
                    advanceUntilIdle()
                    settle()
                    val pagePhoto = storage.uploaded.single()
                    server.faults += Fault.NeverArrived
                    home.camera.start()
                    home.camera.onResult(taken = true)
                    advanceUntilIdle()
                    val homePhoto = storage.uploaded.last()
                    assertNotEquals(pagePhoto, homePhoto)

                    val homeAgain = home(bundleOf(homeHandle))
                    val pageAgain = page(bundleOf(pageHandle))
                    settle()
                    assertEquals(pagePhoto, pageAgain.photoId)
                    val endHome = {
                        if (given) homeAgain.camera.discard() else homeAgain.camera.retry()
                        advanceUntilIdle()
                    }
                    val endPage = {
                        pageAgain.viewModel.save()
                        advanceUntilIdle()
                        settle()
                    }
                    if (homeFirst) {
                        endHome()
                        assertEquals("the page still has its photo", pagePhoto, pageAgain.photoId)
                        endPage()
                    } else {
                        endPage()
                        assertTrue("Home still has its photo", homeAgain.camera.state.value.canRetry)
                        endHome()
                    }
                    assertEquals(if (given) listOf(homePhoto) else emptyList<String>(), storage.deletedSnapIds)
                    assertEquals(
                        if (given) setOf(pagePhoto) else setOf(pagePhoto, homePhoto),
                        server.moments.map { it.snaps.single().id }.toSet(),
                    )
                    assertEquals(
                        pagePhoto,
                        server.moments
                            .single { it.name == "Le marché" }
                            .snaps
                            .single()
                            .id,
                    )
                }
            }
        }

    /** The other way round: the page is thrown away, and Home's photo stays. */
    @Test
    fun discardingThePageLeavesHomesPhoto() =
        runTest {
            val homeHandle = SavedStateHandle()
            val home = home(homeHandle)
            val page = page(SavedStateHandle())
            page.viewModel.machine().setName("Le marché")
            page.viewModel.onCameraRequested()
            shoot(page.viewModel)
            advanceUntilIdle()
            settle()
            val pagePhoto = storage.uploaded.single()
            server.faults += Fault.NeverArrived
            home.camera.start()
            home.camera.onResult(taken = true)
            advanceUntilIdle()
            page.viewModel.onDiscard()
            advanceUntilIdle()
            assertEquals(listOf(pagePhoto), storage.deletedSnapIds)
            val again = home(bundleOf(homeHandle))
            again.camera.retry()
            advanceUntilIdle()
            assertEquals(
                storage.uploaded.last(),
                server.moments
                    .single()
                    .snaps
                    .single()
                    .id,
            )
        }
}
