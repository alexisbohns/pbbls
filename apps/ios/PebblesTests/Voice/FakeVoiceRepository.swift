import Foundation
@testable import Pebbles

/// Recorded calls on `FakeVoiceRepository`. Top-level so the suites stay at
/// nesting depth 1 (swiftlint's nesting rule).
enum FakeVoiceCall: Hashable {
    case upload(voiceId: UUID, userId: UUID)
    case deleteFile(path: String)
}

struct FakeVoiceFailure: Error, Equatable { let tag: String }

/// Records every call and lets each method be stubbed.
@MainActor
final class FakeVoiceRepository: PebbleVoiceRepositoryProtocol {

    private(set) var calls: [FakeVoiceCall] = []

    /// One result per upload, in order; an empty queue means success.
    var uploadResults: [Result<Void, Error>] = []
    /// Runs inside an upload with the voice id, before it returns: lets a test
    /// act on the form while that upload is still in flight.
    var onUpload: ((UUID) async -> Void)?
    var signedURLResult: Result<URL, Error> = .success(URL(fileURLWithPath: "/tmp/signed.m4a"))
    private(set) var signedURLRequests: [String] = []

    var uploads: [FakeVoiceCall] { calls.filter { if case .upload = $0 { return true } else { return false } } }
    var deletedPaths: [String] {
        calls.compactMap { if case .deleteFile(let path) = $0 { return path } else { return nil } }
    }

    func upload(fileURL: URL, voiceId: UUID, userId: UUID) async throws {
        calls.append(.upload(voiceId: voiceId, userId: userId))
        await onUpload?(voiceId)
        guard !uploadResults.isEmpty else { return }
        if case .failure(let error) = uploadResults.removeFirst() { throw error }
    }

    func deleteFile(storagePath: String) async {
        calls.append(.deleteFile(path: storagePath))
    }

    /// Voices a moment holds: the row the live repository reads.
    var usedVoiceIds: Set<UUID> = []

    /// Voices whose read was made, and whatever followed from it done.
    private(set) var settledDiscards: [UUID] = []

    func discardUnused(voiceId: UUID, userId: UUID) async -> DiscardOutcome {
        let outcome = await DiscardOutcome.discard(
            isUsed: { usedVoiceIds.contains(voiceId) },
            remove: { await deleteFile(storagePath: VoicePath.make(userId: userId, voiceId: voiceId)) })
        settledDiscards.append(voiceId)
        return outcome
    }

    /// Lets a replaced voice go, on a task nobody holds: two seconds at most.
    func settles(_ voiceId: UUID) async -> Bool {
        for _ in 0..<1_000 where !settledDiscards.contains(voiceId) {
            try? await Task.sleep(for: .milliseconds(2))
        }
        return settledDiscards.contains(voiceId)
    }

    func signedURL(storagePath: String) async throws -> URL {
        signedURLRequests.append(storagePath)
        return try signedURLResult.get()
    }
}
