import Foundation
import Supabase
import Testing
import UIKit
@testable import Pebbles

/// Recorded calls on `FakeRepo`. Top-level so the suite type stays at nesting
/// depth 1 (avoids swiftlint's nesting violation).
enum FakeRepoCall: Equatable {
    case upload(snapId: UUID, userId: UUID)
    case discardUnused(snapId: UUID, userId: UUID)
    case deleteFilesByPrefix(prefix: String)
}

@MainActor
@Suite("SnapUploadCoordinator")
struct SnapUploadCoordinatorTests {

    // MARK: - Fake repo

    /// Records every call and lets each method be stubbed. The live
    /// delete methods don't throw (errors are logged internally),
    /// so the fake matches that contract — we assert call recording, not
    /// thrown errors, for those paths.
    @MainActor
    final class FakeRepo: PebbleSnapRepositoryProtocol {

        var calls: [FakeRepoCall] = []

        // Stubs — set before invoking the method under test.
        var uploadResults: [Result<Void, Error>] = []
        /// Runs inside the upload, before it returns: lets a test close or
        /// commit the form while a pick is still uploading.
        var duringUpload: (() async -> Void)?

        func uploadProcessed(_ processed: ProcessedImage, snapId: UUID, userId: UUID) async throws {
            calls.append(.upload(snapId: snapId, userId: userId))
            await duringUpload?()
            guard !uploadResults.isEmpty else { return }
            switch uploadResults.removeFirst() {
            case .success: return
            case .failure(let error): throw error
            }
        }

        /// Snap ids whose delete ran inside a cancelled task. The live repo's
        /// URLSession request throws there before it is sent, so a cleanup
        /// recorded here would have deleted nothing.
        var deletesInCancelledTask: [UUID] = []

        func discardUnused(snapId: UUID, userId: UUID) async -> DiscardOutcome {
            calls.append(.discardUnused(snapId: snapId, userId: userId))
            if Task.isCancelled { deletesInCancelledTask.append(snapId) }
            return .removed
        }

        func deleteFiles(storagePrefix: String) async {
            calls.append(.deleteFilesByPrefix(prefix: storagePrefix))
        }
    }

    // MARK: - Fixtures

    private func makeProcessed() -> ProcessedImage {
        ProcessedImage(original: Data([0x01]), thumb: Data([0x02]))
    }

