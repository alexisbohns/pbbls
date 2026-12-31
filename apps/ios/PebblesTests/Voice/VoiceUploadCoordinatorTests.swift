import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("VoiceUploadCoordinator")
struct VoiceUploadCoordinatorTests {

    private let userId = UUID()

    private func makeCoordinator(
        _ repo: FakeVoiceRepository,
        initialVoice: VoiceNote? = nil
    ) -> VoiceUploadCoordinator {
        VoiceUploadCoordinator(repo: repo, initialVoice: initialVoice, retryDelay: .milliseconds(1))
    }

    /// A recording with a real temp file, so deletions can be observed.
    private func makeRecording(durationMs: Int = 4_000) throws -> RecordedVoice {
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("test-voice-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        try Data("stub".utf8).write(to: url)
        return RecordedVoice(fileURL: url, durationMs: durationMs)
    }

    private func makeNote() -> VoiceNote {
        let id = UUID()
        let path = VoicePath.make(userId: userId, voiceId: id)
        return VoiceNote(id: id, storagePath: path, durationMs: 9_000)
    }

    private func exists(_ url: URL?) -> Bool {
        guard let url else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    private func pendingVoice(_ coordinator: VoiceUploadCoordinator) -> AttachedVoice? {
        if case .pending(let voice) = coordinator.formVoice { return voice }
        return nil
    }

    // MARK: - Upload

    @Test("a recording uploads and ends uploaded")
    func attachUploadsThenIsUploaded() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let recording = try makeRecording(durationMs: 7_500)

        coordinator.attach(recording, userId: userId)
        #expect(coordinator.isUploading)
        #expect(coordinator.isBlocking)
        await coordinator.settleUploads()

        let voice = try #require(pendingVoice(coordinator))
        #expect(voice.state == .uploaded)
        #expect(voice.localURL == recording.fileURL)
        #expect(!coordinator.isUploading)
        #expect(!coordinator.isBlocking)
        #expect(repo.uploads == [.upload(voiceId: voice.id, userId: userId)])

        let payload = try #require(coordinator.payloadVoice(userId: userId))
        #expect(payload.id == voice.id)
        #expect(payload.storagePath == VoicePath.make(userId: userId, voiceId: voice.id))
        #expect(payload.durationMs == 7_500)
    }

    @Test("the payload has no voice while the upload is running")
    func payloadVoiceIsNilWhileUploading() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)

