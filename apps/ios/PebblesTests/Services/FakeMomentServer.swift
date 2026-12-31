import Foundation
import Supabase
@testable import Pebbles

/// `save_moment` and the reads around it, with the real primary keys: a photo or
/// a voice id is written once, an unknown moment id is refused, and any answer
/// can be lost after its write landed.
@MainActor
final class FakeMomentServer {
    enum Fault { case lostAnswer, neverArrived, refused(String) }

    private(set) var moments: [(id: UUID, payload: SaveMomentPayload)] = []
    private(set) var saves: [SaveMomentPayload] = []
    private(set) var lookups: [String] = []
    /// One per save, in order; an empty queue answers.
    var faults: [Fault?] = []
    var readsFail = false
    /// Added to every row of a read by name: what else the moment holds by then.
    var rowExtras: [String: Any] = [:]

    var store: KeepStore {
        KeepStore(
            save: { try self.save($0) },
            momentOfSnap: { id in
                try self.read("snap \(id)")
                return self.moments.first { $0.payload.snaps?.contains { $0.id == id } == true }?.id
            },
            momentOfVoice: { id in
                try self.read("voice \(id)")
                return self.moments.first { $0.payload.voice?.id == id }?.id
            },
            momentsNamed: { name, date in
                try self.read("name \(name)")
                let stamp = ISO8601Flexible.string(from: date)
                return try self.moments.enumerated().reversed().filter {
                    $0.element.payload.name == name
                        && $0.element.payload.happenedAt.map(ISO8601Flexible.string(from:)) == stamp
                }.map { try KeepRow.make($0.element.payload, id: $0.element.id, order: $0.offset, self.rowExtras) }
            })
    }

    // MARK: Who sees it

    private(set) var shares: [(id: UUID, sharing: MomentSharing)] = []
    /// One per share, in order; an empty queue answers.
    var shareFaults: [Fault?] = []
    /// Runs as a share reaches the server: the last thing a killed app did.
    var onShare: () -> Void = {}
    /// The caller's connections: a share naming anyone else is refused whole.
    var connections: [UUID] = []

    /// The flow of one moment page, with its own `KeepOnce`.
    func flow() -> KeepFlow {
        let once = KeepOnce(store: store)
        return KeepFlow(store: KeepFlow.Store(
            save: { try await once.save($0) },
            share: { try self.share($0, $1) },
            connections: {
                try self.read("connections")
                return self.connections
            }))
    }

    private func share(_ id: UUID, _ sharing: MomentSharing) throws {
        shares.append((id, sharing))
        onShare()
        let fault = shareFaults.isEmpty ? nil : shareFaults.removeFirst()
        if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
        if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
        guard sharing.connectionIds.isSubset(of: connections) else {
            throw PostgrestError(code: "P0002", message: "connection_not_found")
        }
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
    }

    private func read(_ lookup: String) throws {
        lookups.append(lookup)
        if readsFail { throw URLError(.notConnectedToInternet) }
    }

    private func save(_ payload: SaveMomentPayload) throws -> UUID {
        saves.append(payload)
        let fault = faults.isEmpty ? nil : faults.removeFirst()
        if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
        if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
        let id = try write(payload)
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
        return id
    }

    private func write(_ payload: SaveMomentPayload) throws -> UUID {
        let others = moments.filter { $0.id != payload.id }
        let taken = payload.snaps?.contains { snap in others.contains { $0.payload.snaps?.contains(snap) == true } }
        if taken == true || (payload.voice != nil && others.contains { $0.payload.voice?.id == payload.voice?.id }) {
            throw PostgrestError(code: "23505", message: "duplicate key value violates unique constraint")
        }
        guard let id = payload.id else {
            let new = UUID()
            moments.append((new, payload))
            return new
        }
        guard let index = moments.firstIndex(where: { $0.id == id }) else {
            throw PostgrestError(code: "P0002", message: "moment_not_found")
        }
        var row = moments[index].payload
        if let name = payload.name { row.name = name.isEmpty ? nil : name }
        if let words = payload.description { row.description = words.isEmpty ? nil : words }
        row.happenedAt = payload.happenedAt ?? row.happenedAt
        row.snaps = payload.snaps ?? row.snaps
        row.voice = payload.removeVoice == true ? nil : payload.voice ?? row.voice
        moments[index].payload = row
        return id
    }

    func delete(_ id: UUID) { moments.removeAll { $0.id == id } }
}

/// A `v_moments_full` row, decoded as the app decodes it.
enum KeepRow {
    static func make(
        _ payload: SaveMomentPayload, id: UUID = UUID(), order: Int = 0, _ extras: [String: Any] = [:]
    ) throws -> MomentDetail {
        var row: [String: Any] = [
            "id": id.uuidString, "user_id": MomentFixtures.ownerId,
            "happened_at": ISO8601Flexible.string(from: payload.happenedAt ?? .now),
            "created_at": "2026-12-31T09:00:0\(order).517203+00:00", "updated_at": "2026-12-31T09:00:00+00:00",
            "snaps": [Any](), "souls": [Any](), "audience": "secret", "audience_connection_ids": [Any](),
            "photos_shared": false
        ]
        row["name"] = payload.name
        row["description"] = payload.description
        row.merge(extras) { $1 }
        row = row.filter { !($0.value is Absent) }
        return try JSONDecoder().decode(MomentDetail.self, from: JSONSerialization.data(withJSONObject: row))
    }

    /// Leaves a key out of the row, as an older server would.
    struct Absent {}
}

/// Payloads and outcomes the keep-once suites share.
@MainActor
protocol KeepFixtures {}

extension KeepFixtures {
    var when: Date { Date(timeIntervalSince1970: 1_798_704_000) }

    func snap() -> SaveMomentPayload.Snap {
        let id = UUID()
        return SaveMomentPayload.Snap(id: id, storagePath: "u/\(id)", sortOrder: 0)
    }

    func voice() -> SaveMomentPayload.Voice {
        let id = UUID()
        return SaveMomentPayload.Voice(id: id, storagePath: "u/\(id)/voice.m4a", durationMs: 4_000)
    }

    func payload(
        _ name: String? = "Swim", words: String? = nil,
        snap: SaveMomentPayload.Snap? = nil, voice: SaveMomentPayload.Voice? = nil
    ) -> SaveMomentPayload {
        var payload = SaveMomentPayload()
        payload.name = name
        payload.description = words
        payload.happenedAt = when
        payload.snaps = snap.map { [$0] }
        payload.voice = voice
        return payload
    }

    /// Runs a save that must fail, and says how.
    func failure(_ keep: KeepOnce, _ payload: SaveMomentPayload) async -> WriteFailure? {
        do {
            _ = try await keep.save(payload)
            return nil
        } catch { return WriteFailure(error) }
    }
}
