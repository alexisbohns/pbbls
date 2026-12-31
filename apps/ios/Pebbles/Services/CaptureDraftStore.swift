import Foundation
import Observation
import os

/// Device-local autosave for the unsaved moment page (record-flow D2): name,
/// words, when, whether the user set the date, and the uploaded snap's
/// reference so the page survives a process kill. Per owner, one file for the
/// page and one for each photo or voice kept at once, so none writes over
/// another; `SignedOutPurge` clears them all.
@Observable
@MainActor
final class CaptureDraftStore {
    /// Whose file it is: two moments never share one.
    enum Slot: Equatable {
        /// The page someone was writing.
        case page
        /// A photo or a voice kept at once.
        case shot(UUID)
    }

    private let directory: URL
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "capture-draft")

    convenience init() {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory())
        self.init(directory: base.appendingPathComponent("capture-draft"))
    }

    init(directory: URL) { self.directory = directory }

    func load(ownerId: UUID, _ slot: Slot = .page) -> CaptureDraftSnapshot.Saved? {
        guard let data = try? Data(contentsOf: fileURL(for: ownerId, slot)) else { return nil }
        do {
            let snapshot = try JSONDecoder().decode(CaptureDraftSnapshot.self, from: data)
            guard snapshot.ownerId == ownerId, !snapshot.saved.isEmpty else {
                clear(ownerId: ownerId, slot)
                return nil
            }
            return snapshot.saved
        } catch {
            logger.warning("discarding unreadable capture draft: \(error.localizedDescription, privacy: .private)")
            clear(ownerId: ownerId, slot)
            return nil
        }
    }

    func save(_ saved: CaptureDraftSnapshot.Saved, ownerId: UUID, _ slot: Slot = .page) {
        guard !saved.isEmpty else {
            clear(ownerId: ownerId, slot)
            return
        }
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            let snapshot = CaptureDraftSnapshot(ownerId: ownerId, saved: saved)
            try JSONEncoder().encode(snapshot).write(to: fileURL(for: ownerId, slot), options: .atomic)
        } catch {
            logger.error("capture draft write failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// What the next opening brings back: a photo or a voice first, the oldest
    /// one, and the page once none waits.
    func next(ownerId: UUID) -> (slot: Slot, saved: CaptureDraftSnapshot.Saved)? {
        let prefix = shotPrefix(ownerId)
        let names = (try? FileManager.default.contentsOfDirectory(atPath: directory.path)) ?? []
        let shots = names
            .filter { $0.hasPrefix(prefix) && $0.hasSuffix(".json") }
            .compactMap { UUID(uuidString: String($0.dropFirst(prefix.count).dropLast(5))) }
            .compactMap { id in load(ownerId: ownerId, .shot(id)).map { (slot: Slot.shot(id), saved: $0) } }
        return shots.min { $0.saved.draft.happenedAt < $1.saved.draft.happenedAt }
            ?? load(ownerId: ownerId).map { (.page, $0) }
    }

    func clear(ownerId: UUID, _ slot: Slot = .page) {
        try? FileManager.default.removeItem(at: fileURL(for: ownerId, slot))
    }

    func clearAll() { try? FileManager.default.removeItem(at: directory) }

    private func fileURL(for ownerId: UUID, _ slot: Slot) -> URL {
        let name = switch slot {
        case .page: ownerId.uuidString.lowercased()
        case .shot(let id): shotPrefix(ownerId) + id.uuidString.lowercased()
        }
        return directory.appendingPathComponent("\(name).json")
    }

    private func shotPrefix(_ ownerId: UUID) -> String { "\(ownerId.uuidString.lowercased())-shot-" }
}

/// The file body. `happened_at` at whole seconds (the standing timestamp rule).
struct CaptureDraftSnapshot: Codable, Equatable {
    typealias Snap = CaptureDraftSnap
    typealias Voice = CaptureDraftVoice

    struct Saved: Equatable {
        var draft: CaptureDraft
        var hasEditedDate: Bool
        var snap: Snap?
        var voice: Voice?
        /// The saves of this page nobody answered. The page may be blank and still have some.
        var trace = KeepTrace()

        var isEmpty: Bool {
            draft.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                && draft.description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                && snap == nil
                && voice == nil
                && trace.isEmpty
        }
    }

    let ownerId: UUID
    var name: String?
    var description: String?
    var happenedAt: String
    var hasEditedDate: Bool
    var snap: Snap?
    /// Absent in files written before voices existed.
    var voice: Voice?
    /// Absent when every save was answered, and in files written before it existed.
    var trace: KeepTrace?

    private enum CodingKeys: String, CodingKey {
        case name, description, snap, voice, trace
        case ownerId = "owner_id"
        case happenedAt = "happened_at"
        case hasEditedDate = "has_edited_date"
    }

    init(ownerId: UUID, saved: Saved) {
        self.ownerId = ownerId
        name = saved.draft.name.isEmpty ? nil : saved.draft.name
        description = saved.draft.description.isEmpty ? nil : saved.draft.description
        happenedAt = ISO8601Flexible.string(from: saved.draft.happenedAt)
        hasEditedDate = saved.hasEditedDate
        snap = saved.snap
        voice = saved.voice
        trace = saved.trace.isEmpty ? nil : saved.trace
    }

    var saved: Saved {
        var draft = CaptureDraft()
        draft.name = name ?? ""
        draft.description = description ?? ""
        draft.happenedAt = ISO8601Flexible.parse(happenedAt) ?? Date()
        return Saved(draft: draft, hasEditedDate: hasEditedDate, snap: snap, voice: voice,
                     trace: trace ?? KeepTrace())
    }
}

/// The uploaded snap the page was holding: enough to send it with the save.
struct CaptureDraftSnap: Codable, Equatable {
    let id: UUID
    let storagePath: String
    private enum CodingKeys: String, CodingKey { case id; case storagePath = "storage_path" }
}

/// The uploaded voice note the page was holding: enough to send it with the
/// save, and to play and delete it after a restore.
struct CaptureDraftVoice: Codable, Equatable {
    let id: UUID
    let storagePath: String
    let durationMs: Int
    private enum CodingKeys: String, CodingKey {
        case id
        case storagePath = "storage_path"
        case durationMs = "duration_ms"
    }
}
