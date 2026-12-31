package app.pbbls.android.features.home.camera

import app.pbbls.android.R
import app.pbbls.android.core.data.SnapUploadCoordinator
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.testing.FakeCameraPhotos
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.postgrestException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime

/**
 * Home's camera moment (#1383 D7; iOS `CameraMomentCoordinatorTests`): every branch, and the shot's
 * file gone after each one.
 */
class CameraMomentTest {
    private val photos = FakeCameraPhotos()
    private val snapRepo = FakeSnapWriteRepository()
    private val writes = FakeMomentWriteService()
    private val landed = mutableListOf<String>()
    private var maybeLanded = 0
    private val sent = mutableListOf<String?>()
    private val pendingWrites = mutableListOf<String?>()
    private var user: String? = "user-1"
    private val shutterClock = OffsetDateTime.parse("2026-10-31T14:32:07.861+01:00")

    private val server = FakeMomentServer()

    private fun TestScope.camera(
        initialPendingShot: String? = null,
        initialSent: String? = null,
        server: FakeMomentServer? = null,
    ) = CameraMoment(
        scope = this,
        photos = photos,
        writes = server ?: writes,
        reads = server ?: FakeMomentReadService(),
        userId = { user },
        makeSnaps = { SnapUploadCoordinator(repo = snapRepo, retryDelayMillis = 10, onLog = { _, _ -> }) },
        onKept = { landed += it },
        onMaybeKept = { maybeLanded++ },
        initialPendingShot = initialPendingShot,
        onPendingShot = { pendingWrites += it },
        initialSent = initialSent,
        onSent = { sent += it },
        now = { shutterClock },
    )

