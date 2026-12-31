import Foundation
import os

/// One photo of a batch on its way to its own moment (F5, F6): it is read, it
/// uploads, then one `save_moment` with its date and nothing else. A photo that
/// fails keeps what it has, and the next attempt sends only what is missing.
@MainActor
final class BatchPhoto {
    struct Server {
        /// Who is signed in, asked at each attempt.
        var account: () -> UUID?
        var photos: PebbleSnapRepositoryProtocol
        var store: (UUID) -> KeepStore
    }

    /// The two JPEGs that are sent, and when the photo was taken. The bytes it was
    /// picked with are gone by then: twenty of them would not fit in memory.
    struct Picture: Sendable {
        let processed: ProcessedImage
        let takenAt: Date?
    }

    enum Failure: Error { case unreadable, notSignedIn }

    let id = UUID()
    private(set) var picture: Picture?

    private let load: () async -> Data?
    private let server: Server
    /// The account it was first sent for. Another one never gets it.
    private var owner: UUID?
    /// This photo's alone: reused for another, it would write over a lost moment.
    private var once: KeepOnce?
    private var isUploaded = false
    /// An upload left: Storage may hold a file.
    private var mayHaveFiles = false
    /// A save was not answered: a moment may use the files, now or in a while.
    private(set) var mayBeUsed = false
    private var isGoing = false
    private var isLeft = false
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "batch-photo")

    init(load: @escaping () async -> Data?, server: Server) {
        self.load = load
        self.server = server
    }

    // MARK: - Reading

    /// Loads, dates and shrinks it, once; nil when it cannot be read. A photo that
    /// is still in iCloud can take long: past `limit` it is given up on, and the
    /// next read asks again.
    @discardableResult
    func read(within limit: Duration = .seconds(60)) async -> Picture? {
        if let picture { return picture }
        guard let data = await loaded(within: limit) else {
            logger.warning("a photo of a batch gave no bytes")
            return nil
        }
        do {
            picture = try await Task.detached(priority: .userInitiated) {
                try autoreleasepool {
                    // Before the pipeline drops the metadata.
                    let takenAt = ExifCaptureDate.from(data)
                    let uti = ImageFormatValidator.uti(of: data) ?? ""
                    return Picture(processed: try ImagePipeline.process(data, uti: uti), takenAt: takenAt)
                }
            }.value
        } catch {
            logger.error("a photo of a batch could not be read: \(String(describing: error), privacy: .public)")
        }
        return picture
    }

    private func loaded(within limit: Duration) async -> Data? {
        await withCheckedContinuation { continuation in
            let answer = FirstAnswer(continuation)
            let loading = Task { answer.give(await load()) }
            answer.timer = Task {
                try? await Task.sleep(for: limit)
                guard !Task.isCancelled else { return }
                loading.cancel()
                answer.give(nil)
            }
        }
    }

    // MARK: - Keeping

    /// The id of its moment. An answer that never came is asked for once more
    /// before it counts as failed: a phone that was locked meanwhile has lost its
    /// connections, not the network.
    func keep(at date: Date) async throws -> UUID {
        isGoing = true
        defer {
            isGoing = false
            if isLeft { letGo() }
        }
        guard let picture = await read() else { throw Failure.unreadable }
        do {
            return try await send(picture, at: date)
        } catch where !isLeft && !(error is Failure) && WriteFailure(error) == .unanswered {
            logger.notice("a photo of a batch got no answer, asking again: \(error, privacy: .private)")
            return try await send(picture, at: date)
        }
    }

    private func send(_ picture: Picture, at date: Date) async throws -> UUID {
        guard let userId = server.account(), owner == nil || owner == userId else { throw Failure.notSignedIn }
        owner = userId
        if !isUploaded {
            mayHaveFiles = true
            try await server.photos.uploadProcessed(picture.processed, snapId: id, userId: userId)
            isUploaded = true
            // An upload takes time: the save is for the account the photo went up for.
            guard server.account() == userId else { throw Failure.notSignedIn }
        }
        let keep = once ?? KeepOnce(store: server.store(userId))
        once = keep
        do {
            let momentId = try await keep.save(payload(for: userId, at: date))
            // They are the moment's now.
            mayHaveFiles = false
            return momentId
        } catch {
            if WriteFailure(error) == .unanswered { mayBeUsed = true }
            throw error
        }
    }

    /// Its photo and its date: no name, nobody, and at Me as every new moment is.
    func payload(for userId: UUID, at date: Date) -> SaveMomentPayload {
        let snap = AttachedSnap(id: id, localThumb: Data(), state: .uploaded)
        var payload = SaveMomentPayload()
        payload.happenedAt = date
        payload.snaps = SaveMomentPayload.snaps(for: .pending(snap), userId: userId)
        return payload
    }

    // MARK: - Leaving

    /// No retry can come any more: what was uploaded for nothing goes, now or
    /// once the attempt under way has failed.
    func leave() {
        isLeft = true
        if !isGoing { letGo() }
    }

    /// Files a moment may use stay, for the orphan sweep to judge.
    private func letGo() {
        guard mayHaveFiles, !mayBeUsed, let owner else { return }
        mayHaveFiles = false
        Task { await server.photos.discardUnused(snapId: id, userId: owner) }
    }
}

/// Resumes once, with whichever answer comes first.
@MainActor
private final class FirstAnswer {
    var timer: Task<Void, Never>?
    private var continuation: CheckedContinuation<Data?, Never>?

    init(_ continuation: CheckedContinuation<Data?, Never>) { self.continuation = continuation }

    func give(_ data: Data?) {
        timer?.cancel()
        continuation?.resume(returning: data)
        continuation = nil
    }
}
