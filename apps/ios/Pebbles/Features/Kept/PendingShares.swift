import Foundation
import Observation

/// Moments whose sharing did not go through (F12): what was asked, and how it
/// failed; and who sees each moment as last learned here, so that no page says
/// fewer people than another one just let in. In memory only: after a kill the
/// moment says what it is. `SignedOutPurge` empties it, as it holds people's names.
@Observable
@MainActor
final class PendingShares {
    static let shared = PendingShares()

    enum Failure: Equatable {
        /// The server said no: the moment is as it was, at Me but for `adds`. Retry.
        case refused
        /// No answer: nobody knows who sees it. Only a read may settle it.
        case unchecked
    }

    struct Pending: Equatable {
        /// What a Retry asks for: people no longer connected are off it.
        var sharing: MomentSharing
        var failure: Failure
        /// Whom it is for, in the order picked.
        var names: [String]
        /// Set for one person more on a moment that says who sees it already (F15).
        var adds: Adds?

        /// Three people, all named, are counted by design: that is not a missing name.
        var missesAName: Bool { adds == nil && sharing.level == .people && names.count < sharing.connectionIds.count }

        /// "Kept for you. Léa can't see it yet", or that it could not be checked.
        var message: String {
            guard failure == .refused else { return unansweredShareMessage }
            if let adds { return String(localized: "\(adds.name) can’t see this moment yet") }
            return ShareWords(pick: FacePick(level: sharing.level, people: Array(sharing.connectionIds)),
                              names: names).notYet
        }
    }

    /// The person a "Show" was for.
    struct Adds: Equatable {
        let soulId: UUID
        let connectionId: UUID
        let name: String
    }

    private struct Known {
        /// Nil when the last read did not say.
        var sharing: MomentSharing?
        /// The server's answer to a sharing, not what a read found.
        var isAnswer = false
    }

    private var held: [UUID: Pending] = [:]
    /// Who sees a moment, as last answered or read.
    private var known: [UUID: Known] = [:]
    /// Counts the reads begun and the answers: the one numbering of both.
    @ObservationIgnored private var clock = 0
    /// What `known` or a doubt dates from: a read begun before says nothing of it.
    @ObservationIgnored private var learnedAt: [UUID: Int] = [:]
    @ObservationIgnored private var forgotAt = 0

    func pending(for momentId: UUID) -> Pending? { held[momentId] }

    func set(_ pending: Pending, for momentId: UUID) {
        held[momentId] = pending
        // One person more, refused: who sees it is what was read just before.
        if pending.adds != nil, pending.failure == .refused { return }
        answered(pending.failure == .refused ? .onlyMe : nil, for: momentId)
    }

    /// The server answered: this is who sees it, and nothing is left to ask.
    func saved(_ sharing: MomentSharing, for momentId: UUID) {
        held[momentId] = nil
        answered(sharing, for: momentId)
    }

    /// A page read who sees it, and asks for the rest itself.
    func nothingLeftToAsk(_ momentId: UUID) { held[momentId] = nil }

    func isUnchecked(_ momentId: UUID) -> Bool { held[momentId]?.failure == .unchecked }

    /// Who may be said to see it: nobody is named after a lost answer; `read` is
    /// what a page holds by itself, for a moment nothing is known of here.
    func sharing(for momentId: UUID, otherwise read: MomentSharing?) -> MomentSharing? {
        guard !isUnchecked(momentId) else { return nil }
        return known[momentId].map(\.sharing) ?? read
    }

    // MARK: Reading

    /// The number of a read about to begin.
    func beginReading() -> Int {
        clock += 1
        return clock
    }

    /// Reads the moment, and learns who sees it from it (`land`).
    func read(_ momentId: UUID, isCheck: Bool, _ fetch: () async throws -> MomentDetail) async throws -> MomentDetail {
        let number = beginReading()
        let moment = try await fetch()
        land(momentId, number, seen: moment.sharing, isCheck: isCheck)
        return moment
    }

    /// A read numbered as it began has landed: it says who sees the moment, unless
    /// something newer is known. `isCheck`: the person asked, and it ends a doubt.
    /// Any other may come before a sharing still on its way, so it ends one only
    /// by finding what was asked.
    func land(_ momentId: UUID, _ number: Int, seen: MomentSharing?, isCheck: Bool) {
        guard number > max(forgotAt, learnedAt[momentId] ?? 0) else { return }
        if isUnchecked(momentId) {
            guard let seen, isCheck || seen == held[momentId]?.sharing else { return }
        }
        known[momentId] = Known(sharing: seen)
        // Not the clock: a read begun later, still on its way, says more than this one.
        learnedAt[momentId] = number
        if let seen { settle(momentId, seenAs: seen) }
    }

    /// Shared, nothing is left to ask; still at Me, or the one person to add still
    /// left out, the share did not land and may be asked again.
    private func settle(_ momentId: UUID, seenAs sharing: MomentSharing) {
        guard let pending = held[momentId] else { return }
        let isSettled = if let adds = pending.adds {
            sharing.reaches(adds.connectionId)
        } else {
            // Asked for Me, and found at Me: nothing is missing either.
            sharing.isShared || !pending.sharing.isShared
        }
        if isSettled {
            held[momentId] = nil
        } else {
            held[momentId]?.failure = .refused
        }
    }

    private func answered(_ sharing: MomentSharing?, for momentId: UUID) {
        clock += 1
        known[momentId] = Known(sharing: sharing, isAnswer: true)
        learnedAt[momentId] = clock
    }

    // MARK: The pebble's last page

    /// Who sees a moment as its pebble is made, and when that was known.
    struct Seen: Equatable {
        var sharing: MomentSharing?
        var at = 0
    }

    /// `read` is the read taken just before, nil when it failed: what an older read
    /// found is then not named, only what the server answered.
    func whoSees(_ momentId: UUID, after read: MomentDetail?) -> Seen {
        let isNamed = read != nil || known[momentId]?.isAnswer == true
        return Seen(sharing: isNamed ? sharing(for: momentId, otherwise: read?.sharing) : nil, at: clock)
    }

    /// `seen`, or what was learned since.
    func sharing(for momentId: UUID, since seen: Seen) -> MomentSharing? {
        guard (learnedAt[momentId] ?? 0) > seen.at else { return isUnchecked(momentId) ? nil : seen.sharing }
        return sharing(for: momentId, otherwise: nil)
    }

    func removeAll() {
        held = [:]
        known = [:]
        learnedAt = [:]
        forgotAt = clock
    }
}
