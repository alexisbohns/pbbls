import Foundation
import Supabase
@testable import Pebbles

/// `save_moment` and `complete_pebble` (20270102090000_karma_scale.sql), and the reads around them: an
/// absent key keeps, "" clears a text, `snaps` replaces the whole set, a photo or
/// a voice id is written once, a moment needs a name, a photo or a voice, and a
/// refusal writes nothing. Any answer can be lost after its write landed. Not
/// here: the checks of a voice's path and length, and of a photo's path.
@MainActor
final class FakeMomentServer {
    enum Fault { case lostAnswer, neverArrived, refused(String) }

    private(set) var moments: [(id: UUID, payload: SaveMomentPayload)] = []
    private(set) var saves: [SaveMomentPayload] = []
    private(set) var lookups: [String] = []
    private(set) var contentReads = 0
    /// Runs as a save leaves the phone, before it reaches the server or not.
    var onSave: () -> Void = {}
    /// One per save, in order; an empty queue answers.
    var faults: [Fault?] = []
    var readsFail = false
    /// Added to every row of a read by name: what else the moment holds by then.
    var rowExtras: [String: Any] = [:]

    var store: KeepStore {
        KeepStore(
            save: { try await self.answer($0) },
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
            },
            contents: { id in
                self.contentReads += 1
                if self.readsFail { throw URLError(.notConnectedToInternet) }
                return self.moments.first { $0.id == id }.map { KeepTrace.Contents($0.payload) }
            })
    }

    /// Runs once a save reached the server and before its answer comes back.
    var duringSave: (() async -> Void)?

    private func answer(_ payload: SaveMomentPayload) async throws -> UUID {
        let answer = Result { try save(payload) }
        await duringSave?()
        return try answer.get()
    }

    // MARK: Who sees it

    private var audiences: [UUID: MomentSharing] = [:]
    /// Who was there, by moment.
    var souls: [UUID: [MomentDetail.SoulRef]] = [:]

    /// Runs once, between a kept page's read and its answer.
    var beforeAnswer: (() async -> Void)?

    /// The moment as `v_moments_full` answers it; a deleted one is not found.
    func detail(_ id: UUID) throws -> MomentDetail {
        try read("moment \(id)")
        guard let row = moments.first(where: { $0.id == id })?.payload else {
            throw PostgrestError(code: "P0002", message: "moment_not_found")
        }
        let sharing = audiences[id] ?? .onlyMe
        var extras: [String: Any] = [
            "audience": sharing.level.rawValue, "photos_shared": sharing.photosShared,
            "audience_connection_ids": sharing.connectionIds.map(\.uuidString),
            "souls": (souls[id] ?? []).map { ["id": $0.id.uuidString, "name": $0.name] },
            "snaps": (row.snaps ?? []).map {
                ["id": $0.id.uuidString, "storage_path": $0.storagePath, "sort_order": $0.sortOrder] as [String: Any]
            }
        ]
        if let pebble = pebbles[id] { extras["pebble"] = pebble.row }
        if let voice = row.voice {
            extras["voice"] = ["id": voice.id.uuidString, "storage_path": voice.storagePath,
                               "duration_ms": voice.durationMs] as [String: Any]
        }
        return try KeepRow.make(row, id: id, extras)
    }

    // MARK: Its pebble (`complete_pebble`, the same migration)

    /// The caller's pebble on a moment, one at most.
    struct Pebble: Equatable {
        let id: UUID
        var intensity: Int?
        var positiveness: Int?
        var emotionIds: [UUID] = []
        var domainIds: [UUID] = []
        var collectionIds: [UUID] = []
        var skin: String?

        var row: [String: Any] {
            let ref = { (id: UUID) in ["id": id.uuidString, "slug": "s", "name": "S"] as [String: Any] }
            var row: [String: Any] = [
                "id": id.uuidString, "intensity": intensity ?? 0, "positiveness": positiveness ?? 0,
                "visibility": "secret", "emotion": ref(emotionIds[0]), "domains": domainIds.map(ref),
                "collections": collectionIds.map { ["id": $0.uuidString, "name": "C"] as [String: Any] }
            ]
            if emotionIds.count > 1 { row["secondary_emotion"] = ref(emotionIds[1]) }
            row["skin"] = skin
            return row
        }
    }

    var pebbles: [UUID: Pebble] = [:]
    private(set) var completions: [CompletePebblePayload] = []
    /// One per completion, in order; an empty queue answers.
    var completionFaults: [Fault?] = []
    /// Runs as a completion leaves the phone.
    var onComplete: () async -> Void = {}
    /// The caller's; a payload naming another is refused whole.
    var collections: Set<UUID> = []

    /// Inserts the caller's pebble on the moment, or updates the one there: an absent key keeps, a
    /// set given replaces the whole set, and the id comes back either way.
    func complete(_ payload: CompletePebblePayload) async throws -> UUID {
        completions.append(payload)
        await onComplete()
        let fault = completionFaults.isEmpty ? nil : completionFaults.removeFirst()
        if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
        if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
        guard moments.contains(where: { $0.id == payload.momentId }) else {
            throw PostgrestError(code: "P0002", message: "moment_not_found")
        }
        let there = pebbles[payload.momentId]
        var pebble = there ?? Pebble(id: UUID())
        pebble.intensity = payload.intensity ?? pebble.intensity
        pebble.positiveness = payload.positiveness ?? pebble.positiveness
        pebble.emotionIds = payload.emotionIds ?? pebble.emotionIds
        pebble.domainIds = payload.domainIds ?? pebble.domainIds
        pebble.collectionIds = payload.collectionIds ?? pebble.collectionIds
        pebble.skin = payload.skin ?? pebble.skin
        let refusal: String? = if pebble.emotionIds.isEmpty { "pebble_needs_emotion"
        } else if pebble.emotionIds.count > 2 { "too_many_emotions"
        } else if Set(pebble.emotionIds).count < pebble.emotionIds.count { "duplicate_emotion"
        } else if pebble.intensity == nil || pebble.positiveness == nil { "pebble_needs_valence"
        } else if there == nil, pebble.domainIds.isEmpty { "pebble_needs_domain"
        } else if !Set(payload.collectionIds ?? []).isSubset(of: collections) { "collection_not_owned"
        } else { nil }
        if let refusal { throw PostgrestError(code: "P0001", message: refusal) }
        pebbles[payload.momentId] = pebble
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
        return pebble.id
    }

    private(set) var peopleWrites: [[UUID]] = []
    /// One per write of the people, in order; an empty queue answers.
    var peopleFaults: [Fault?] = []
    /// The caller's souls, by id.
    var known: [UUID: String] = [:]
    var onPeople: () async -> Void = {}
    /// Runs once the people were read and before that answer comes back.
    var duringPeopleRead: () async -> Void = {}

    /// `set_moment_souls`: the whole set, refused whole if someone in it is not the caller's.
    func setPeople(_ ids: [UUID], on moment: UUID) async throws {
        peopleWrites.append(ids)
        await onPeople()
        let fault = peopleFaults.isEmpty ? nil : peopleFaults.removeFirst()
        if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
        if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
        guard ids.allSatisfy({ known[$0] != nil }) else {
            throw PostgrestError(code: "P0001", message: "soul_not_owned")
        }
        souls[moment] = ids.map { .init(id: $0, name: known[$0] ?? "") }
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
    }

    /// What the sentence of `moment` asks of the server. A pebble earns 4.
    func pebbles(of moment: UUID) -> PebbleServer {
        PebbleServer(
            moment: { try self.detail(moment) },
            people: {
                try self.read("people")
                let answer = self.souls[moment] ?? []
                await self.duringPeopleRead()
                return answer
            },
            setPeople: { try await self.setPeople($0, on: moment) },
            complete: { try await self.complete($0) },
            karma: { id in self.pebbles.values.contains { $0.id == id } ? 4 : 0 },
            glyph: { _ in nil },
            souls: { self.readsFail ? nil : Array(self.known.keys) })
    }

    private(set) var shares: [(id: UUID, sharing: MomentSharing)] = []
    /// One per share, in order; an empty queue answers.
    var shareFaults: [Fault?] = []
    /// Runs as a share reaches the server: the last thing a killed app did.
    var onShare: () -> Void = {}
    /// The caller's connections: a share naming anyone else is refused whole.
    var connections: [UUID] = []

    /// Another device changes who sees a moment.
    func shareElsewhere(_ sharing: MomentSharing, on id: UUID) { audiences[id] = sharing }

    func sharing(of id: UUID) -> MomentSharing { audiences[id] ?? .onlyMe }

    /// The names behind `connections`, and the person of the journal each one is.
    var connectionNames: [UUID: String] = [:]
    var links: [SoulLink] = []

    func connectionList() throws -> [Connection] {
        try read("connections")
        return connections.map { SharedMomentFixtures.connection($0, name: connectionNames[$0]) }
    }

    func linkList() throws -> [SoulLink] {
        try read("links")
        return links
    }

    /// The flow of one moment page, with its own `KeepOnce`.
    func flow(trace: KeepTrace = KeepTrace(), onTrace: @escaping (KeepTrace) -> Void = { _ in }) -> KeepFlow {
        let once = KeepOnce(store: store, trace: trace, onTrace: onTrace)
        return KeepFlow(store: KeepFlow.Store(
            save: { try await once.save($0) },
            share: { try self.share($0, $1) },
            connections: {
                try self.read("connections")
                return self.connections
            }))
    }

    /// The shares of a page on a kept moment.
    func sharer() -> MomentShare {
        MomentShare(store: .init(share: { try self.share($0, $1) }, connections: {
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
        guard moments.contains(where: { $0.id == id }) else {
            throw PostgrestError(code: "P0002", message: "moment_not_found")
        }
        audiences[id] = sharing
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
    }

    private func read(_ lookup: String) throws {
        lookups.append(lookup)
        if readsFail { throw URLError(.notConnectedToInternet) }
    }

    private func save(_ payload: SaveMomentPayload) throws -> UUID {
        saves.append(payload)
        onSave()
        let fault = faults.isEmpty ? nil : faults.removeFirst()
        if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
        if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
        let id = try write(payload)
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
        return id
    }

    private func write(_ payload: SaveMomentPayload) throws -> UUID {
        let id = payload.id ?? UUID()
        let index = moments.firstIndex { $0.id == id }
        if payload.id != nil, index == nil { throw PostgrestError(code: "P0002", message: "moment_not_found") }
        var row = index.map { moments[$0].payload } ?? SaveMomentPayload()
        if let name = payload.name { row.name = MomentName.display(name) }
        if let words = payload.description { row.description = words.isEmpty ? nil : words }
        row.happenedAt = payload.happenedAt.flatMap { ISO8601Flexible.parse(ISO8601Flexible.string(from: $0)) }
            ?? row.happenedAt ?? .now
        let others = moments.filter { $0.id != id }
        if let snaps = payload.snaps {
            if snaps.count > quota { throw PostgrestError(code: "P0001", message: "media_quota_exceeded") }
            let taken = Set(others.flatMap { ($0.payload.snaps ?? []).map(\.id) })
            guard taken.isDisjoint(with: snaps.map(\.id)) else { throw Self.duplicate }
            row.snaps = snaps
        }
        if let voice = payload.voice {
            if payload.removeVoice == true { throw PostgrestError(code: "22023", message: "invalid_payload") }
            guard !others.contains(where: { $0.payload.voice?.id == voice.id }) else { throw Self.duplicate }
            row.voice = voice
        } else if payload.removeVoice == true {
            row.voice = nil
        }
        if row.name == nil, row.snaps?.isEmpty != false, row.voice == nil {
            throw PostgrestError(code: "P0001", message: "moment_empty")
        }
        if let index { moments[index].payload = row } else { moments.append((id, row)) }
        return id
    }

    /// Photos a moment may hold (`max_media_per_pebble`).
    var quota = 1
    private static let duplicate = PostgrestError(
        code: "23505", message: "duplicate key value violates unique constraint")

    /// A slow request reaches the server at last, whatever the phone thinks.
    func land(_ payload: SaveMomentPayload) throws -> UUID { try write(payload) }

    /// Another device changes the only moment there is.
    func elsewhere(_ change: (inout SaveMomentPayload) -> Void) { change(&moments[0].payload) }

    /// A moment that is there already, saved by nobody's press.
    func seed(_ payload: SaveMomentPayload) { moments.append((UUID(), payload)) }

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
        if let snaps = payload.snaps { row["snaps"] = try json(snaps) }
        if let voice = payload.voice { row["voice"] = try json(voice) }
        row.merge(extras) { $1 }
        row = row.filter { !($0.value is Absent) }
        return try JSONDecoder().decode(MomentDetail.self, from: JSONSerialization.data(withJSONObject: row))
    }

    private static func json(_ value: some Encodable) throws -> Any {
        try JSONSerialization.jsonObject(with: JSONEncoder().encode(value))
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
