import Foundation
import Observation
import UIKit
import os

/// Time to finish while the app is off screen. The live one is
/// `UIApplication`'s; what it returns ends it, and may be called twice.
struct BackgroundTime {
    var begin: @MainActor () -> (@MainActor () -> Void)

    static let live = BackgroundTime {
        var id = UIBackgroundTaskIdentifier.invalid
        let end: @MainActor () -> Void = {
            guard id != .invalid else { return }
            UIApplication.shared.endBackgroundTask(id)
            id = .invalid
        }
        id = UIApplication.shared.beginBackgroundTask(withName: "keep-moment") { MainActor.assumeIsolated(end) }
        return end
    }

    static let none = BackgroundTime { {} }
}

/// A photo just taken or a voice just recorded, kept at once for the person
/// alone (F5): it uploads, then one `save_moment`. When either fails the bytes
/// stay here until Retry or Discard. One instance per shot, with a `KeepOnce`
/// of its own behind `save`. With `momentId`, a voice goes on that moment.
///
/// A kill during the upload loses it. Once uploaded, its reference is on disk
/// until the save is answered, in a file of its own with what was sent: a kill
/// then brings its page back, and any other unsaved page stays as it was.
@Observable
@MainActor
final class PendingShot {
    enum Media {
        case photo(UIImage, SnapUploadCoordinator)
        case voice(RecordedVoice, VoiceUploadCoordinator)
    }

    enum State: Equatable { case sending, failed, kept(UUID), discarded }

    private(set) var state: State = .sending
    /// What is said of a failure; nil while it is being sent.
    private(set) var message: String?
    /// What was kept, for the page that follows.
    private(set) var sent: SaveMomentPayload?
    /// How the last save failed; nil for an upload.
    private(set) var failure: WriteFailure?
    /// A save was not answered: the moment may have it.
    private(set) var isUnsure = false
    /// The account it was sent under.
    private(set) var userId: UUID?