    @Test
    fun `a photo uploads, then saves a nameless moment at the shutter's whole second`() =
        runTest {
            writes.nextMomentId = "m-1"
            val camera = camera()

            val shot = requireNotNull(camera.start())
            camera.onResult(taken = true)
            advanceUntilIdle()

            val snapId = snapRepo.uploaded.single()
            assertEquals(
                MomentSavePayload(
                    happenedAt = OffsetDateTime.parse("2026-10-31T14:32:07+01:00"),
                    snaps = listOf(PebbleSnapPayload(snapId, "user-1/$snapId", 0)),
                ),
                writes.saved.single(),
            )
            assertNull(writes.saved.single().name)
            assertEquals(listOf("m-1"), landed)
            // The uploaded files are the moment's: nothing deleted from Storage.
            assertTrue(snapRepo.deletedSnapIds.isEmpty())
            assertEquals(listOf(shot), photos.deleted)
            assertTrue(photos.onDisk.isEmpty())
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `a cancel at the camera saves nothing and deletes the shot`() =
        runTest {
            val camera = camera()

            val shot = requireNotNull(camera.start())
            camera.onResult(taken = false)
            advanceUntilIdle()

            assertTrue(writes.saved.isEmpty())
            assertTrue(snapRepo.uploaded.isEmpty())
            assertEquals(listOf(shot), photos.deleted)
            assertTrue(photos.onDisk.isEmpty())
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `no camera shows the alert and makes no file`() =
        runTest {
            photos.available = false
            val camera = camera()

            assertNull(camera.start())

            assertTrue(camera.state.value.isUnavailable)
            assertEquals(0, photos.made)
            camera.dismissUnavailable()
            assertFalse(camera.state.value.isUnavailable)
        }

    @Test
    fun `a launch the system refuses shows the alert and deletes the shot`() =
        runTest {
            val camera = camera()

            val shot = requireNotNull(camera.start())
            camera.onLaunchFailed()

            assertTrue(camera.state.value.isUnavailable)
            assertEquals(listOf(shot), photos.deleted)
            assertTrue(photos.onDisk.isEmpty())
        }

    /** The photo is kept for the retry, under the id its first upload may have landed with. */
    @Test
    fun `a failed upload saves nothing and says so, and a retry sends the same photo`() =
        runTest {
            val camera = camera()
            snapRepo.failUploads = IOException("offline")

            val shot = requireNotNull(camera.start())
            camera.onResult(taken = true)
            advanceUntilIdle()

            assertTrue(writes.saved.isEmpty())
            assertTrue(landed.isEmpty())
            assertTrue(snapRepo.deletedSnapIds.isEmpty())
            assertEquals(CameraMomentUiState(errorRes = R.string.home_camera_upload_failed, canRetry = true), camera.state.value)
            assertEquals(listOf(shot), photos.deleted)
            assertTrue(photos.onDisk.isEmpty())

            snapRepo.failUploads = null
            camera.retry()
            advanceUntilIdle()
            assertEquals(1, snapRepo.uploaded.toSet().size)
            assertEquals(
                snapRepo.uploaded.last(),
                writes.saved
                    .single()
                    .snaps
                    ?.single()
                    ?.id,
            )
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `an unreadable photo uploads nothing and says the photo didn't upload`() =
        runTest {
            photos.processed = null
            val camera = camera()

            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()

            assertTrue(snapRepo.uploaded.isEmpty())
            assertTrue(writes.saved.isEmpty())
            assertEquals(R.string.home_camera_upload_failed, camera.state.value.errorRes)
            assertTrue(photos.onDisk.isEmpty())
        }

    @Test
    fun cameraKeepsTheFilesOfAFailedSave() =
        runTest {
            writes.failNext = postgrestException("boom")
            val camera = camera()

            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()

            assertTrue(snapRepo.deletedSnapIds.isEmpty())
            assertTrue(landed.isEmpty())
            assertEquals(CameraMomentUiState(errorRes = R.string.home_quick_error, canRetry = true), camera.state.value)
            assertTrue(photos.onDisk.isEmpty())

            camera.retry()
            camera.retry()
            assertTrue(camera.state.value.isSaving)
            advanceUntilIdle()
            assertEquals("uploaded once", 1, snapRepo.uploaded.size)
            assertEquals(1, writes.saved.size)
            assertEquals(1, landed.size)
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `a photo that fails like the last time is another failure`() =
        runTest {
            val camera = camera()
            writes.failNext = postgrestException("boom")
            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            assertEquals(1, camera.failures.value)
            writes.failNext = postgrestException("boom")
            camera.retry()
            advanceUntilIdle()
            assertEquals(2, camera.failures.value)
        }

    @Test
    fun `a photo that failed is sent again only by the account that took it`() =
        runTest {
            val refused = CameraMomentUiState(errorRes = R.string.record_signed_out_error, canRetry = true)
            val camera = camera()
            snapRepo.failUploads = IOException("offline")
            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            snapRepo.failUploads = null
            val sent = snapRepo.uploaded.size
            for (other in listOf("user-2", null)) {
                user = other
                camera.retry()
                advanceUntilIdle()
                assertEquals("$other", refused, camera.state.value)
                assertEquals("$other", sent, snapRepo.uploaded.size)
            }
            user = "user-1"
            camera.retry()
            advanceUntilIdle()
            assertEquals(1, writes.saved.size)
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `an account that changed during the upload, or while a lost save was looked for, saves nothing`() =
        runTest {
            val refused = CameraMomentUiState(errorRes = R.string.record_signed_out_error, canRetry = true)
            val uploading = camera()
            snapRepo.uploadGate = CompletableDeferred()
            uploading.start()
            uploading.onResult(taken = true)
            runCurrent()
            user = "user-2"
            snapRepo.uploadGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(refused, uploading.state.value)
            assertTrue(writes.saved.isEmpty())

            user = "user-1"
            snapRepo.uploadGate = null
            val looking = camera(server = server)
            server.faults += Fault.NeverArrived
            looking.start()
            looking.onResult(taken = true)
            advanceUntilIdle()
            val sent = server.saves.size
            server.onLookup = { user = "user-2" }
            looking.retry()
            advanceUntilIdle()
            assertEquals(refused, looking.state.value)
            assertEquals(sent, server.saves.size)
            assertTrue(server.moments.isEmpty())
        }

    @Test
    fun aLostSaveDeletesNothing() =
        runTest {
            snapRepo.momentOf = server::momentIdOfSnap
            val camera = camera(server = server)
            server.faults += Fault.LostAnswer

            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            assertEquals(CameraMomentUiState(errorRes = R.string.moment_error_unchecked, canRetry = true), camera.state.value)
            assertTrue(snapRepo.deletedSnapIds.isEmpty())

            camera.retry()
            advanceUntilIdle()
            assertEquals(1, server.moments.size)
            assertEquals(listOf("moment-1"), landed)
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `a discard after a lost answer keeps the files of the moment, one after a refusal lets them go`() =
        runTest {
            for ((fault, goes) in listOf(Fault.LostAnswer to false, Fault.Refused("boom") to true)) {
                snapRepo.deletedSnapIds.clear()
                snapRepo.momentOf = server::momentIdOfSnap
                val camera = camera(server = server)
                server.faults += fault
                camera.start()
                camera.onResult(taken = true)
                advanceUntilIdle()

                camera.discard()
                assertEquals(CameraMomentUiState(), camera.state.value)
                advanceUntilIdle()
                assertEquals("$fault", if (goes) listOf(snapRepo.uploaded.last()) else emptyList<String>(), snapRepo.deletedSnapIds)
                // Nothing is left to retry.
                camera.retry()
                advanceUntilIdle()
                assertTrue(landed.isEmpty())
            }
        }

    /** Its moment may be there, and Home is in front: nothing else would make it read again. */
    @Test
    fun `a photo given up after a lost answer may have landed, and one that surely did not says nothing`() =
        runTest {
            val gaveUp =
                mapOf<String, CameraMoment.() -> Unit>(
                    "discarded" to { discard() },
                    "replaced" to {
                        start()
                        onResult(taken = true)
                    },
                )
            for ((way, giveUp) in gaveUp) {
                for ((fault, tells) in listOf(Fault.LostAnswer to 1, Fault.Refused("boom") to 0)) {
                    maybeLanded = 0
                    val camera = camera(server = server)
                    server.faults += fault
                    camera.start()
                    camera.onResult(taken = true)
                    advanceUntilIdle()
                    assertEquals("still held", 0, maybeLanded)
                    camera.giveUp()
                    advanceUntilIdle()
                    assertEquals("$way, $fault", tells, maybeLanded)
                }
            }
            maybeLanded = 0
            snapRepo.failUploads = IOException("offline")
            val camera = camera(server = server)
            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            camera.discard()
            assertEquals("it never left for a moment", 0, maybeLanded)
        }

    @Test
    fun `a new shot replaces the one that failed, and a cancel at the camera does not`() =
        runTest {
            writes.failNext = postgrestException("boom")
            val camera = camera()
            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            val failed = camera.state.value

            camera.start()
            camera.onResult(taken = false)
            advanceUntilIdle()
            assertEquals(failed, camera.state.value)
            assertTrue(snapRepo.deletedSnapIds.isEmpty())

            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            assertEquals(listOf(snapRepo.uploaded.first()), snapRepo.deletedSnapIds)
            assertEquals(1, writes.saved.size)
            assertEquals(CameraMomentUiState(), camera.state.value)
        }

    @Test
    fun `a retry waits while a new shot is out, and works again once it is cancelled`() =
        runTest {
            writes.failNext = postgrestException("boom")
            val camera = camera()
            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()

            camera.start()
            camera.retry()
            advanceUntilIdle()
            assertTrue(writes.saved.isEmpty())
            assertTrue(camera.state.value.canRetry)

            camera.onResult(taken = false)
            camera.retry()
            advanceUntilIdle()
            assertEquals(1, writes.saved.size)
        }

    @Test
    fun `no session saves nothing and deletes the shot`() =
        runTest {
            user = null
            val camera = camera()

            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()

            assertTrue(snapRepo.uploaded.isEmpty())
            assertEquals(CameraMomentUiState(errorRes = R.string.home_quick_error), camera.state.value)
            assertTrue(photos.onDisk.isEmpty())
            camera.dismissError()
            assertNull(camera.state.value.errorRes)
        }

    @Test
    fun `no file for the shot launches nothing and says so`() =
        runTest {
            photos.failNewShot = IOException("disk full")
            val camera = camera()

            assertNull(camera.start())

            assertEquals(R.string.home_quick_error, camera.state.value.errorRes)
        }

    @Test
    fun `a second tap while a shot is out, or while one saves, launches nothing`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            photos.processGate = gate
            val camera = camera()

            assertNotNull(camera.start())
            assertNull(camera.start())
            camera.onResult(taken = true)
            runCurrent()
            assertTrue(camera.state.value.isSaving)
            assertNull(camera.start())
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, photos.made)
            assertEquals(1, writes.saved.size)
            assertFalse(camera.state.value.isSaving)
        }

    @Test
    fun `a shot out across a process death is saved when its answer comes back`() =
        runTest {
            photos.onDisk += "/cache/camera/restored.jpg"
            val camera = camera(initialPendingShot = "/cache/camera/restored.jpg")

            camera.onResult(taken = true)
            advanceUntilIdle()

            assertEquals(1, writes.saved.size)
            assertEquals(listOf("/cache/camera/restored.jpg"), photos.deleted)
            assertEquals(listOf<String?>(null), pendingWrites)
        }

    @Test
    fun `the pending shot is kept for a process death, and cleared with its answer`() =
        runTest {
            val camera = camera()

            val shot = camera.start()
            camera.onResult(taken = false)

            assertEquals(listOf(shot, null), pendingWrites)
        }

    @Test
    fun `a resume with a shot still out drops it, so the camera is not locked out`() =
        runTest {
            val camera = camera()

            val shot = requireNotNull(camera.start())
            camera.onResumed()

            assertEquals(listOf(shot), photos.deleted)
            assertNotNull(camera.start())
            // A late answer for the dropped shot is not mistaken for the new one's.
            camera.onResumed()
            camera.onResult(taken = true)
            advanceUntilIdle()
            assertTrue(writes.saved.isEmpty())
        }

    @Test
    fun `an answer with no shot out does nothing`() =
        runTest {
            val camera = camera()

            camera.onResult(taken = true)
            advanceUntilIdle()

            assertTrue(writes.saved.isEmpty())
            assertTrue(photos.deleted.isEmpty())
        }

    // ---- A process that dies (iOS case 3) ----

    /** The save landed, or did not: its answer was never heard, and the photo is found by its id. */
    @Test
    fun aKillDuringTheSaveFindsTheMomentByItsPhoto() =
        runTest {
            for (fault in listOf(Fault.LostAnswer, Fault.NeverArrived)) {
                sent.clear()
                val server = FakeMomentServer().apply { faults += fault }
                val first = camera(server = server)
                first.start()
                first.onResult(taken = true)
                advanceUntilIdle()
                val copy = requireNotNull(sent.last())
                val photo = snapRepo.uploaded.last()

                landed.clear()
                val again = camera(server = server, initialSent = copy)
                assertEquals(CameraMomentUiState(errorRes = R.string.moment_error_unchecked, canRetry = true), again.state.value)
                val uploads = snapRepo.uploaded.size
                again.retry()
                advanceUntilIdle()
                assertEquals("$fault", listOf(server.moments.single().id), landed)
                assertEquals(
                    photo,
                    server.moments
                        .single()
                        .snaps
                        .single()
                        .id,
                )
                assertEquals("in Storage already", uploads, snapRepo.uploaded.size)
                assertNull("nothing left to find", sent.last())
            }
        }

    @Test
    fun `a photo found again can be given up, unless a moment uses it`() =
        runTest {
            for ((fault, goes) in listOf(Fault.LostAnswer to false, Fault.NeverArrived to true)) {
                sent.clear()
                snapRepo.deletedSnapIds.clear()
                val server = FakeMomentServer().apply { faults += fault }
                snapRepo.momentOf = server::momentIdOfSnap
                val first = camera(server = server)
                first.start()
                first.onResult(taken = true)
                advanceUntilIdle()
                val again = camera(server = server, initialSent = sent.last())
                again.discard()
                advanceUntilIdle()
                assertEquals("$fault", if (goes) listOf(snapRepo.uploaded.last()) else emptyList<String>(), snapRepo.deletedSnapIds)
                assertNull(sent.last())
                assertEquals(CameraMomentUiState(), again.state.value)
            }
        }

    /** Its bytes were only in memory. */
    @Test
    fun `a photo that never reached Storage is not kept for another process`() =
        runTest {
            snapRepo.failUploads = IOException("offline")
            val camera = camera()
            camera.start()
            camera.onResult(taken = true)
            advanceUntilIdle()
            assertTrue(camera.state.value.canRetry)
            assertTrue(sent.all { it == null })
        }

    @Test
    fun `what another process left unreadable is nothing to retry`() =
        runTest {
            assertEquals(CameraMomentUiState(), camera(initialSent = "{}").state.value)
        }
}
