package app.pbbls.android.core.data

import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.testing.FakeSnapWriteRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * [SnapUploadCoordinator] — mirrors the iOS coordinator suite (design D3):
 * upload success/retry/failure transitions, id-guarded state writes,
 * compensating deletes on every abandon path, and the payload gate.
 * `runTest` virtual time makes the 2s retry delay free.
 */
class SnapUploadCoordinatorTest {
    private val processed = ProcessedImage(original = ByteArray(10), thumb = ByteArray(4))
    private val userId = "11111111-1111-1111-1111-111111111111"

    private class FakeRepo(
        var failuresBeforeSuccess: Int = 0,
    ) : SnapWriteRepositing {
        var uploadCount = 0
        var uploadGate: CompletableDeferred<Unit>? = null
        val deletedSnapIds = mutableListOf<String>()
        val deletedPrefixes = mutableListOf<String>()

        override suspend fun uploadProcessed(
            processed: ProcessedImage,
            snapId: String,
            userId: String,
        ) {
            uploadCount += 1
            uploadGate?.await()
            if (failuresBeforeSuccess > 0) {
                failuresBeforeSuccess -= 1
                throw IOException("upload failed")
            }
        }

        var momentOf: suspend (snapId: String) -> String? = { null }

        override suspend fun discardUnused(
            snapId: String,
            userId: String,
        ): Discarded = discardUnused(owner = { momentOf(snapId) }, deleteFiles = { deletedSnapIds += snapId })

        override suspend fun deleteFiles(storagePrefix: String) {
            deletedPrefixes += storagePrefix
        }
    }

    private fun coordinator(
        repo: FakeRepo,
        initial: FormSnap? = null,
    ) = SnapUploadCoordinator(repo = repo, initialSnap = initial, retryDelayMillis = 0L, onLog = { _, _ -> })

    private fun SnapUploadCoordinator.pendingState(): AttachedSnap.UploadState? = (formSnap as? FormSnap.Pending)?.snap?.state

