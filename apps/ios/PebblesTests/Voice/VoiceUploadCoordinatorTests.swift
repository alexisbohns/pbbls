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
        await Task.yield()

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

    @Test("cancelling deletes a pending upload")
    func cancelAndCleanupDeletesAPendingUpload() async throws {
        let repo = FakeVoiceRepository()
        let coordinator = makeCoordinator(repo)
        let recording = try makeRecording()
        coordinator.attach(recording, userId: userId)
        await coordinator.settleUploads()
        let voice = try #require(pendingVoice(coordinator))

        await coordinator.cancelAndCleanup(userId: userId)

        #expect(coordinator.formVoice == nil)
        #expect(repo.deletedPaths == [VoicePath.make(userId: userId, voiceId: voice.id)])
        #expect(!exists(recording.fileURL))
    }

    @Test("cancelling never deletes a saved note, even one the form detached")
    func cancelAndCleanupNeverDeletesAnExistingNote() async throws {
        let repo = FakeVoiceRepository()
        let note = makeNote()
        let coordinator = makeCoordinator(repo, initialVoice: note)

        await coordinator.cancelAndCleanup(userId: userId)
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
}