        #expect(coordinator.payloadVoice(userId: userId) == nil)
        await coordinator.settleUploads()
        #expect(coordinator.payloadVoice(userId: userId) != nil)
    }

    @Test("an upload that fails twice blocks the save, and retry recovers")
    func failedUploadBlocksAndRetries() async throws {
        let repo = FakeVoiceRepository()
        repo.uploadResults = [.failure(FakeVoiceFailure(tag: "a")), .failure(FakeVoiceFailure(tag: "b"))]
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        #expect(coordinator.hasFailed)
        #expect(coordinator.isBlocking)
        #expect(!coordinator.isUploading)
        #expect(coordinator.payloadVoice(userId: userId) == nil)
        #expect(repo.uploads.count == 2)

        coordinator.retryCurrent(userId: userId)
        #expect(coordinator.isUploading)
        await coordinator.settleUploads()

        let voice = try #require(pendingVoice(coordinator))
        #expect(voice.state == .uploaded)
        #expect(!coordinator.isBlocking)
        #expect(coordinator.payloadVoice(userId: userId) != nil)
        // The same id both times: a retry never mints a new path.
        #expect(Set(repo.uploads).count == 1)
        #expect(repo.uploads.count == 3)
    }

    @Test("a retry that finds the object already stored counts as uploaded")
    func alreadyStoredAfterALostResponseIsUploaded() async throws {
        let repo = FakeVoiceRepository()
        repo.uploadResults = [
            .failure(URLError(.timedOut)),
            .failure(VoiceUploadError.alreadyExists)
        ]
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        let voice = try #require(pendingVoice(coordinator))
        #expect(voice.state == .uploaded)
        #expect(!coordinator.hasFailed)
        #expect(coordinator.payloadVoice(userId: userId) != nil)
        #expect(repo.uploads.count == 2)
        #expect(repo.deletedPaths.isEmpty)
    }

    @Test("a manual retry that finds the object already stored recovers")
    func manualRetryAfterALandedUploadRecovers() async throws {
        let repo = FakeVoiceRepository()
        repo.uploadResults = [.failure(URLError(.timedOut)), .failure(URLError(.timedOut))]
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()
        #expect(coordinator.hasFailed)

        repo.uploadResults = [.failure(VoiceUploadError.alreadyExists)]
        coordinator.retryCurrent(userId: userId)
        await coordinator.settleUploads()

        #expect(pendingVoice(coordinator)?.state == .uploaded)
        #expect(coordinator.payloadVoice(userId: userId) != nil)
    }

    @Test("a voice replaced during the retry delay is not retried")
    func supersededVoiceIsNotRetried() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let second = try makeRecording(durationMs: 2_000)
        var firstId: UUID?
        repo.uploadResults = [.failure(FakeVoiceFailure(tag: "first"))]
        repo.onUpload = { [userId] id in
            repo.onUpload = nil
            firstId = id
            coordinator.attach(second, userId: userId)
        }

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        let first = try #require(firstId)
        #expect(repo.uploads.filter { $0 == .upload(voiceId: first, userId: userId) }.count == 1)
        let current = try #require(pendingVoice(coordinator))
        #expect(current.id != first)
        #expect(current.state == .uploaded)
        // Whatever the failed attempt may have left behind goes.
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: first)])
    }

    @Test("the first failure is retried once by itself")
    func oneAutomaticRetry() async throws {
        let repo = FakeVoiceRepository()
        repo.uploadResults = [.failure(FakeVoiceFailure(tag: "a"))]
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        #expect(repo.uploads.count == 2)
        #expect(pendingVoice(coordinator)?.state == .uploaded)
    }

    @Test("retry does nothing unless the upload failed")
    func retryIsANoOpWhenNotFailed() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        coordinator.retryCurrent(userId: userId)
        await coordinator.settleUploads()
        #expect(repo.uploads.count == 1)
    }

    // MARK: - Existing note

    @Test("an untouched existing voice is not sent again")
    func payloadVoiceIsNilForAnUntouchedExistingVoice() {
        let note = makeNote()
        let coordinator = makeCoordinator(FakeVoiceRepository(), initialVoice: note)

        #expect(coordinator.formVoice == .existing(note))
        #expect(coordinator.payloadVoice(userId: userId) == nil)
        #expect(!coordinator.removedExisting)
        #expect(!coordinator.isBlocking)
    }

    @Test("replacing a saved note queues its path and deletes it only after the save")
    func replacingAnExistingNoteQueuesItsPath() async throws {
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let coordinator = makeCoordinator(repo, initialVoice: note)

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        let voice = try #require(pendingVoice(coordinator))
        #expect(voice.id != note.id)
        #expect(!coordinator.removedExisting)
        #expect(repo.deletedPaths.isEmpty)

        await coordinator.purgeDetached()
        #expect(repo.deletedPaths == [note.storagePath])

        await coordinator.purgeDetached()
        #expect(repo.deletedPaths == [note.storagePath])
    }

    @Test("detaching a saved note asks for removal and a new recording clears it")
    func detachExistingSetsRemovedExisting() async throws {
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let coordinator = makeCoordinator(repo, initialVoice: note)

        coordinator.detachExisting()
        #expect(coordinator.formVoice == nil)
        #expect(coordinator.removedExisting)
        #expect(repo.calls.isEmpty)

        coordinator.attach(try makeRecording(), userId: userId)
        #expect(!coordinator.removedExisting)
        await coordinator.settleUploads()

        await coordinator.purgeDetached()
        #expect(repo.deletedPaths == [note.storagePath])
    }

    @Test("removing the new recording after replacing a note still removes the note")
    func removingTheReplacementKeepsTheRemoval() async throws {
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let coordinator = makeCoordinator(repo, initialVoice: note)
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        await coordinator.removePending(userId: userId)

        #expect(coordinator.formVoice == nil)
        #expect(coordinator.removedExisting)
        #expect(!repo.deletedPaths.contains(note.storagePath))
    }

    @Test("detach does nothing for a pending voice")
    func detachIsANoOpForPending() async throws {
        let coordinator = makeCoordinator(FakeVoiceRepository())
        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        coordinator.detachExisting()
        #expect(pendingVoice(coordinator) != nil)
        #expect(!coordinator.removedExisting)
    }

    @Test("purging with nothing detached deletes nothing")
    func purgeDetachedIsANoOpWhenNothingWasDetached() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo, initialVoice: makeNote())

        await coordinator.purgeDetached()
        #expect(repo.calls.isEmpty)
    }

    // MARK: - Superseded and removed

    @Test("a recording replaced mid-upload deletes its file when the upload lands")
    func supersededRecordingDeletesItsLateUpload() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let second = try makeRecording(durationMs: 2_000)
        var firstId: UUID?
        repo.onUpload = { [userId] id in
            repo.onUpload = nil
            firstId = id
            coordinator.attach(second, userId: userId)
        }

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        let first = try #require(firstId)
        let current = try #require(pendingVoice(coordinator))
        #expect(current.id != first)
        #expect(current.state == .uploaded)
        #expect(current.durationMs == 2_000)
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: first)])
        #expect(coordinator.payloadVoice(userId: userId)?.id == current.id)
    }

    @Test("replacing an uploaded recording deletes the old file and its local copy")
    func replacingAnUploadedRecordingDeletesTheOldOne() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let firstRecording = try makeRecording()
        coordinator.attach(firstRecording, userId: userId)
        await coordinator.settleUploads()
        let first = try #require(pendingVoice(coordinator))

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        #expect(await repo.settles(first.id))
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: first.id)])
        #expect(!exists(firstRecording.fileURL))
    }

    @Test("removing a pending voice deletes its file and its local recording")
    func removePendingDeletesItsFileAndLocalRecording() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let recording = try makeRecording()
        coordinator.attach(recording, userId: userId)
        await coordinator.settleUploads()
        let voice = try #require(pendingVoice(coordinator))
        #expect(exists(recording.fileURL))

        await coordinator.removePending(userId: userId)

        #expect(coordinator.formVoice == nil)
        #expect(!coordinator.removedExisting)
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: voice.id)])
        #expect(!exists(recording.fileURL))
    }

    @Test("removing does nothing to a saved note")
    func removePendingIgnoresAnExistingNote() async {
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let coordinator = makeCoordinator(repo, initialVoice: note)

        await coordinator.removePending(userId: userId)

        #expect(coordinator.formVoice == .existing(note))
        #expect(repo.calls.isEmpty)
    }

    // MARK: - Cancel and discard

    @Test("cancelling deletes a pending upload but never an existing note")
    func cancelAndCleanupDeletesAPendingUploadButNeverAnExistingNote() async throws {
        // A pending upload goes: its Storage file and its local recording.
        let pendingRepo = FakeVoiceRepository()
        let pending = makeCoordinator(pendingRepo)
        let recording = try makeRecording()
        pending.attach(recording, userId: userId)
        await pending.settleUploads()
        let voice = try #require(pendingVoice(pending))

        await pending.cancelAndCleanup(userId: userId)

        #expect(pending.formVoice == nil)
        #expect(pendingRepo.deletedPaths == [VoicePath.make(userId: userId, voiceId: voice.id)])
        #expect(!exists(recording.fileURL))

        // An existing note stays, even one the form detached or replaced.
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let untouched = makeCoordinator(repo, initialVoice: note)
        await untouched.cancelAndCleanup(userId: userId)
        #expect(repo.calls.isEmpty)

        let detaching = makeCoordinator(repo, initialVoice: note)
        detaching.detachExisting()
        await detaching.cancelAndCleanup(userId: userId)
        await detaching.purgeDetached()
        #expect(repo.calls.isEmpty)

        let replacing = makeCoordinator(repo, initialVoice: note)
        replacing.attach(try makeRecording(), userId: userId)
        await replacing.settleUploads()
        await replacing.cancelAndCleanup(userId: userId)
        await replacing.purgeDetached()
        #expect(!repo.deletedPaths.contains(note.storagePath))
    }

    @Test("a recording uploading when the form is cancelled deletes its late upload")
    func cancelWhileUploadingDeletesTheLateUpload() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let userId = self.userId
        var uploadedId: UUID?
        repo.onUpload = { id in
            uploadedId = id
            await coordinator.cancelAndCleanup(userId: userId)
        }

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()

        let id = try #require(uploadedId)
        #expect(coordinator.formVoice == nil)
        #expect(repo.deletedPaths.contains(VoicePath.make(userId: userId, voiceId: id)))
    }

    @Test("discarding local files deletes the recording but keeps the voice")
    func discardLocalFilesKeepsTheUploadedVoice() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let recording = try makeRecording()
        coordinator.attach(recording, userId: userId)
        await coordinator.settleUploads()
        let before = try #require(pendingVoice(coordinator))

        coordinator.discardLocalFiles()

        let after = try #require(pendingVoice(coordinator))
        #expect(after.id == before.id)
        #expect(after.state == .uploaded)
        #expect(after.localURL == nil)
        #expect(!exists(recording.fileURL))
        #expect(repo.deletedPaths.isEmpty)
        #expect(coordinator.payloadVoice(userId: userId)?.id == before.id)
    }

    // MARK: - After the save

    private func savedCoordinator(
        _ repo: FakeVoiceRepository,
        initialVoice: VoiceNote? = nil,
        recording: RecordedVoice
    ) async throws -> (VoiceUploadCoordinator, AttachedVoice) {
        let coordinator = makeCoordinator(repo, initialVoice: initialVoice)
        coordinator.attach(recording, userId: userId)
        await coordinator.settleUploads()
        let voice = try #require(pendingVoice(coordinator))
        return (coordinator, voice)
    }

    @Test("marking saved turns the uploaded voice into the saved note")
    func markSavedMakesTheVoiceExisting() async throws {
        let repo = FakeVoiceRepository()
        let recording = try makeRecording(durationMs: 6_000)
        let (coordinator, voice) = try await savedCoordinator(repo, recording: recording)

        coordinator.markSaved(userId: userId)

        let expected = VoiceNote(
            id: voice.id,
            storagePath: VoicePath.make(userId: userId, voiceId: voice.id),
            durationMs: 6_000
        )
        #expect(coordinator.formVoice == .existing(expected))
        #expect(coordinator.payloadVoice(userId: userId) == nil)
        #expect(!coordinator.removedExisting)
        #expect(!coordinator.isBlocking)
        // The recording stays playable until it is discarded.
        #expect(coordinator.localPlaybackURL == recording.fileURL)
        #expect(exists(recording.fileURL))

        coordinator.discardLocalFiles()
        #expect(!exists(recording.fileURL))
        #expect(coordinator.localPlaybackURL == nil)
        #expect(coordinator.formVoice == .existing(expected))
    }

    @Test("cancelling after the save deletes nothing a saved moment references")
    func cancelAndCleanupAfterMarkSavedDeletesNothing() async throws {
        let repo = FakeVoiceRepository()
        let (coordinator, _) = try await savedCoordinator(repo, recording: try makeRecording())
        coordinator.markSaved(userId: userId)

        await coordinator.cancelAndCleanup(userId: userId)
        await coordinator.purgeDetached()

        #expect(repo.deletedPaths.isEmpty)
    }

    @Test("removing a pending voice after the save deletes nothing")
    func removePendingAfterMarkSavedDeletesNothing() async throws {
        let repo = FakeVoiceRepository()
        let (coordinator, voice) = try await savedCoordinator(repo, recording: try makeRecording())
        coordinator.markSaved(userId: userId)

        await coordinator.removePending(userId: userId)

        #expect(repo.deletedPaths.isEmpty)
        guard case .existing(let note) = coordinator.formVoice else {
            Issue.record("expected the saved note to stay")
            return
        }
        #expect(note.id == voice.id)

        // Removing a saved voice is a detach: no RPC, file after the next save.
        coordinator.detachExisting()
        #expect(coordinator.removedExisting)
        #expect(repo.deletedPaths.isEmpty)
        await coordinator.purgeDetached()
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: voice.id)])
    }

    @Test("a new recording after the save queues the saved note for the next purge")
    func attachAfterMarkSavedQueuesTheSavedNoteAsDetached() async throws {
        let repo = FakeVoiceRepository()
        let firstRecording = try makeRecording()
        let (coordinator, first) = try await savedCoordinator(repo, recording: firstRecording)
        coordinator.markSaved(userId: userId)

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()
        await Task.yield()

        let savedPath = VoicePath.make(userId: userId, voiceId: first.id)
        #expect(repo.deletedPaths.isEmpty)
        #expect(!exists(firstRecording.fileURL))
        #expect(!coordinator.removedExisting)
        let second = try #require(pendingVoice(coordinator))
        #expect(second.id != first.id)

        await coordinator.purgeDetached()
        #expect(repo.deletedPaths == [savedPath])
    }

    @Test("cancelling a new recording after the save deletes only that recording, never the saved note")
    func cancelAndCleanupAfterMarkSavedThenAttachNeverDeletesTheSavedNote() async throws {
        let repo = FakeVoiceRepository()
        let (coordinator, saved) = try await savedCoordinator(repo, recording: try makeRecording())
        coordinator.markSaved(userId: userId)

        coordinator.attach(try makeRecording(), userId: userId)
        await coordinator.settleUploads()
        let replacement = try #require(pendingVoice(coordinator))
        #expect(replacement.state == .uploaded)
        #expect(repo.deletedPaths.isEmpty)

        await coordinator.cancelAndCleanup(userId: userId)
        await Task.yield()

        let savedPath = VoicePath.make(userId: userId, voiceId: saved.id)
        let replacementPath = VoicePath.make(userId: userId, voiceId: replacement.id)
        #expect(repo.deletedPaths == [replacementPath])
        #expect(!repo.deletedPaths.contains(savedPath))
        #expect(coordinator.formVoice == nil)

        // The detached list went with the cancel: a later purge deletes nothing.
        await coordinator.purgeDetached()
        #expect(repo.deletedPaths == [replacementPath])
    }

    @Test("marking saved while the upload runs changes nothing")
    func markSavedWhileUploadingIsANoOp() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        coordinator.attach(try makeRecording(), userId: userId)
        #expect(coordinator.isUploading)

        coordinator.markSaved(userId: userId)

        #expect(coordinator.isUploading)
        #expect(pendingVoice(coordinator) != nil)
        await coordinator.settleUploads()
        #expect(pendingVoice(coordinator)?.state == .uploaded)
    }

    @Test("marking saved does nothing for a failed voice or an existing note")
    func markSavedIgnoresOtherStates() async throws {
        let note = makeNote()
        let existing = makeCoordinator(FakeVoiceRepository(), initialVoice: note)
        existing.markSaved(userId: userId)
        #expect(existing.formVoice == .existing(note))

        let repo = FakeVoiceRepository()
        repo.uploadResults = [.failure(FakeVoiceFailure(tag: "a")), .failure(FakeVoiceFailure(tag: "b"))]
        let failed = makeCoordinator(repo)
        failed.attach(try makeRecording(), userId: userId)
        await failed.settleUploads()
        failed.markSaved(userId: userId)
        #expect(failed.hasFailed)
    }

    // MARK: - Restoring a draft

    @Test("a restored draft voice is a pending, uploaded voice with no local file")
    func restoreUploadedSeedsAnUploadedPendingVoice() {
        let coordinator = makeCoordinator(FakeVoiceRepository())
        let id = UUID()

        coordinator.restoreUploaded(id: id, durationMs: 8_000)

        #expect(coordinator.formVoice == .pending(
            AttachedVoice(id: id, localURL: nil, durationMs: 8_000, state: .uploaded)
        ))
        #expect(!coordinator.isBlocking)
        #expect(coordinator.localPlaybackURL == nil)
        #expect(coordinator.payloadVoice(userId: userId)
            == SaveMomentPayload.Voice(id: id, storagePath: VoicePath.make(userId: userId, voiceId: id),
                                       durationMs: 8_000))
    }

    @Test("leaving without saving deletes a restored voice's stored file")
    func restoredVoiceIsCleanedUpOnCancel() async {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let id = UUID()
        coordinator.restoreUploaded(id: id, durationMs: 8_000)

        await coordinator.cancelAndCleanup(userId: userId)

        #expect(coordinator.formVoice == nil)
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: id)])
    }

    @Test("restoring never replaces a voice the form already holds")
    func restoreUploadedKeepsAnExistingVoice() {
        let note = makeNote()
        let coordinator = makeCoordinator(FakeVoiceRepository(), initialVoice: note)

        coordinator.restoreUploaded(id: UUID(), durationMs: 1_000)

        #expect(coordinator.formVoice == .existing(note))
    }

    // MARK: - Kept once (F5)

    @Test("a voice whose save landed keeps its file, removed, replaced or cancelled")
    func aUsedVoiceKeepsItsFile() async throws {
        let remove: (VoiceUploadCoordinator) async throws -> Void = { await $0.removePending(userId: userId) }
        let cancel: (VoiceUploadCoordinator) async throws -> Void = { await $0.cancelAndCleanup(userId: userId) }
        let replace: (VoiceUploadCoordinator) async throws -> Void = {
            $0.attach(try makeRecording(), userId: userId)
            await $0.settleUploads()
        }
        for letGo in [remove, cancel, replace] {
            let repo = FakeVoiceRepository()
            let (coordinator, voice) = try await savedCoordinator(repo, recording: try makeRecording())
            repo.usedVoiceIds = [voice.id]

            try await letGo(coordinator)

            // The read ran, and found it used.
            #expect(await repo.settles(voice.id))
            #expect(repo.deletedPaths.isEmpty)
        }
    }

    @Test("a voice being saved keeps its file and its place, whatever closes meanwhile")
    func aVoiceBeingSavedIsLocked() async throws {
        // No row yet: a read would find the voice unused.
        let repo = FakeVoiceRepository()
        let recording = try makeRecording()
        let (coordinator, voice) = try await savedCoordinator(repo, recording: recording)
        let late = try makeRecording()

        coordinator.beginCommit()
        await coordinator.cancelAndCleanup(userId: userId)
        await coordinator.removePending(userId: userId)
        coordinator.attach(late, userId: userId)
        await coordinator.settleUploads()

        #expect(repo.deletedPaths.isEmpty)
        #expect(pendingVoice(coordinator)?.id == voice.id)
        #expect(exists(recording.fileURL))
        // Turned away: its recording has no other owner.
        #expect(!exists(late.fileURL))

        // Saved: the note is the moment's, and the form is open again.
        coordinator.markSaved(userId: userId)
        coordinator.detachExisting()
        #expect(coordinator.removedExisting)
    }

    @Test("a saved note cannot be detached under a save, and what was detached before is still purged")
    func detachIsLockedWhileSaving() async throws {
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let kept = makeCoordinator(repo, initialVoice: note)
        kept.beginCommit()
        kept.detachExisting()
        #expect(kept.formVoice == .existing(note))

        let removed = makeCoordinator(repo, initialVoice: note)
        removed.detachExisting()
        removed.beginCommit()
        await removed.cancelAndCleanup(userId: userId)
        await removed.purgeDetached()
        #expect(repo.deletedPaths == [note.storagePath])
    }

    @Test("a save that fails lets the voice go again, once a read shows nobody uses it", arguments: [true, false])
    func aFailedSaveUnlocks(_ landed: Bool) async throws {
        let repo = FakeVoiceRepository()
        let (coordinator, voice) = try await savedCoordinator(repo, recording: try makeRecording())
        coordinator.beginCommit()
        await coordinator.cancelAndCleanup(userId: userId)
        if landed { repo.usedVoiceIds = [voice.id] }
        coordinator.abortCommit()
        #expect(coordinator.payloadVoice(userId: userId)?.id == voice.id)

        await coordinator.cancelAndCleanup(userId: userId)

        #expect(coordinator.formVoice == nil)
        #expect(repo.deletedPaths == (landed ? [] : [VoicePath.make(userId: userId, voiceId: voice.id)]))
    }
}
