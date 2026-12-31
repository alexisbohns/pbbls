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
    /// What the moment holds now, nil when it is gone.
    var contents: (UUID) async throws -> KeepTrace.Contents?
}

extension KeepStore {
    init(client: SupabaseClient, userId: UUID) {
        let service = MomentsService(client: client)
        self.init(
            save: { try await service.saveMoment($0) },
            momentOfSnap: { try await service.momentOfSnap($0) },
            momentOfVoice: { try await service.momentOfVoice($0) },
            momentsNamed: { try await service.moments(named: $0, at: $1, ownedBy: userId) },
            contents: { try await service.contents(of: $0) })
    }
}

/// Keeps one new moment once, whatever the network does (F5). `save_moment`
/// takes no new id from the phone, so a save whose answer was lost is
/// remembered, and the next one first looks for the moment it may have made.
/// What it remembers is a `KeepTrace`, which the caller can keep across a kill.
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

    private let store: KeepStore
    private var trace: KeepTrace
    private let onTrace: (KeepTrace) -> Void
    private var inFlight: (payload: SaveMomentPayload, answer: Task<UUID, Error>)?
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "keep-once")

    /// `trace` is what an earlier run was not answered. `onTrace` runs before each
    /// look and each save, and after each failure: write it to disk there, with
    /// the page. It does not run once the moment is kept, for the draft goes then.
    init(store: KeepStore, trace: KeepTrace = KeepTrace(), onTrace: @escaping (KeepTrace) -> Void = { _ in }) {
        self.store = store
        self.trace = trace
        self.onTrace = onTrace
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
        let page = KeepTrace.Contents(payload)
        // The look takes time too: a kill during it must find the page as it is now.
        if !trace.isEmpty { onTrace(trace) }
        if let found = try await checked(find) { return try await save(page, onto: found) }
        do {
            return try await send(payload, as: .create, page)
        } catch let error as PostgrestError where error.code == "23505" {
            // The photo or the voice is on a moment already. Remembered until
            // that moment is found, or the photo could change before then.
            let before = trace
            remember { $0.add(.taken, page) }
            guard let found = try await checked(find) else {
                remember { $0 = before }
                throw error
            }
            return try await save(page, onto: found)
        }
    }

    private func save(_ page: KeepTrace.Contents, onto found: Found) async throws -> UUID {
        guard let update = trace.update(holding: found.now, to: page) else {
            trace = KeepTrace()
            return found.id
        }
        do {
            return try await send(update, as: .update, page)
        } catch {
            // Deleted meanwhile: nothing left to double.
            if WriteFailure(error) == .refused(.momentNotFound) { remember { $0.forgetMoment() } }
            throw error
        }
    }

    /// The attempt is remembered before it leaves. A refusal wrote nothing, so
    /// only the attempts before it are left.
    private func send(
        _ payload: SaveMomentPayload, as kind: KeepTrace.Kind, _ page: KeepTrace.Contents
    ) async throws -> UUID {
        let before = trace
        remember { $0.add(kind, page) }
        do {
            let id = try await store.save(payload)
            trace = KeepTrace()
            return id
        } catch {
            if WriteFailure(error) != .unanswered { remember { $0 = before } }
            throw error
        }
    }

    private func remember(_ change: (inout KeepTrace) -> Void) {
        change(&trace)
        onTrace(trace)
    }

    // MARK: - Finding it

    /// The moment, and what it holds now.
    private struct Found {
        let id: UUID
        let now: KeepTrace.Contents
    }

    private func checked(_ find: () async throws -> Found?) async throws -> Found? {
        do {
            return try await find()
        } catch {
            logger.error("looking for a kept moment failed: \(error.localizedDescription, privacy: .private)")
            throw CouldNotCheck(reason: error)
        }
    }

    private func find() async throws -> Found? {
        if let id = trace.moment?.id {
            if let now = try await store.contents(id) { return Found(id: id, now: now) }
            // Deleted, but another attempt may have landed since.
            trace.forgetMoment()
        }
        try await lookUp()
        guard let id = trace.moment?.id else { return nil }
        guard let now = try await store.contents(id) else {
            trace.forgetMoment()
            return nil
        }
        return Found(id: id, now: now)
    }

    /// The newest attempt first. By photo or voice, then by name for those with neither.
    private func lookUp() async throws {
        var asked: Set<UUID> = []
        for page in trace.attempts.reversed().map(\.page) {
            for photo in page.photos where asked.insert(photo.id).inserted {
                if let id = try await store.momentOfSnap(photo.id) { return trace.found(id, by: photo.id) }
            }
            if let voice = page.voice, asked.insert(voice.id).inserted,
               let id = try await store.momentOfVoice(voice.id) { return trace.found(id, by: voice.id) }
        }
        for page in trace.creates.reversed() where page.mediaIds.isEmpty {
            guard let name = page.name, let happenedAt = page.happenedAt else { continue }
            let rows = try await store.momentsNamed(name, happenedAt)
            if let id = Self.lostMoment(of: page.payload, among: rows) { return trace.found(id, as: page) }
        }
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
