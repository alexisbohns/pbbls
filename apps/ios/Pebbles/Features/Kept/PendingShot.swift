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
/// until the save is answered, so a kill then brings its page back.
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

    let media: Media
    @ObservationIgnored private let userId: UUID
    @ObservationIgnored private let takenAt: Date
    @ObservationIgnored private let momentId: UUID?
    @ObservationIgnored private let save: (SaveMomentPayload) async throws -> UUID
    @ObservationIgnored private let drafts: CaptureDraftStore?
    @ObservationIgnored private let background: BackgroundTime
    @ObservationIgnored private var running: Task<Void, Never>?
    @ObservationIgnored private var draft = DraftOnDisk.untouched
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "pending-shot")

    /// The page another moment left on disk, put back once this one is settled.
    private enum DraftOnDisk { case untouched, written(over: CaptureDraftSnapshot.Saved?) }

    init(_ media: Media, takenAt: Date, userId: UUID, onto momentId: UUID? = nil, drafts: CaptureDraftStore?,
         background: BackgroundTime = .live, save: @escaping (SaveMomentPayload) async throws -> UUID) {
        self.media = media
        self.takenAt = Date(timeIntervalSince1970: takenAt.timeIntervalSince1970.rounded(.down))
        self.userId = userId
        self.momentId = momentId
        self.drafts = drafts
        self.background = background
        self.save = save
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

    /// Lets it go. Not while it is being sent: the save would own the file. Its
    /// files are deleted only once a read shows no moment uses them.
    func discard() async {
        guard state == .failed else { return }
        state = .discarded
        forgetDraft()
        let end = background.begin()
        defer { end() }
        switch media {
        case .photo(_, let snaps): await snaps.cancelAndCleanup(userId: userId)
        case .voice(_, let voices): await voices.cancelAndCleanup(userId: userId)
        }
    }

    func finished() async { await running?.value }

    var isFailed: Bool { state == .failed }

    /// The photo, for its page.
    var photo: UIImage? {
        if case .photo(let image, _) = media { return image }
        return nil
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
        await upload()
        guard let payload = payload() else {
            logger.error("a shot did not upload; nothing saved")
            return fail(uploadMessage)
        }
        beginCommit()
        writeDraft(payload)
        do {
            let id = try await save(payload)
            markKept()
            forgetDraft()
            sent = payload
            state = .kept(id)
        } catch {
            logger.error("save_moment of a shot failed: \(error.localizedDescription, privacy: .private)")
            // The draft stays: the moment may be there.
            abortCommit()
            fail(momentId == nil ? userMessageForKeepError(error) : userMessageForMomentWriteError(error))
        }
    }

    private func fail(_ message: String) {
        self.message = message
        state = .failed
    }

    private func upload() async {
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
    private func payload() -> SaveMomentPayload? {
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

    private func markKept() {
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

    // MARK: - The reference on disk

    /// The page as a kill would bring it back: this photo or voice, uploaded,
    /// at its date. Words another unsaved page left on disk stay in the file.
    /// Never for a voice on a moment that exists: restored, it would make another.
    private func writeDraft(_ payload: SaveMomentPayload) {
        guard let drafts, momentId == nil else { return }
        let before: CaptureDraftSnapshot.Saved?
        if case .written(let over) = draft { before = over } else { before = drafts.load(ownerId: userId) }
        var saved = before ?? CaptureDraftSnapshot.Saved(draft: CaptureDraft(), hasEditedDate: false)
        if !saved.hasEditedDate { saved.draft.happenedAt = takenAt }
        if let snap = payload.snaps?.first { saved.snap = .init(id: snap.id, storagePath: snap.storagePath) }
        if let voice = payload.voice {
            saved.voice = .init(id: voice.id, storagePath: voice.storagePath, durationMs: voice.durationMs)
        }
        drafts.save(saved, ownerId: userId)
        draft = .written(over: before)
    }

    private func forgetDraft() {
        guard let drafts, case .written(let before) = draft else { return }
        if let before { drafts.save(before, ownerId: userId) } else { drafts.clear(ownerId: userId) }
        draft = .untouched
    }
}
