package app.pbbls.android.core.data.voice

import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.RecordedVoice
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.VoiceSavePayload
import app.pbbls.android.testing.FakeVoiceRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/**
 * [VoiceUploadCoordinator], ported from the iOS suite: upload and its one automatic retry, a saved note
 * replaced or removed, a late upload that finds its voice gone, cancel, the save's commit and a restored draft.
 * `runTest` virtual time makes the retry delay free; the fake repository records every call in order.
 */
class VoiceUploadCoordinatorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val userId = "6f7265ea-320e-4231-b94c-1f3f37bdf18c"

    private fun TestScope.coordinator(
        repo: FakeVoiceRepository,
        existing: VoiceNote? = null,
        scope: CoroutineScope = this,
    ) = VoiceUploadCoordinator(repo, scope = scope, cleanupScope = this, retryDelayMillis = 1)
        .also { if (existing != null) it.seedExisting(existing) }

    /** A recording with a real temp file, so deletions can be observed. */
    private fun recording(durationMs: Int = 4_000): RecordedVoice =
        RecordedVoice(folder.newFile("take-${System.nanoTime()}.m4a").also { it.writeText("stub") }, durationMs)

    private fun note(): VoiceNote {
        val id =
            java.util.UUID
                .randomUUID()
                .toString()
        return VoiceNote(id, VoiceFiles.storagePath(userId, id), 9_000)
    }

    private fun pathOf(voiceId: String) = VoiceFiles.storagePath(userId, voiceId)

    private fun VoiceUploadCoordinator.pending(): AttachedVoice? = (formVoice.value as? FormVoice.Pending)?.voice

    private fun VoiceUploadCoordinator.pendingOrFail(): AttachedVoice =
        pending() ?: error("expected a pending voice, got ${formVoice.value}")

    // ---- Upload ----

    @Test
    fun `a recording uploads and ends uploaded`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val take = recording(durationMs = 7_500)

            coordinator.attach(take, userId)
            assertTrue(coordinator.isUploading)
            advanceUntilIdle()

            val voice = coordinator.pendingOrFail()
            assertEquals(AttachedVoice.UploadState.UPLOADED, voice.state)
            assertEquals(take.file, voice.localFile)
            assertFalse(coordinator.isUploading)
            assertFalse(coordinator.hasFailed)
            assertEquals(listOf(FakeVoiceRepository.Call.Upload(voice.id, userId)), repo.uploads)
            assertEquals(
                VoiceSavePayload(voice.id, pathOf(voice.id), 7_500),
                coordinator.payloadVoice,
            )
            assertEquals(voice.id, voice.id.lowercase())
        }

    @Test
    fun `the payload has no voice while the upload is running`() =
        runTest {
            val coordinator = coordinator(FakeVoiceRepository())
            coordinator.attach(recording(), userId)

            assertNull(coordinator.payloadVoice)
            advanceUntilIdle()
            assertNotNull(coordinator.payloadVoice)
        }

    @Test
    fun `an upload that fails twice blocks the save, and retry recovers`() =
        runTest {
            val repo = FakeVoiceRepository()
            repo.uploadResults += listOf(IOException("a"), IOException("b"))
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertTrue(coordinator.hasFailed)
            assertFalse(coordinator.isUploading)
            assertNull(coordinator.payloadVoice)
            assertEquals(2, repo.uploads.size)

            coordinator.retry(userId)
            assertTrue(coordinator.isUploading)
            advanceUntilIdle()

            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
            assertFalse(coordinator.isUploading || coordinator.hasFailed)
            assertNotNull(coordinator.payloadVoice)
            // The same id every time: a retry never mints a new path.
            assertEquals(1, repo.uploads.toSet().size)
            assertEquals(3, repo.uploads.size)
        }

    /** Its file is in the folder of who recorded it (contract 5). */
    @Test
    fun `a voice that failed is sent again only by the account that recorded it`() =
        runTest {
            val repo = FakeVoiceRepository()
            repo.uploadResults += listOf(IOException("a"), IOException("b"))
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertFalse(coordinator.retry("another"))
            advanceUntilIdle()
            assertTrue(coordinator.hasFailed)
            assertEquals(2, repo.uploads.size)

            assertTrue("still there for its own", coordinator.retry(userId))
            advanceUntilIdle()
            assertNotNull(coordinator.payloadVoice)
        }

    @Test
    fun `a retry that finds the object already stored counts as uploaded`() =
        runTest {
            val repo = FakeVoiceRepository()
            repo.uploadResults += listOf(IOException("timed out"), VoiceUploadError.AlreadyExists())
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
            assertFalse(coordinator.hasFailed)
            assertNotNull(coordinator.payloadVoice)
            assertEquals(2, repo.uploads.size)
            assertTrue(repo.deletedPaths.isEmpty())
        }

    @Test
    fun `a first attempt that finds the object already stored counts as uploaded`() =
        runTest {
            val repo = FakeVoiceRepository()
            repo.uploadResults += VoiceUploadError.AlreadyExists()
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
            assertEquals(1, repo.uploads.size)
        }

    @Test
    fun `a manual retry that finds the object already stored recovers`() =
        runTest {
            val repo = FakeVoiceRepository()
            repo.uploadResults += listOf(IOException("timed out"), IOException("timed out"))
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            assertTrue(coordinator.hasFailed)

            repo.uploadResults += VoiceUploadError.AlreadyExists()
            coordinator.retry(userId)
            advanceUntilIdle()

            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
            assertNotNull(coordinator.payloadVoice)
        }

    @Test
    fun `a voice replaced during the retry delay is not retried`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val second = recording(durationMs = 2_000)
            var firstId: String? = null
            repo.uploadResults += IOException("first")
            repo.onUpload = { id ->
                repo.onUpload = null
                firstId = id
                coordinator.attach(second, userId)
            }

            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            val first = firstId ?: error("the first upload never ran")
            assertEquals(1, repo.uploads.count { it.voiceId == first })
            val current = coordinator.pendingOrFail()
            assertNotEquals(first, current.id)
            assertEquals(AttachedVoice.UploadState.UPLOADED, current.state)
            // Whatever the failed attempt may have left behind goes.
            assertEquals(listOf(pathOf(first)), repo.deletedPaths)
        }

    @Test
    fun `the first failure is retried once by itself`() =
        runTest {
            val repo = FakeVoiceRepository()
            repo.uploadResults += IOException("a")
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertEquals(2, repo.uploads.size)
            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
        }

    @Test
    fun `retry does nothing unless the upload failed`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            coordinator.retry(userId)
            advanceUntilIdle()
            assertEquals(1, repo.uploads.size)
        }

    // ---- A saved note ----

    @Test
    fun `an untouched existing voice is not sent again`() =
        runTest {
            val saved = note()
            val coordinator = coordinator(FakeVoiceRepository(), saved)

            assertEquals(FormVoice.Existing(saved), coordinator.formVoice.value)
            assertEquals(saved.durationMs, coordinator.formVoice.value?.durationMs)
            assertNull(coordinator.payloadVoice)
            assertFalse(coordinator.removesExisting)
            assertFalse(coordinator.isUploading || coordinator.hasFailed)
        }

    @Test
    fun `replacing a saved note queues its path and deletes it only after the save`() =
        runTest {
            val repo = FakeVoiceRepository()
            val saved = note()
            val coordinator = coordinator(repo, saved)

            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertNotEquals(saved.id, coordinator.pendingOrFail().id)
            assertFalse(coordinator.removesExisting)
            assertTrue(repo.deletedPaths.isEmpty())

            coordinator.beginCommit()
            coordinator.completeCommit()
            assertEquals(listOf(saved.storagePath), repo.deletedPaths)

            // The list was consumed: a second round deletes nothing more.
            coordinator.completeCommit()
            assertEquals(listOf(saved.storagePath), repo.deletedPaths)
        }

    @Test
    fun `removing a saved note asks for removal and a new recording clears it`() =
        runTest {
            val repo = FakeVoiceRepository()
            val saved = note()
            val coordinator = coordinator(repo, saved)

            coordinator.remove()
            assertNull(coordinator.formVoice.value)
            assertTrue(coordinator.removesExisting)
            assertTrue(repo.calls.isEmpty())

            coordinator.attach(recording(), userId)
            assertFalse(coordinator.removesExisting)
            advanceUntilIdle()

            coordinator.beginCommit()
            coordinator.completeCommit()
            assertEquals(listOf(saved.storagePath), repo.deletedPaths)
        }

    @Test
    fun `removing the new recording after replacing a note still removes the note`() =
        runTest {
            val repo = FakeVoiceRepository()
            val saved = note()
            val coordinator = coordinator(repo, saved)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            coordinator.remove()
            advanceUntilIdle()

            assertNull(coordinator.formVoice.value)
            assertTrue(coordinator.removesExisting)
            assertFalse(repo.deletedPaths.contains(saved.storagePath))
        }

    @Test
    fun `completing with nothing detached deletes nothing`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo, note())

            coordinator.beginCommit()
            coordinator.completeCommit()
            assertTrue(repo.calls.isEmpty())
        }

    // ---- Superseded and removed ----

    @Test
    fun `a recording replaced mid-upload deletes its file when the upload lands`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val second = recording(durationMs = 2_000)
            var firstId: String? = null
            repo.onUpload = { id ->
                repo.onUpload = null
                firstId = id
                coordinator.attach(second, userId)
            }

            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            val first = firstId ?: error("the first upload never ran")
            val current = coordinator.pendingOrFail()
            assertNotEquals(first, current.id)
            assertEquals(AttachedVoice.UploadState.UPLOADED, current.state)
            assertEquals(2_000, current.durationMs)
            assertEquals(listOf(pathOf(first)), repo.deletedPaths)
            assertEquals(current.id, coordinator.payloadVoice?.id)
        }

    @Test
    fun `replacing an uploaded recording deletes the old file and its local copy`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val firstTake = recording()
            coordinator.attach(firstTake, userId)
            advanceUntilIdle()
            val first = coordinator.pendingOrFail()

            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertEquals(listOf(pathOf(first.id)), repo.deletedPaths)
            assertFalse(firstTake.file.exists())
        }

    @Test
    fun `removing a pending voice deletes its file and its local recording`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val take = recording()
            coordinator.attach(take, userId)
            advanceUntilIdle()
            val voice = coordinator.pendingOrFail()
            assertTrue(take.file.exists())

            coordinator.remove()
            advanceUntilIdle()

            assertNull(coordinator.formVoice.value)
            assertFalse(coordinator.removesExisting)
            assertEquals(listOf(pathOf(voice.id)), repo.deletedPaths)
            assertFalse(take.file.exists())
        }

    // ---- Cancel ----

    @Test
    fun `cancelling deletes a pending upload but never an existing note`() =
        runTest {
            // A pending upload goes: its Storage file and its local recording.
            val pendingRepo = FakeVoiceRepository()
            val pending = coordinator(pendingRepo)
            val take = recording()
            pending.attach(take, userId)
            advanceUntilIdle()
            val voice = pending.pendingOrFail()

            pending.cancelAndCleanup()
            advanceUntilIdle()

            assertNull(pending.formVoice.value)
            assertEquals(listOf(pathOf(voice.id)), pendingRepo.deletedPaths)
            assertFalse(take.file.exists())

            // An existing note stays, even one the form detached or replaced.
            val repo = FakeVoiceRepository()
            val saved = note()
            coordinator(repo, saved).cancelAndCleanup()

            val detaching = coordinator(repo, saved)
            detaching.remove()
            detaching.cancelAndCleanup()
            // A save that never happened has nothing to purge: the list went with the cancel.
            detaching.beginCommit()
            detaching.completeCommit()

            val replacing = coordinator(repo, saved)
            replacing.attach(recording(), userId)
            advanceUntilIdle()
            replacing.cancelAndCleanup()
            replacing.beginCommit()
            replacing.completeCommit()
            advanceUntilIdle()

            assertFalse(repo.deletedPaths.contains(saved.storagePath))
        }

    @Test
    fun `a recording uploading when the form is cancelled deletes its late upload`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            var uploadedId: String? = null
            repo.onUpload = { id ->
                uploadedId = id
                coordinator.cancelAndCleanup()
            }

            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            val id = uploadedId ?: error("the upload never ran")
            assertNull(coordinator.formVoice.value)
            assertTrue(repo.deletedPaths.contains(pathOf(id)))
        }

    @Test
    fun `an upload whose scope is cancelled still cleans up after a cancelled form`() =
        runTest {
            val repo = FakeVoiceRepository()
            val uploadScope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            val coordinator = coordinator(repo, scope = uploadScope)
            val gate = CompletableDeferred<Unit>()
            repo.onUpload = { gate.await() }

            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            val id = coordinator.pendingOrFail().id

            // The screen goes: its scope stops the upload, and the form is cancelled on the way out.
            coordinator.cancelAndCleanup()
            uploadScope.cancel()
            advanceUntilIdle()

            // Once from the cancel, once from the upload that found its voice gone.
            assertEquals(listOf(pathOf(id), pathOf(id)), repo.deletedPaths)
        }

    @Test
    fun `a form cancelled after its upload scope went deletes the object`() =
        runTest {
            val repo = FakeVoiceRepository()
            val uploadScope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            val coordinator = coordinator(repo, scope = uploadScope)
            val gate = CompletableDeferred<Unit>()
            repo.onUpload = { gate.await() }

            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            val id = coordinator.pendingOrFail().id

            // The scope stops the upload while the form still holds the voice: nothing is deleted yet.
            uploadScope.cancel()
            advanceUntilIdle()
            assertTrue(repo.deletedPaths.isEmpty())

            coordinator.cancelAndCleanup()
            advanceUntilIdle()
            assertEquals(listOf(pathOf(id)), repo.deletedPaths)
        }

    // ---- The save ----

    /** Records a take and lets its upload finish, so a save has something to send. */
    private fun TestScope.uploaded(
        coordinator: VoiceUploadCoordinator,
        take: RecordedVoice = recording(),
    ): AttachedVoice {
        coordinator.attach(take, userId)
        advanceUntilIdle()
        return coordinator.pendingOrFail()
    }

    @Test
    fun `completing the save turns the uploaded voice into the saved note and discards the recording`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val take = recording(durationMs = 6_000)
            val voice = uploaded(coordinator, take)

            coordinator.beginCommit()
            coordinator.completeCommit()

            assertEquals(FormVoice.Existing(VoiceNote(voice.id, pathOf(voice.id), 6_000)), coordinator.formVoice.value)
            assertNull(coordinator.payloadVoice)
            assertFalse(coordinator.removesExisting)
            assertFalse(coordinator.isUploading || coordinator.hasFailed)
            assertNull(coordinator.localPlaybackFile)
            assertFalse(take.file.exists())
            assertTrue(repo.deletedPaths.isEmpty())
        }

    @Test
    fun `cancelling after the save deletes nothing a saved moment references`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            uploaded(coordinator, recording())
            coordinator.beginCommit()
            coordinator.completeCommit()

            coordinator.cancelAndCleanup()
            advanceUntilIdle()

            assertTrue(repo.deletedPaths.isEmpty())
        }

    @Test
    fun `removing the voice after the save is a detach that deletes after the next save`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val voice = uploaded(coordinator, recording())
            coordinator.beginCommit()
            coordinator.completeCommit()

            coordinator.remove()
            advanceUntilIdle()
            assertTrue(repo.deletedPaths.isEmpty())
            assertTrue(coordinator.removesExisting)

            coordinator.beginCommit()
            coordinator.completeCommit()
            assertEquals(listOf(pathOf(voice.id)), repo.deletedPaths)
        }

    @Test
    fun `a new recording after the save queues the saved note for the next commit`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val firstTake = recording()
            val first = uploaded(coordinator, firstTake)
            coordinator.beginCommit()
            coordinator.completeCommit()

            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertTrue(repo.deletedPaths.isEmpty())
            assertFalse(coordinator.removesExisting)
            assertNotEquals(first.id, coordinator.pendingOrFail().id)

            coordinator.beginCommit()
            coordinator.completeCommit()
            assertEquals(listOf(pathOf(first.id)), repo.deletedPaths)
        }

    @Test
    fun `cancelling a new recording after the save deletes only that recording`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val saved = uploaded(coordinator, recording())
            coordinator.beginCommit()
            coordinator.completeCommit()

            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            val replacement = coordinator.pendingOrFail()
            assertEquals(AttachedVoice.UploadState.UPLOADED, replacement.state)
            assertTrue(repo.deletedPaths.isEmpty())

            coordinator.cancelAndCleanup()
            advanceUntilIdle()

            assertEquals(listOf(pathOf(replacement.id)), repo.deletedPaths)
            assertFalse(repo.deletedPaths.contains(pathOf(saved.id)))
            assertNull(coordinator.formVoice.value)

            // The detached list went with the cancel: a later commit deletes nothing more.
            coordinator.beginCommit()
            coordinator.completeCommit()
            assertEquals(listOf(pathOf(replacement.id)), repo.deletedPaths)
        }

    @Test
    fun `completing the save while the upload runs changes nothing`() =
        runTest {
            val coordinator = coordinator(FakeVoiceRepository())
            coordinator.attach(recording(), userId)
            assertTrue(coordinator.isUploading)

            coordinator.completeCommit()

            assertTrue(coordinator.isUploading)
            assertNotNull(coordinator.pending())
            advanceUntilIdle()
            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
        }

    @Test
    fun `completing the save does nothing for a failed voice or an existing note`() =
        runTest {
            val saved = note()
            val existing = coordinator(FakeVoiceRepository(), saved)
            existing.completeCommit()
            assertEquals(FormVoice.Existing(saved), existing.formVoice.value)

            val repo = FakeVoiceRepository()
            repo.uploadResults += listOf(IOException("a"), IOException("b"))
            val failed = coordinator(repo)
            failed.attach(recording(), userId)
            advanceUntilIdle()
            failed.completeCommit()
            assertTrue(failed.hasFailed)
        }

    // ---- The commit lock ----

    @Test
    fun `while committing, attach, remove and cancel change nothing`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val take = recording()
            coordinator.attach(take, userId)
            advanceUntilIdle()
            val voice = coordinator.pendingOrFail()

            coordinator.beginCommit()
            val late = recording()
            coordinator.attach(late, userId)
            coordinator.remove()
            coordinator.cancelAndCleanup()
            advanceUntilIdle()

            assertEquals(voice, coordinator.pendingOrFail())
            assertEquals(voice.id, coordinator.payloadVoice?.id)
            assertEquals(1, repo.uploads.size)
            assertTrue(repo.deletedPaths.isEmpty())
            assertTrue(take.file.exists())
            // The refused recording is the caller's: the coordinator never deletes what it did not take.
            assertTrue(late.file.exists())
        }

    @Test
    fun `a voice landing during the commit is not the saved one and is cleaned up on cancel`() =
        runTest {
            val repo = FakeVoiceRepository()
            val gate = CompletableDeferred<Unit>()
            repo.onUpload = { gate.await() }
            val coordinator = coordinator(repo)
            val take = recording()
            coordinator.attach(take, userId)
            advanceUntilIdle()
            val voice = coordinator.pendingOrFail()
            assertTrue(coordinator.isUploading)

            // The save began before this voice was uploaded, so it did not send it.
            coordinator.beginCommit()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
            coordinator.completeCommit()

            assertEquals(voice.id, coordinator.pendingOrFail().id)
            assertEquals(AttachedVoice.UploadState.UPLOADED, coordinator.pendingOrFail().state)
            assertTrue(repo.deletedPaths.isEmpty())

            coordinator.cancelAndCleanup()
            advanceUntilIdle()
            assertEquals(listOf(pathOf(voice.id)), repo.deletedPaths)
            assertFalse(take.file.exists())
        }

    @Test
    fun `an aborted commit leaves the replaced voice's file alone and the form as it was`() =
        runTest {
            val repo = FakeVoiceRepository()
            val saved = note()
            val coordinator = coordinator(repo, saved)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            val before = coordinator.formVoice.value

            coordinator.beginCommit()
            coordinator.abortCommit()
            advanceUntilIdle()

            assertEquals(before, coordinator.formVoice.value)
            assertTrue(repo.deletedPaths.isEmpty())
            assertFalse(coordinator.removesExisting)
            assertNotNull(coordinator.payloadVoice)

            // The form is open again: another try goes through, and the old file is still the save's to purge.
            coordinator.beginCommit()
            coordinator.completeCommit()
            assertEquals(listOf(saved.storagePath), repo.deletedPaths)
        }

    @Test
    fun `an aborted commit reopens the form to a new recording`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            val first = coordinator.pendingOrFail()

            coordinator.beginCommit()
            coordinator.abortCommit()
            coordinator.attach(recording(), userId)
            advanceUntilIdle()

            assertNotEquals(first.id, coordinator.pendingOrFail().id)
            assertEquals(listOf(pathOf(first.id)), repo.deletedPaths)
        }

    // ---- A restored draft ----

    @Test
    fun `a restored draft voice is a pending, uploaded voice with no local file`() =
        runTest {
            val coordinator = coordinator(FakeVoiceRepository())
            val id = "02886352-41ed-44fd-85d9-4211eefaffa3"

            coordinator.restoreUploaded(id, pathOf(id), 8_000)

            assertEquals(
                FormVoice.Pending(AttachedVoice(id, pathOf(id), null, 8_000, AttachedVoice.UploadState.UPLOADED)),
                coordinator.formVoice.value,
            )
            assertFalse(coordinator.isUploading || coordinator.hasFailed)
            assertNull(coordinator.localPlaybackFile)
            assertEquals(VoiceSavePayload(id, pathOf(id), 8_000), coordinator.payloadVoice)
        }

    @Test
    fun `leaving without saving deletes a restored voice's stored file`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            val id = "02886352-41ed-44fd-85d9-4211eefaffa3"
            coordinator.restoreUploaded(id, pathOf(id), 8_000)

            coordinator.cancelAndCleanup()
            advanceUntilIdle()

            assertNull(coordinator.formVoice.value)
            assertEquals(listOf(pathOf(id)), repo.deletedPaths)
        }

    @Test
    fun `restoring never replaces a voice the form already holds`() =
        runTest {
            val saved = note()
            val coordinator = coordinator(FakeVoiceRepository(), saved)

            coordinator.restoreUploaded("another", "u/another/voice.m4a", 1_000)

            assertEquals(FormVoice.Existing(saved), coordinator.formVoice.value)
        }

    // ---- Playback and seeding ----

    @Test
    fun `the pending recording is what plays locally`() =
        runTest {
            val coordinator = coordinator(FakeVoiceRepository())
            val take = recording()
            assertNull(coordinator.localPlaybackFile)

            coordinator.attach(take, userId)
            assertEquals(take.file, coordinator.localPlaybackFile)
        }

    @Test
    fun `seeding an existing voice shows it and seeding none clears it`() =
        runTest {
            val saved = note()
            val coordinator = coordinator(FakeVoiceRepository())
            coordinator.seedExisting(saved)
            assertEquals(FormVoice.Existing(saved), coordinator.formVoice.value)
            coordinator.seedExisting(null)
            assertNull(coordinator.formVoice.value)
        }

    @Test
    fun `an upload held in flight keeps the form blocking until it lands`() =
        runTest {
            val repo = FakeVoiceRepository()
            val gate = CompletableDeferred<Unit>()
            repo.onUpload = { gate.await() }
            val coordinator = coordinator(repo)

            coordinator.attach(recording(), userId)
            advanceUntilIdle()
            assertTrue(coordinator.isUploading)

            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(coordinator.isUploading || coordinator.hasFailed)
        }

    // ---- A save whose answer was lost ----

    /** The form still holds the take as pending, but the moment has it (F5). */
    @Test
    fun `a take a moment uses outlives its replacement, its removal and the discard`() =
        runTest {
            for (letGo in listOf<(VoiceUploadCoordinator) -> Unit>(
                { it.attach(recording(), userId) },
                { it.remove() },
                { it.cancelAndCleanup() },
            )) {
                val repo = FakeVoiceRepository()
                val coordinator = coordinator(repo)
                val used = uploaded(coordinator).id
                repo.momentOf = { id -> "moment-1".takeIf { id == used } }
                letGo(coordinator)
                advanceUntilIdle()
                assertTrue(repo.deletedPaths.isEmpty())
            }
        }

    @Test
    fun `a take keeps its file when nobody can say it is unused`() =
        runTest {
            val repo = FakeVoiceRepository()
            val coordinator = coordinator(repo)
            uploaded(coordinator)
            repo.momentOf = { throw IOException("offline") }
            coordinator.remove()
            advanceUntilIdle()
            assertTrue(repo.deletedPaths.isEmpty())
        }
}
