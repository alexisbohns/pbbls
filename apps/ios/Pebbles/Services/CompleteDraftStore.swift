import Foundation
import Observation
import os

/// Device-local autosave for a half-finished Complete flow, one file per
/// moment (A3, spec D7). Not offline support: no sync, no merge. The file
/// carries its owner; another account's file is deleted on read, and
/// `SignedOutPurge` clears them all.
@Observable
@MainActor
final class CompleteDraftStore {

    private let directory: URL
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "complete-drafts")

    convenience init() {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory())
        self.init(directory: base.appendingPathComponent("complete-drafts"))
    }

    init(directory: URL) {
        self.directory = directory
    }

    func load(momentId: UUID, ownerId: UUID) -> CompleteDraft? {
        let url = fileURL(for: momentId)
        guard let data = try? Data(contentsOf: url) else { return nil }
        let snapshot: CompleteDraftSnapshot
        do {
            snapshot = try JSONDecoder().decode(CompleteDraftSnapshot.self, from: data)
        } catch {
            logger.warning("discarding unreadable draft: \(error.localizedDescription, privacy: .private)")
            clear(momentId: momentId)
            return nil
        }
        guard snapshot.ownerId == ownerId else {
            logger.info("discarding a draft owned by another account")
            clear(momentId: momentId)
            return nil
        }
        guard snapshot.momentId == momentId else {
            logger.info("discarding a draft filed under another moment")
            clear(momentId: momentId)
            return nil
        }
        let draft = snapshot.draft
        guard !draft.isEmpty else {
            // Decodes but carries nothing we read: drift, not a draft.
            logger.info("discarding an empty draft")
            clear(momentId: momentId)
            return nil
        }
        return draft
    }

    func save(_ draft: CompleteDraft, momentId: UUID, ownerId: UUID) {
        guard !draft.isEmpty else {
            clear(momentId: momentId)
            return
        }
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            let snapshot = CompleteDraftSnapshot(ownerId: ownerId, momentId: momentId, draft: draft)
            try JSONEncoder().encode(snapshot).write(to: fileURL(for: momentId), options: .atomic)
        } catch {
            logger.error("draft write failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// Takes people out of a moment's draft once a write on the moment has dealt
    /// with them (F23). A draft that held nothing else goes.
    func forgetPeople(_ handled: Set<UUID>, momentId: UUID, ownerId: UUID) {
        guard var draft = load(momentId: momentId, ownerId: ownerId),
              draft.pendingSoulIds.contains(where: handled.contains) else { return }
        draft.pendingSoulIds.removeAll(where: handled.contains)
        save(draft, momentId: momentId, ownerId: ownerId)
    }

    func clear(momentId: UUID) {
        try? FileManager.default.removeItem(at: fileURL(for: momentId))
    }

    func clearAll() {
        try? FileManager.default.removeItem(at: directory)
    }

    private func fileURL(for momentId: UUID) -> URL {
        directory.appendingPathComponent("\(momentId.uuidString.lowercased()).json")
    }
}

/// The draft file of one moment, for as long as its flow is open. Every answer is
/// written as it is given: a kill loses none.
@MainActor
final class CompleteDraftKeeper {
    enum Reading: Equatable {
        /// Nobody is signed in yet: the file has not been read, so it must not be written.
        case notYet
        case nothing
        case draft(CompleteDraft)
    }

    let momentId: UUID
    private let store: CompleteDraftStore
    private let account: () -> UUID?
    /// Whose file was read. An answer given under one account never lands in another's.
    private var owner: UUID?

    init(store: CompleteDraftStore, momentId: UUID, account: @escaping () -> UUID?) {
        self.store = store
        self.momentId = momentId
        self.account = account
    }

    func read() -> Reading {
        guard let current = account() else { return .notYet }
        owner = current
        return store.load(momentId: momentId, ownerId: current).map(Reading.draft) ?? .nothing
    }

    func save(_ draft: CompleteDraft) {
        guard let owner, account() == owner else { return }
        store.save(draft, momentId: momentId, ownerId: owner)
    }

    func forget(_ people: Set<UUID>) {
        guard let owner, account() == owner else { return }
        store.forgetPeople(people, momentId: momentId, ownerId: owner)
    }

    func clear() {
        store.clear(momentId: momentId)
    }
}

/// The file body (A3): `complete_pebble`'s key names, unset keys omitted. A file of
/// a version that knew one emotion holds `emotion_id` instead of `emotion_ids`.
struct CompleteDraftSnapshot: Codable, Equatable {
    let ownerId: UUID
    let momentId: UUID
    var intensity: Int?
    var positiveness: Int?
    var emotionIds: [UUID]?
    var emotionId: UUID?
    var domainIds: [UUID]?
    var soulIds: [UUID]?
    var collectionIds: [UUID]?

    private enum CodingKeys: String, CodingKey {
        case intensity, positiveness
        case ownerId = "owner_id"
        case momentId = "moment_id"
        case emotionIds = "emotion_ids"
        case emotionId = "emotion_id"
        case domainIds = "domain_ids"
        case soulIds = "soul_ids"
        case collectionIds = "collection_ids"
    }

    init(ownerId: UUID, momentId: UUID, draft: CompleteDraft) {
        self.ownerId = ownerId
        self.momentId = momentId
        intensity = draft.intensity
        positiveness = draft.positiveness
        emotionIds = draft.emotionIds.isEmpty ? nil : draft.emotionIds
        domainIds = draft.domainIds.isEmpty ? nil : draft.domainIds
        soulIds = draft.pendingSoulIds.isEmpty ? nil : draft.pendingSoulIds
        collectionIds = draft.collectionId.map { [$0] }
    }

    var draft: CompleteDraft {
        var draft = CompleteDraft()
        // Only what the sentence can hold: a file may be older, or damaged.
        draft.intensity = intensity.flatMap { (1...3).contains($0) ? $0 : nil }
        draft.positiveness = positiveness.flatMap { (-1...1).contains($0) ? $0 : nil }
        let emotions = MomentPeople.merged(emotionIds ?? [emotionId].compactMap { $0 }, adding: [])
        draft.emotionIds = Array(emotions.prefix(CompleteDraft.emotionCap))
        draft.domainIds = Array(MomentPeople.merged(domainIds ?? [], adding: []).prefix(CompleteDraft.domainCap))
        draft.pendingSoulIds = MomentPeople.merged(soulIds ?? [], adding: [])
        draft.collectionId = collectionIds?.first
        return draft
    }
}