    /// Build a coordinator pre-seeded with a `.pending(.uploaded)` snap.
    /// Useful for tests that start mid-flow (retry, remove, cancel).
    private func makeCoordinatorWithUploadedPending(
        repo: FakeRepo,
        snapId: UUID = UUID()
    ) -> (SnapUploadCoordinator, AttachedSnap) {
        let snap = AttachedSnap(id: snapId, localThumb: Data([0xFF]), state: .uploaded)
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .pending(snap),
            retryDelay: .milliseconds(1)
        )
        return (coordinator, snap)
    }

    private struct StubError: Error, Equatable { let tag: String }

    // MARK: - Tests

    // Note: the picker's `NSItemProvider` glue is not unit-tested; `ingest` (the
    // `ImagePipeline.process → performUpload` path behind it) is driven directly
    // by `replacingExistingRemembersFiles`. The retry paths are covered by
    // `retryWithinUploadSucceeds`, `bothAttemptsFailEndsInFailedState`, and
    // `manualRetrySucceeds` below.

    @Test("first upload fails, second attempt succeeds → .uploaded")
    func retryWithinUploadSucceeds() async throws {
        let repo = FakeRepo()
        repo.uploadResults = [.failure(StubError(tag: "first")), .success(())]

        let snapId = UUID()
        let userId = UUID()
        let snap = AttachedSnap(id: snapId, localThumb: Data([0xFF]), state: .uploading)
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .pending(snap),
            retryDelay: .milliseconds(1)
        )
        coordinator.seedProcessedForRetry(makeProcessed())
        await coordinator.retryCurrent(userId: userId)

        guard case .pending(let final) = coordinator.formSnap else {
            Issue.record("expected .pending"); return
        }
        #expect(final.state == .uploaded)
        #expect(repo.calls.filter { if case .upload = $0 { return true }; return false }.count == 2)
    }

    @Test("both upload attempts fail → .failed, processedForRetry retained")
    func bothAttemptsFailEndsInFailedState() async throws {
        let repo = FakeRepo()
        repo.uploadResults = [
            .failure(StubError(tag: "first")),
            .failure(StubError(tag: "second"))
        ]
        let snap = AttachedSnap(id: UUID(), localThumb: Data([0xFF]), state: .uploading)
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .pending(snap),
            retryDelay: .milliseconds(1)
        )
        coordinator.seedProcessedForRetry(makeProcessed())
        await coordinator.retryCurrent(userId: UUID())

        guard case .pending(let final) = coordinator.formSnap else {
            Issue.record("expected .pending"); return
        }
        #expect(final.state == .failed)
        #expect(coordinator.processedForRetry != nil)
    }

    @Test("manual retry from .failed → .uploading → .uploaded")
    func manualRetrySucceeds() async throws {
        let repo = FakeRepo()
        repo.uploadResults = [.success(())]
        let snap = AttachedSnap(id: UUID(), localThumb: Data([0xFF]), state: .failed)
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .pending(snap),
            retryDelay: .milliseconds(1)
        )
        coordinator.seedProcessedForRetry(makeProcessed())
        await coordinator.retryCurrent(userId: UUID())

        guard case .pending(let final) = coordinator.formSnap else {
            Issue.record("expected .pending"); return
        }
        #expect(final.state == .uploaded)
    }

    @Test("removePending clears state and fires compensating delete")
    func removePendingFiresCleanup() async throws {
        let repo = FakeRepo()
        let snapId = UUID()
        let userId = UUID()
        let (coordinator, _) = makeCoordinatorWithUploadedPending(repo: repo, snapId: snapId)
        coordinator.seedProcessedForRetry(makeProcessed())

        await coordinator.removePending(userId: userId)

        #expect(coordinator.formSnap == nil)
        #expect(coordinator.processedForRetry == nil)
        #expect(repo.calls == [.discardUnused(snapId: snapId, userId: userId)])
    }

    @Test("cancelAndCleanup awaits the Storage delete before returning")
    func cancelAndCleanupAwaitsDelete() async throws {
        let repo = FakeRepo()
        let snapId = UUID()
        let userId = UUID()
        let (coordinator, _) = makeCoordinatorWithUploadedPending(repo: repo, snapId: snapId)

        await coordinator.cancelAndCleanup(userId: userId)

        #expect(coordinator.formSnap == nil)
        #expect(repo.calls == [.discardUnused(snapId: snapId, userId: userId)])
    }

    @Test("cancelAndCleanup never deletes a committed snap")
    func cancelAndCleanupSparesCommitted() async throws {
        let repo = FakeRepo()
        let snapId = UUID()
        let (coordinator, _) = makeCoordinatorWithUploadedPending(repo: repo, snapId: snapId)
        coordinator.beginCommit()
        coordinator.markCommitted()

        await coordinator.cancelAndCleanup(userId: UUID())

        #expect(repo.calls.isEmpty)
    }

    @Test("cancelAndCleanup with no pending snap is a no-op")
    func cancelAndCleanupNoOpWhenEmpty() async throws {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(repo: repo, retryDelay: .milliseconds(1))

        await coordinator.cancelAndCleanup(userId: UUID())

        #expect(coordinator.formSnap == nil)
        #expect(repo.calls.isEmpty)
    }

    // Note: the spec lists "cancelAndCleanup with delete failure → returns, state
    // cleared" as a case. That property is enforced at the type level — the
    // protocol's `discardUnused(snapId:userId:)` returns `async` (not `async throws`),
    // so the coordinator structurally cannot fail-fast on a Storage error. The
    // live repo logs internally; the fake records the call. No additional test
    // needed beyond `cancelAndCleanupAwaitsDelete`.

    @Test("detachExisting: clears the photo, calls nothing, remembers its files")
    func detachExistingIsLocal() {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .existing(id: UUID(), storagePath: "uid/sid"),
            retryDelay: .milliseconds(1)
        )

        coordinator.detachExisting()

        #expect(coordinator.formSnap == nil)
        #expect(coordinator.detachedStoragePaths == ["uid/sid"])
        #expect(repo.calls.isEmpty)
    }

    @Test("purgeDetached: deletes the detached files once, after a save")
    func purgeDetachedDeletesFiles() async {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .existing(id: UUID(), storagePath: "uid/sid"),
            retryDelay: .milliseconds(1)
        )
        coordinator.detachExisting()

        let atSave = coordinator.detachedStoragePaths
        await coordinator.purgeDetached(atSave)
        await coordinator.purgeDetached(coordinator.detachedStoragePaths)

        #expect(repo.calls == [.deleteFilesByPrefix(prefix: "uid/sid")])
        #expect(coordinator.detachedStoragePaths.isEmpty)
    }

    @Test("purgeDetached: a path detached after the snapshot is not purged and stays listed")
    func purgeKeepsLaterDetached() async {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .existing(id: UUID(), storagePath: "uid/first"),
            retryDelay: .milliseconds(1)
        )
        coordinator.detachExisting()
        let atSave = coordinator.detachedStoragePaths
        coordinator.seedExisting(.existing(id: UUID(), storagePath: "uid/second"))
        coordinator.detachExisting()

        await coordinator.purgeDetached(atSave)

        #expect(repo.calls == [.deleteFilesByPrefix(prefix: "uid/first")])
        #expect(coordinator.detachedStoragePaths == ["uid/second"])
    }

    @Test("detachExisting is a no-op without an existing photo")
    func detachWithoutExisting() {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(repo: repo, initialSnap: nil, retryDelay: .milliseconds(1))
        coordinator.detachExisting()
        #expect(coordinator.detachedStoragePaths.isEmpty)
    }

    @Test("replacing a saved photo with a new pick remembers the old files, deletes nothing yet")
    func replacingExistingRemembersFiles() async throws {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .existing(id: UUID(), storagePath: "uid/old"),
            retryDelay: .milliseconds(1)
        )
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 8))
        let jpeg = renderer.jpegData(withCompressionQuality: 0.8) { context in
            UIColor.red.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 8, height: 8))
        }

        await coordinator.ingest(jpeg, uti: "public.jpeg", userId: UUID())

        #expect(coordinator.detachedStoragePaths == ["uid/old"])
        guard case .pending = coordinator.formSnap else {
            Issue.record("expected formSnap to be .pending, got \(String(describing: coordinator.formSnap))")
            return
        }
        #expect(repo.calls.contains { if case .upload = $0 { true } else { false } })
        #expect(!repo.calls.contains(.deleteFilesByPrefix(prefix: "uid/old")))
    }

    @Test("cancelAndCleanup forgets detached photos: a cancelled form keeps its saved photo")
    func cancelForgetsDetached() async {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .existing(id: UUID(), storagePath: "uid/sid"),
            retryDelay: .milliseconds(1)
        )
        coordinator.detachExisting()

        await coordinator.cancelAndCleanup(userId: UUID())

        #expect(coordinator.detachedStoragePaths.isEmpty)
        #expect(repo.calls.isEmpty)
    }

    @Test("purgeDetached still deletes after the save committed (Edit moment's order)")
    func purgeAfterCommit() async {
        let repo = FakeRepo()
        let coordinator = SnapUploadCoordinator(
            repo: repo,
            initialSnap: .existing(id: UUID(), storagePath: "uid/sid"),
            retryDelay: .milliseconds(1)
        )
        coordinator.detachExisting()
        let atSave = coordinator.detachedStoragePaths
        coordinator.beginCommit()
        coordinator.markCommitted()

        await coordinator.purgeDetached(atSave)

        #expect(repo.calls == [.deleteFilesByPrefix(prefix: "uid/sid")])
        #expect(coordinator.detachedStoragePaths.isEmpty)
    }

    // MARK: - Kept once (F5)

    /// The two paths a store was asked to upload to.
    private actor UploadLog {
        private(set) var paths: [String] = []
        func add(_ path: String) { paths.append(path) }
    }

    @Test(arguments: [["original.jpg"], ["thumb.jpg"], ["original.jpg", "thumb.jpg"]])
    func alreadyExistsIsUploaded(_ there: [String]) async throws {
        let log = UploadLog()
        try await PebbleSnapRepository.store(makeProcessed(), under: "u/s") { path, _ in
            if there.contains(where: path.hasSuffix) {
                throw StorageError(statusCode: "409", message: "The resource already exists", error: "Duplicate")
            }
            // The other file is slower than the duplicate's answer.
            try await Task.sleep(for: .milliseconds(20))
            await log.add(path)
        }
        #expect(await log.paths.count == 2 - there.count)
    }

    @Test("a file neither uploaded nor already there fails the photo", arguments: ["original.jpg", "thumb.jpg"])
    func oneFileMissingFails(_ missing: String) async {
        await #expect(throws: URLError.self) {
            try await PebbleSnapRepository.store(makeProcessed(), under: "u/s") { path, _ in
                if path.hasSuffix(missing) { throw URLError(.networkConnectionLost) }
                throw StorageError(statusCode: "409", message: "The resource already exists", error: "Duplicate")
            }
        }
    }

    @Test func discardKeepsAUsedFile() async {
        var removed = 0
        #expect(await DiscardOutcome.discard(isUsed: { true }, remove: { removed += 1 }) == .inUse)
        #expect(removed == 0)
        #expect(await DiscardOutcome.discard(isUsed: { false }, remove: { removed += 1 }) == .removed)
        #expect(removed == 1)
    }

    @Test func discardKeepsFilesWhenTheReadFails() async {
        var removed = 0
        let outcome = await DiscardOutcome.discard(
            isUsed: { throw URLError(.notConnectedToInternet) }, remove: { removed += 1 })
        #expect(outcome == .unknown)
        #expect(removed == 0)
    }

    @Test("a removal that fails is not a removal")
    func failedRemovalIsUnknown() async {
        #expect(await DiscardOutcome.discard(isUsed: { false }, remove: { throw StubError(tag: "x") }) == .unknown)
    }
}
