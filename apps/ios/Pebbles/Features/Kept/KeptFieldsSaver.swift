import Foundation
import Observation
import os

/// The name, the words and the date of a kept moment, saved as they are left.
/// One save at a time: text typed during one is sent after it, and only the
/// last. A failed save keeps the text, for the next `flush` to send. The rules
/// of `apps/web/lib/record/{kept,save-queue}.ts`.
@Observable
@MainActor
final class KeptFieldsSaver {
    struct Draft: Equatable {
        var name: String
        var words: String
        var happenedAt: Date
    }

    /// What the page shows.
    private(set) var draft: Draft
    private(set) var isSaving = false
    /// Why the last save failed, ready to show. The text is still here.
    private(set) var failure: String?
    /// A save found the moment deleted.
    private(set) var isGone = false
    /// The moment holds a photo or a voice, so it can go without a name.
    var hasMedia: Bool
    /// Moves when a save is sent and when it ends: a read begun before either
    /// may have been answered from before the save.
    @ObservationIgnored private(set) var writes = 0

    /// Told each time a save did not go through, unless the moment is gone.
    @ObservationIgnored var onFailure: (String) -> Void = { _ in }

    @ObservationIgnored private var held: Held
    /// Edited since the last save that worked.
    @ObservationIgnored private var unsaved: Draft?
    @ObservationIgnored private var running: Task<Bool, Never>?
    @ObservationIgnored private let save: (SaveMomentPayload) async throws -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "kept-fields")

    init(saved: MomentDetail, save: @escaping (SaveMomentPayload) async throws -> Void) {
        held = Held(saved)
        draft = Draft(name: saved.name ?? "", words: saved.description ?? "", happenedAt: saved.happenedAt)
        hasMedia = !saved.snaps.isEmpty || saved.voice != nil
        self.save = save
    }

    func edited(name: String, words: String, happenedAt: Date) {
        let next = Draft(name: name, words: words, happenedAt: happenedAt)
        guard next != draft else { return }
        draft = next
        unsaved = next
    }

    /// True once the last text is saved. False when its save failed.
    func flush() async -> Bool {
        if let running { return await running.value }
        guard unsaved != nil else { return true }
        isSaving = true
        let task = Task { await run() }
        running = task
        return await task.value
    }

    /// The page is left without its last text: nothing sends it any more.
    func giveUp() {
        unsaved = nil
        failure = nil
    }

    private func run() async -> Bool {
        defer {
            running = nil
            isSaving = false
        }
        while let sending = unsaved {
            unsaved = nil
            do {
                try await send(sending)
                failure = nil
            } catch {
                logger.error("save_moment of a kept moment failed: \(error.localizedDescription, privacy: .private)")
                failure = userMessageForMomentWriteError(error)
                if WriteFailure(error) == .refused(.momentNotFound) { isGone = true }
                // A newer text takes the failed one's place.
                guard unsaved != nil, !isGone else {
                    unsaved = unsaved ?? sending
                    if !isGone, let failure { onFailure(failure) }
                    return false
                }
            }
        }
        return true
    }

    private func send(_ draft: Draft) async throws {
        switch held.change(to: draft, hasMedia: hasMedia) {
        case .none:
            return
        case .empties:
            throw EmptiesMoment()
        case .save(let payload):
            // Unknown until the answer comes: a save whose answer is lost may have landed.
            if payload.name != nil { held.name = nil }
            if payload.description != nil { held.words = nil }
            if payload.happenedAt != nil { held.happenedAt = nil }
            writes += 1
            defer { writes += 1 }
            try await save(payload)
            held.name = draft.name
            held.words = draft.words
            held.happenedAt = draft.happenedAt
        }
    }

    /// The moment as just read. What was not touched here follows it; what was
    /// typed stays. `since` is `writes` when the read began.
    func adopt(_ fresh: MomentDetail, since: Int) {
        guard running == nil, since == writes else { return }
        let read = Held(fresh)
        // Only when it differs: a space just typed is not taken from under the finger.
        if held.holds(name: draft.name), !read.holds(name: draft.name) { draft.name = fresh.name ?? "" }
        if held.holds(words: draft.words), !read.holds(words: draft.words) { draft.words = fresh.description ?? "" }
        if held.holds(happenedAt: draft.happenedAt) { draft.happenedAt = fresh.happenedAt }
        held = read
        if case .none = read.change(to: draft, hasMedia: true) {
            unsaved = nil
            failure = nil
        } else {
            unsaved = draft
        }
    }

    /// Only what changed, so a field untouched here never undoes another
    /// device's edit, and never the photo nor the voice. Nil when nothing
    /// changed, or when it would leave a moment with nothing in it.
    static func payload(saved: MomentDetail, name: String, words: String, happenedAt: Date) -> SaveMomentPayload? {
        let change = Held(saved).change(to: Draft(name: name, words: words, happenedAt: happenedAt),
                                        hasMedia: !saved.snaps.isEmpty || saved.voice != nil)
        guard case .save(let payload) = change else { return nil }
        return payload
    }
}

/// The server's own answer to a moment left with nothing in it, without asking it.
private struct EmptiesMoment: LocalizedError {
    var errorDescription: String? { MomentWriteError.momentEmpty.rawValue }
}

/// What the server holds, as far as is known: nil is unknown, "" is none.
private struct Held {
    enum Change { case none, empties, save(SaveMomentPayload) }

    let id: UUID
    var name: String?
    var words: String?
    var happenedAt: Date?

    init(_ moment: MomentDetail) {
        id = moment.id
        name = moment.name ?? ""
        words = moment.description ?? ""
        happenedAt = moment.happenedAt
    }

    func holds(name: String) -> Bool { self.name?.trimmed == name.trimmed }
    func holds(words: String) -> Bool { self.words?.trimmed == words.trimmed }
    /// At whole seconds, as it is sent.
    func holds(happenedAt: Date) -> Bool {
        self.happenedAt.map(ISO8601Flexible.string(from:)) == ISO8601Flexible.string(from: happenedAt)
    }

    func change(to draft: KeptFieldsSaver.Draft, hasMedia: Bool) -> Change {
        var payload = SaveMomentPayload()
        if !holds(name: draft.name) { payload.name = draft.name.trimmed }
        if !holds(words: draft.words) { payload.description = draft.words.trimmed }
        if !holds(happenedAt: draft.happenedAt) {
            payload.happenedAt = Date(timeIntervalSince1970: draft.happenedAt.timeIntervalSince1970.rounded(.down))
        }
        guard payload != SaveMomentPayload() else { return .none }
        guard hasMedia || !draft.name.trimmed.isEmpty else { return .empties }
        payload.id = id
        return .save(payload)
    }
}

private extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}
