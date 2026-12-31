import Foundation
import Supabase
import os

/// The save and the three reads `KeepOnce` needs. Each read throws when it fails.
struct KeepStore {
    var save: (SaveMomentPayload) async throws -> UUID
    var momentOfSnap: (UUID) async throws -> UUID?
    var momentOfVoice: (UUID) async throws -> UUID?
    /// The caller's own moments with this name at this second, newest first.
    var momentsNamed: (String, Date) async throws -> [MomentDetail]
}

extension KeepStore {
    init(client: SupabaseClient, userId: UUID) {
        let service = MomentsService(client: client)
        self.init(
            save: { try await service.saveMoment($0) },
            momentOfSnap: { try await service.momentOfSnap($0) },
            momentOfVoice: { try await service.momentOfVoice($0) },
            momentsNamed: { try await service.moments(named: $0, at: $1, ownedBy: userId) })
    }
}

/// Keeps one new moment once, whatever the network does (F5). `save_moment`
/// takes no new id from the phone, so a save whose answer was lost is
/// remembered, and the next one first looks for the moment it may have made.
///
/// One instance per moment being written: what it remembers belongs to that
/// moment, and would send the next one's photo and words over it.
///
/// Never two saves at once. While one is in flight, the same payload again (a
/// second tap) sends nothing and gets the first one's answer; any other payload
/// throws `StillSaving`, so its words are never taken for saved.
@MainActor
final class KeepOnce {

    /// Nobody could tell whether the moment is there, so nothing was saved.
    /// Never a `PostgrestError`, so `WriteFailure` reads it as unanswered.
    struct CouldNotCheck: Error {
        let reason: Error
    }

    /// Another payload's save is in flight: this one was not sent.
    struct StillSaving: Error {}

    /// The moment an earlier save made.
    private struct Kept {
        let id: UUID
        /// The photo it holds; nil when unsure, and the next save then says.
        var snaps: [SaveMomentPayload.Snap]?
        var hasVoice: Bool
    }

    private let store: KeepStore
    /// The last payload whose save was not answered.
    private var lost: SaveMomentPayload?
    /// The moment of `lost`, once found, until a save onto it is answered.
    private var kept: Kept?
    private var inFlight: (payload: SaveMomentPayload, answer: Task<UUID, Error>)?
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "keep-once")

    init(store: KeepStore) {
        self.store = store
    }

    func save(_ payload: SaveMomentPayload) async throws -> UUID {
        // Its id is known already: the same save twice is the same moment.
        guard payload.id == nil else { return try await store.save(payload) }

        if let inFlight {
            guard inFlight.payload == payload else { throw StillSaving() }
            return try await inFlight.answer.value
        }
        let answer = Task {
            // Before the answer is given, so whoever waits for it can save again.
            defer { inFlight = nil }
            return try await saveNew(payload)
        }
        inFlight = (payload, answer)
        return try await answer.value
    }

    private func saveNew(_ payload: SaveMomentPayload) async throws -> UUID {
        if let lost {
            kept = try await checked { try await find(lost) }
            self.lost = nil
        }
        if let kept { return try await save(payload, onto: kept) }

        do {
            return try await store.save(payload)
        } catch let error as PostgrestError where error.code == "23505" {
            // The photo or the voice is on a moment already. Remembered until
            // that moment is found, or the photo could change before then.
            lost = payload
            var found = try await checked { try await findByMedia(payload) }
            lost = nil
            // Not by its photo: what that moment shows is unknown.
            if found?.snaps?.isEmpty == true { found?.snaps = nil }
            guard let found else { throw error }
            return try await save(payload, onto: found)
        } catch {
            if WriteFailure(error) == .unanswered { lost = payload }
            throw error
        }
    }

    // MARK: - Saving onto the moment found

    /// The words may have changed since the lost answer, and so may the photo
    /// and the voice: the moment ends as this payload says.
    private func save(_ payload: SaveMomentPayload, onto moment: Kept) async throws -> UUID {
        kept = moment
        let snaps = payload.snaps ?? []
        var update = payload
        update.id = moment.id
        // "" clears; an absent key would keep the old words.
        update.name = payload.name ?? ""
        update.description = payload.description ?? ""
        update.snaps = snaps == moment.snaps ? nil : snaps
        if payload.voice == nil, moment.hasVoice { update.removeVoice = true }
        do {
            let id = try await store.save(update)
            kept = nil
            return id
        } catch {
            switch WriteFailure(error) {
            case .refused(.momentNotFound):
                // Deleted meanwhile: nothing left to double.
                kept = nil
            case .refused:
                break
            case .unanswered:
                if update.snaps != nil { kept?.snaps = nil }
                if payload.voice != nil { kept?.hasVoice = true }
            }
            throw error
        }
    }

    // MARK: - Finding it

    private func checked(_ find: () async throws -> Kept?) async throws -> Kept? {
        do {
            return try await find()
        } catch {
            logger.error("looking for a kept moment failed: \(error.localizedDescription, privacy: .private)")
            throw CouldNotCheck(reason: error)
        }
    }

    private func find(_ lost: SaveMomentPayload) async throws -> Kept? {
        guard lost.snaps?.isEmpty != false, lost.voice == nil else { return try await findByMedia(lost) }
        guard let name = MomentName.display(lost.name), let happenedAt = lost.happenedAt else { return nil }
        let rows = try await store.momentsNamed(name, happenedAt)
        return Self.lostMoment(of: lost, among: rows).map { Kept(id: $0, snaps: [], hasVoice: false) }
    }

    private func findByMedia(_ payload: SaveMomentPayload) async throws -> Kept? {
        let hasVoice = payload.voice != nil
        if let snap = payload.snaps?.first, let id = try await store.momentOfSnap(snap.id) {
            return Kept(id: id, snaps: payload.snaps, hasVoice: hasVoice)
        }
        if let voice = payload.voice, let id = try await store.momentOfVoice(voice.id) {
            // A photo that did not lead here is not on this moment.
            return Kept(id: id, snaps: payload.snaps?.isEmpty == false ? nil : [], hasVoice: hasVoice)
        }
        return nil
    }

    /// The moment a lost save with neither photo nor voice made, and no other:
    /// exactly what that save writes, untouched since. Two moments can share a
    /// name and a minute, and new words must never land on the older one, or
    /// show to whoever sees it. What a row does not say counts against it.
    nonisolated static func lostMoment(of payload: SaveMomentPayload, among rows: [MomentDetail]) -> UUID? {
        guard let name = MomentName.display(payload.name), let happenedAt = payload.happenedAt else { return nil }
        // As it was sent, so the comparison truncates as the save did.
        let second = ISO8601Flexible.string(from: happenedAt)
        return rows
            .filter { row in
                MomentName.display(row.name) == name
                    && ISO8601Flexible.string(from: row.happenedAt) == second
                    && (row.description ?? "") == (payload.description ?? "")
                    && row.snaps.isEmpty
                    && row.voice == nil
                    && row.pebble == nil
                    && row.souls?.isEmpty == true
                    && row.sharing?.level == .secret
            }
            .max { $0.createdAt < $1.createdAt }?
            .id
    }
}