    let media: Media
    private var processed: UIImage?
    @ObservationIgnored private let account: () -> UUID?
    @ObservationIgnored private let takenAt: Date
    @ObservationIgnored private let momentId: UUID?
    @ObservationIgnored private let save: (SaveMomentPayload, UUID) async throws -> UUID
    @ObservationIgnored private let draft: CaptureDraftAutosaver?
    @ObservationIgnored private let background: BackgroundTime
    @ObservationIgnored private let say: @MainActor (String) -> Void
    @ObservationIgnored private var running: Task<Void, Never>?
    @ObservationIgnored private var attempted: SaveMomentPayload?
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "pending-shot")

    /// `account` is who is signed in, asked at each try. `draft` is the shot's own
    /// file; none for a voice on a moment that exists: restored, it would make another.
    init(_ media: Media, takenAt: Date, account: @escaping () -> UUID?, onto momentId: UUID? = nil,
         draft: CaptureDraftAutosaver? = nil, background: BackgroundTime = .live,
         say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) },
         save: @escaping (SaveMomentPayload, UUID) async throws -> UUID) {
        self.media = media
        self.takenAt = Date(timeIntervalSince1970: takenAt.timeIntervalSince1970.rounded(.down))
        self.account = account
        self.momentId = momentId
        self.draft = draft
        self.background = background
        self.say = say
        self.save = save
    }

    /// A moment by itself: kept once whatever the network does, with a file of
    /// its own for what was sent.
    convenience init(_ media: Media, takenAt: Date, account: @escaping () -> UUID?, drafts: CaptureDraftStore,
                     background: BackgroundTime = .live,
                     say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) },
                     store: @escaping (UUID) -> KeepStore) {
        let draft = CaptureDraftAutosaver(store: drafts, slot: .shot(UUID()), ownerId: account)
        draft.enabled = true
        var once: KeepOnce?
        self.init(media, takenAt: takenAt, account: account, draft: draft, background: background,
                  say: say) { payload, userId in
            let keep = once ?? KeepOnce(store: store(userId), onTrace: { draft.record($0) })
            once = keep
            return try await keep.save(payload)
        }
    }

    // MARK: - What can be done

    /// Uploads and keeps it, once. Waits for the end.
    func start() async {
        guard state == .sending, running == nil else { return await finished() }
        run()
        await finished()
    }

    /// From where it failed: the same photo, under the same id.
    func retry() async {
        guard state == .failed else { return await finished() }
        run()
        await finished()
    }

    /// Lets it go, at once. Nil, and nothing done, unless it failed: a save being
    /// sent owns the file. The task deletes its files, those in Storage only once
    /// a read shows no moment uses them.
    @discardableResult
    func discard() -> Task<Void, Never>? {
        guard state == .failed else { return nil }
        state = .discarded
        draft?.clear()
        let end = background.begin()
        return Task {
            defer { end() }
            switch media {
            case .photo(_, let snaps):
                if let userId { await snaps.cancelAndCleanup(userId: userId) }
            case .voice(let recorded, let voices):
                if let userId { await voices.cancelAndCleanup(userId: userId) }
                // Never uploaded, nothing else deletes it.
                try? FileManager.default.removeItem(at: recorded.fileURL)
            }
        }
    }

    /// The moment was read. With this voice on it, a save nobody answered had landed.
    func found(on moment: MomentDetail) {
        guard state == .failed, moment.id == momentId, let userId, let attempted, let voice = attempted.voice,
              moment.voice?.id == voice.id else { return }
        markKept(userId)
        message = nil
        sent = attempted
        state = .kept(moment.id)
    }

    func finished() async { await running?.value }

    var isFailed: Bool { state == .failed }

    /// The photo, for its page: the one that is sent, once it is ready.
    var photo: UIImage? {
        guard case .photo(let image, _) = media else { return nil }
        return processed ?? image
    }

    /// The recording's length, for its page.
    var durationMs: Int? {
        if case .voice(let recorded, _) = media { return recorded.durationMs }
        return nil
    }

    // MARK: - Sending

    private func run() {
        state = .sending
        message = nil
        running = Task {
            let end = background.begin()
            await send()
            running = nil
            end()
        }
    }

    private func send() async {
        // Its file is in the folder of who took it: nobody else sends it.
        guard let userId = account(), self.userId == nil || self.userId == userId else {
            logger.error("a shot without its user")
            return fail(MomentWriteError.notAuthenticated.userMessage)
        }
        self.userId = userId
        await upload(userId)
        guard account() == userId else {
            logger.error("the account changed while a shot went up; nothing saved")
            return fail(MomentWriteError.notAuthenticated.userMessage)
        }
        guard let payload = payload(userId) else {
            logger.error("a shot did not upload; nothing saved")
            return fail(uploadMessage)
        }
        beginCommit()
        attempted = payload
        failure = nil
        // Written to disk as the save leaves, with what it sends.
        draft?.schedule(page(payload))
        do {
            let id = try await save(payload, userId)
            markKept(userId)
            draft?.clear()
            sent = payload
            state = .kept(id)
        } catch {
            logger.error("save_moment of a shot failed: \(error.localizedDescription, privacy: .private)")
            // The draft stays: the moment may be there.
            abortCommit()
            failure = WriteFailure(error)
            if failure == .unanswered { isUnsure = true }
            fail(userMessageForKeepError(error))
        }
    }

    private func fail(_ message: String) {
        self.message = message
        state = .failed
        // The page of a moment that is gone says that instead.
        if momentId == nil || failure != .refused(.momentNotFound) { say(message) }
    }

    private func upload(_ userId: UUID) async {
        switch media {
        case .photo(let image, let snaps):
            if snaps.formSnap != nil {
                if snaps.hasFailed { await snaps.retryCurrent(userId: userId) }
                return
            }
            // Off the main thread: a full-size JPEG encode is long enough to hitch the UI.
            let data = await Task.detached(priority: .userInitiated) {
                image.jpegData(compressionQuality: 0.9)
            }.value
            if let data { await snaps.handleCaptured(data, userId: userId) }
            processed = snaps.processedForRetry.flatMap { UIImage(data: $0.original) }
        case .voice(let recorded, let voices):
            if voices.formVoice == nil {
                voices.attach(recorded, userId: userId)
            } else {
                voices.retryCurrent(userId: userId)
            }
            await voices.settleUploads()
        }
    }

    /// Nil until the file is in Storage. No name: it is given on the page that follows.
    private func payload(_ userId: UUID) -> SaveMomentPayload? {
        var payload = SaveMomentPayload()
        payload.id = momentId
        if momentId == nil { payload.happenedAt = takenAt }
        switch media {
        case .photo(_, let snaps):
            guard case .pending(let snap) = snaps.formSnap, snap.state == .uploaded else { return nil }
            payload.snaps = SaveMomentPayload.snaps(for: snaps.formSnap, userId: userId)
        case .voice(_, let voices):
            guard let voice = voices.payloadVoice(userId: userId) else { return nil }
            payload.voice = voice
        }
        return payload
    }

    private func beginCommit() {
        switch media {
        case .photo(_, let snaps): snaps.beginCommit()
        case .voice(_, let voices): voices.beginCommit()
        }
    }

    private func abortCommit() {
        switch media {
        case .photo(_, let snaps): snaps.abortCommit()
        case .voice(_, let voices): voices.abortCommit()
        }
    }

    private func markKept(_ userId: UUID) {
        switch media {
        case .photo(_, let snaps): snaps.markCommitted()
        case .voice(_, let voices):
            voices.markSaved(userId: userId)
            voices.discardLocalFiles()
        }
    }

    private var uploadMessage: String {
        switch media {
        case .photo: String(localized: "home.camera.uploadFailed")
        case .voice: String(localized: "Upload failed")
        }
    }

    /// The page as a kill would bring it back: this photo or voice, uploaded, at its date.
    private func page(_ payload: SaveMomentPayload) -> CaptureDraftSnapshot.Saved {
        var draft = CaptureDraft()
        draft.happenedAt = takenAt
        return CaptureDraftSnapshot.Saved(
            draft: draft, hasEditedDate: false,
            snap: payload.snaps?.first.map { .init(id: $0.id, storagePath: $0.storagePath) },
            voice: payload.voice.map { .init(id: $0.id, storagePath: $0.storagePath, durationMs: $0.durationMs) })
    }
}
