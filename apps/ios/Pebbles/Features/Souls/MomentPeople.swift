import Foundation
import Observation

/// The people of a moment as a set, in the order they were added (F14). The
/// rule, the same on Android (`MomentPeople.kt`): `set_moment_souls` replaces
/// everyone, and another device may have noted someone since this one looked, so
/// only what was changed here is applied to who the moment has now.
enum MomentPeople {
    /// `current`, then whoever `adding` brings that is not in it yet.
    static func merged(_ current: [UUID], adding: [UUID]) -> [UUID] {
        var seen: Set<UUID> = []
        return (current + adding).filter { seen.insert($0).inserted }
    }

    /// What to write when the choice went from `start` to `chosen` and the moment holds `now`.
    static func changed(from start: [UUID], to chosen: [UUID], now: [UUID]) -> [UUID] {
        let removed = Set(start).subtracting(chosen)
        return merged(now.filter { !removed.contains($0) }, adding: chosen.filter { !start.contains($0) })
    }

    /// Where a choice starts from after a write of `sent` over `start` whose
    /// answer was lost, and a read that says `now`: whoever that write added or
    /// took off is as the read says.
    static func settled(from start: [UUID], sent: [UUID], now: [UUID]) -> [UUID] {
        start.filter { sent.contains($0) || now.contains($0) }
            + sent.filter { !start.contains($0) && now.contains($0) }
    }

    /// `ids` with the names found in `known`; empty for someone nobody here can name.
    static func named(_ ids: [UUID], in known: [MomentDetail.SoulRef]) -> [MomentDetail.SoulRef] {
        let names = Dictionary(known.map { ($0.id, $0.name) }, uniquingKeysWith: { first, _ in first })
        return ids.map { .init(id: $0, name: names[$0] ?? "") }
    }
}

/// Writes a choice of people on a moment: reads who is there just before, sends
/// their set with this choice's changes, and sends nothing if that read fails.
@Observable
@MainActor
final class MomentPeopleWriter {
    /// Who the choice started from: as given, then as last written. Nil until known.
    private(set) var start: [UUID]?
    /// The choice behind a write that failed, perhaps only its answer. Not the set
    /// sent: whoever else was in it was not changed here.
    private var lost: [UUID]?

    /// A write failed and nothing has settled it since: the moment may hold it.
    var isUnsure: Bool { lost != nil }

    init(start: [UUID]? = nil) { self.start = start }

    func start(from people: [UUID]) { start = people }

    /// The people the moment holds once `chosen` is applied; nil when nothing was
    /// changed here, so there was nothing to read or send.
    func write(_ chosen: [UUID], read: () async throws -> [UUID],
               send: ([UUID]) async throws -> Void) async throws -> [UUID]? {
        if let start, lost == nil, Set(chosen) == Set(start) { return nil }
        let now = try await read()
        var from = start ?? []
        if let sent = lost {
            from = MomentPeople.settled(from: from, sent: sent, now: now)
            start = from
            lost = nil
        }
        let people = MomentPeople.changed(from: from, to: chosen, now: now)
        if Set(people) != Set(now) {
            lost = chosen
            try await send(people)
            lost = nil
        }
        start = people
        return people
    }
}