    @Test
    fun `attach uploads once and lands on UPLOADED`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            assertEquals(AttachedSnap.UploadState.UPLOADED, coordinator.pendingState())
            assertEquals(1, repo.uploadCount)
            assertFalse(coordinator.isBlocking)
            assertNotNull(coordinator.pendingSnapForPayload())
        }

    @Test
    fun `one transient failure auto-retries to UPLOADED`() =
        runTest {
            val repo = FakeRepo(failuresBeforeSuccess = 1)
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            assertEquals(AttachedSnap.UploadState.UPLOADED, coordinator.pendingState())
            assertEquals(2, repo.uploadCount)
        }

    @Test
    fun `two failures land on FAILED with bytes retained for retry`() =
        runTest {
            val repo = FakeRepo(failuresBeforeSuccess = 2)
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            assertEquals(AttachedSnap.UploadState.FAILED, coordinator.pendingState())
            assertEquals(2, repo.uploadCount)
            assertTrue(coordinator.hasFailed)
            assertTrue(coordinator.isBlocking)
            assertNull(coordinator.pendingSnapForPayload())
            assertNotNull(coordinator.processedForRetry)
        }

    @Test
    fun `user-tapped retry after FAILED succeeds`() =
        runTest {
            val repo = FakeRepo(failuresBeforeSuccess = 2)
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            coordinator.retryCurrent(userId)
            assertEquals(AttachedSnap.UploadState.UPLOADED, coordinator.pendingState())
            assertEquals(3, repo.uploadCount)
        }

    /** Its files are in the folder of who took it (contract 5). */
    @Test
    fun `a photo that failed is sent again only by the account that took it`() =
        runTest {
            val repo = FakeRepo(failuresBeforeSuccess = 2)
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            assertFalse(coordinator.retryCurrent("22222222-2222-2222-2222-222222222222"))
            assertEquals(AttachedSnap.UploadState.FAILED, coordinator.pendingState())
            assertEquals(2, repo.uploadCount)
            assertTrue("still there for its own", coordinator.retryCurrent(userId))
            assertEquals(AttachedSnap.UploadState.UPLOADED, coordinator.pendingState())
        }

    @Test
    fun `removePending clears state and fires the compensating delete`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            val snapId = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.removePending(userId)
            assertNull(coordinator.formSnap)
            assertNull(coordinator.processedForRetry)
            assertEquals(listOf(snapId), repo.deletedSnapIds)
        }

    @Test
    fun `cancelAndCleanup with a pending snap clears and deletes`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            coordinator.cancelAndCleanup(userId)
            assertNull(coordinator.formSnap)
            assertEquals(1, repo.deletedSnapIds.size)
        }

    @Test
    fun `cancelAndCleanup with no snap is a clean no-op`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.cancelAndCleanup(userId)
            assertNull(coordinator.formSnap)
            assertTrue(repo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `detaching a saved photo writes nothing and hands the snap back`() =
        runTest {
            val repo = FakeSnapWriteRepository()
            val coordinator = SnapUploadCoordinator(repo = repo, initialSnap = FormSnap.Existing("snap-1", "user-1/snap-1"))
            assertEquals(FormSnap.Existing("snap-1", "user-1/snap-1"), coordinator.detachExisting())
            assertNull(coordinator.formSnap)
            assertTrue(repo.deletedPrefixes.isEmpty())
            assertTrue(repo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `detaching with nothing saved is a no-op`() {
        assertNull(SnapUploadCoordinator(repo = FakeSnapWriteRepository()).detachExisting())
    }

    @Test
    fun `a removal mid-upload is not resurrected by the late completion`() =
        runTest {
            val repo = FakeRepo()
            val gate = CompletableDeferred<Unit>()
            repo.uploadGate = gate
            val coordinator = coordinator(repo)
            val upload = launch { coordinator.attach(processed, userId) }
            runCurrent()
            assertTrue(coordinator.isUploading)
            coordinator.removePending(userId)
            gate.complete(Unit)
            upload.join()
            // The id-guarded state write must not bring the chip back.
            assertNull(coordinator.formSnap)
        }

    @Test
    fun `seedExisting replaces the form snap`() =
        runTest {
            val coordinator = coordinator(FakeRepo())
            coordinator.seedExisting(FormSnap.Existing(id = "s", storagePath = "u/s"))
            assertTrue(coordinator.formSnap is FormSnap.Existing)
        }

    @Test
    fun `storage prefix helper lowercases both segments`() {
        val snap = AttachedSnap(id = "ABC-DEF", localThumb = ByteArray(0), state = AttachedSnap.UploadState.UPLOADED)
        assertEquals("user-id/abc-def", snap.storagePrefix(userId = "USER-ID"))
    }

    @Test
    fun `a pending snap replaced by a new pick has its files deleted`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            val first = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.attach(processed, userId)
            val second = (coordinator.formSnap as FormSnap.Pending).snap.id
            assertEquals(listOf(first), repo.deletedSnapIds)
            assertTrue(first != second)
            assertEquals(AttachedSnap.UploadState.UPLOADED, coordinator.pendingState())
        }

    @Test
    fun `a saved snap replaced by a new pick is the host's to detach, so nothing is deleted`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo, initial = FormSnap.Existing(id = "s", storagePath = "u/s"))
            coordinator.attach(processed, userId)
            assertTrue(repo.deletedSnapIds.isEmpty())
            assertTrue(repo.deletedPrefixes.isEmpty())
        }

    @Test
    fun `a pick over a snap still uploading deletes it once, and the late landing is cleaned up`() =
        runTest {
            val repo = FakeRepo()
            val gate = CompletableDeferred<Unit>()
            repo.uploadGate = gate
            val coordinator = coordinator(repo)
            val first = launch { coordinator.attach(processed, userId) }
            runCurrent()
            val firstId = (coordinator.formSnap as FormSnap.Pending).snap.id
            // The caller cancels the first pick's job, then attaches the second.
            first.cancel()
            first.join()
            repo.uploadGate = null
            coordinator.attach(processed, userId)
            assertTrue("the replaced snap's files were deleted", firstId in repo.deletedSnapIds)
            assertEquals(AttachedSnap.UploadState.UPLOADED, coordinator.pendingState())
            assertTrue((coordinator.formSnap as FormSnap.Pending).snap.id != firstId)
        }

    @Test
    fun `an upload that lands after its removal is deleted again`() =
        runTest {
            val repo = FakeRepo()
            val gate = CompletableDeferred<Unit>()
            repo.uploadGate = gate
            val coordinator = coordinator(repo)
            val upload = launch { coordinator.attach(processed, userId) }
            runCurrent()
            val id = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.removePending(userId)
            gate.complete(Unit)
            upload.join()
            assertEquals(listOf(id, id), repo.deletedSnapIds)
        }

    @Test
    fun `attach while committing is refused and deletes nothing`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            val first = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.beginCommit()
            coordinator.attach(processed, userId)
            assertEquals(first, (coordinator.formSnap as FormSnap.Pending).snap.id)
            assertTrue(repo.deletedSnapIds.isEmpty())
            assertEquals(1, repo.uploadCount)
        }

    @Test
    fun `while committing nothing is removed, detached or cleaned up, and committed stays shut`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            coordinator.beginCommit()
            coordinator.removePending(userId)
            coordinator.cancelAndCleanup(userId)
            assertTrue(coordinator.formSnap is FormSnap.Pending)
            assertTrue(repo.deletedSnapIds.isEmpty())
            coordinator.markCommitted()
            coordinator.attach(processed, userId)
            coordinator.removePending(userId)
            assertTrue(repo.deletedSnapIds.isEmpty())
            assertEquals(1, repo.uploadCount)
        }

    @Test
    fun `a failed save reopens the form, and a pick then replaces normally`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            coordinator.attach(processed, userId)
            val first = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.beginCommit()
            coordinator.abortCommit()
            coordinator.attach(processed, userId)
            assertEquals(listOf(first), repo.deletedSnapIds)
            assertTrue((coordinator.formSnap as FormSnap.Pending).snap.id != first)
        }

    @Test
    fun `a committed snap is never deleted by a late cleanup`() =
        runTest {
            val repo = FakeRepo()
            val gate = CompletableDeferred<Unit>()
            repo.uploadGate = gate
            val coordinator = coordinator(repo)
            val upload = launch { coordinator.attach(processed, userId) }
            runCurrent()
            val id = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.beginCommit()
            // The save sent it; the form then forgets it, and the upload lands.
            coordinator.markCommitted()
            coordinator.reset()
            gate.complete(Unit)
            upload.join()
            assertTrue(id !in repo.deletedSnapIds)
        }

    @Test
    fun `a stale pick applies nothing, and a closed form takes no pick`() =
        runTest {
            val repo = FakeRepo()
            val coordinator = coordinator(repo)
            val slow = coordinator.nextPickGeneration()
            val fast = coordinator.nextPickGeneration()
            coordinator.attach(processed, userId, fast)
            val landed = (coordinator.formSnap as FormSnap.Pending).snap.id
            coordinator.attach(processed, userId, slow)
            assertEquals(landed, (coordinator.formSnap as FormSnap.Pending).snap.id)
            assertTrue(repo.deletedSnapIds.isEmpty())
            coordinator.cancelAndCleanup(userId)
            coordinator.attach(processed, userId)
            assertNull(coordinator.formSnap)
            assertEquals(listOf(landed), repo.deletedSnapIds)
        }

    /** A save whose answer was lost: the photo is the moment's, whatever the form still thinks (F5). */
    @Test
    fun `a photo a moment uses outlives its replacement, its removal and the discard`() =
        runTest {
            for (letGo in listOf<suspend (SnapUploadCoordinator) -> Unit>(
                { it.attach(processed, userId) },
                { it.removePending(userId) },
                { it.cancelAndCleanup(userId) },
            )) {
                val repo = FakeRepo()
                val coordinator = coordinator(repo)
                coordinator.attach(processed, userId)
                val used = (coordinator.formSnap as FormSnap.Pending).snap.id
                repo.momentOf = { id -> "moment-1".takeIf { id == used } }
                letGo(coordinator)
                assertTrue((coordinator.formSnap as? FormSnap.Pending)?.snap?.id != used)
                assertTrue(repo.deletedSnapIds.isEmpty())
                assertTrue(repo.deletedPrefixes.isEmpty())
            }
        }

    @Test
    fun `an upload that lands after its removal keeps its files when nobody can say they are unused`() =
        runTest {
            val repo = FakeRepo()
            val gate = CompletableDeferred<Unit>()
            repo.uploadGate = gate
            repo.momentOf = { throw IOException("offline") }
            val coordinator = coordinator(repo)
            val upload = launch { coordinator.attach(processed, userId) }
            runCurrent()
            coordinator.removePending(userId)
            gate.complete(Unit)
            upload.join()
            assertTrue(repo.deletedSnapIds.isEmpty())
        }
}
