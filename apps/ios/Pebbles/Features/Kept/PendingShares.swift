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
        /// The server said no: the moment is still at Me. Retry.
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

        /// "Kept for you. Léa can't see it yet", or that it could not be checked.
        var message: String {
            guard failure == .refused else { return unansweredShareMessage }
            return ShareWords(pick: FacePick(level: sharing.level, people: Array(sharing.connectionIds)),
                              names: names).notYet
        }
    }

    private var held: [UUID: Pending] = [:]
    /// Who sees a moment, as last saved, refused or read.
    private var known: [UUID: MomentSharing] = [:]
    /// Counts the reads begun and what was learned from anything else.
    @ObservationIgnored private var clock = 0
    /// What `known` or a doubt dates from: a read begun by then says nothing of it.
    @ObservationIgnored private var learnedAt: [UUID: Int] = [:]
    @ObservationIgnored private var forgotAt = 0

    func pending(for momentId: UUID) -> Pending? { held[momentId] }

    func set(_ pending: Pending, for momentId: UUID) {
        held[momentId] = pending
        learn(pending.failure == .refused ? .onlyMe : nil, of: momentId)
    }

    /// The server answered: this is who sees it, and nothing is left to ask.
    func saved(_ sharing: MomentSharing, for momentId: UUID) {
        held[momentId] = nil
        learn(sharing, of: momentId)
    }

    func isUnchecked(_ momentId: UUID) -> Bool { held[momentId]?.failure == .unchecked }

    /// Who may be said to see it: nobody is named after a lost answer; `read` is
    /// what a page read by itself, for a moment nothing is known of here.
    func sharing(for momentId: UUID, otherwise read: MomentSharing?) -> MomentSharing? {
        isUnchecked(momentId) ? nil : known[momentId] ?? read
    }

    /// Reads the moment, and learns who sees it unless something newer is known.
    /// `isCheck`: the read ends a doubt. Any other one may come before a sharing
    /// still on its way, and leaves it.
    func read(_ momentId: UUID, isCheck: Bool, _ fetch: () async throws -> MomentDetail) async throws -> MomentDetail {
        clock += 1
        let begun = clock
        let moment = try await fetch()
        if let seen = moment.sharing, begun > max(forgotAt, learnedAt[momentId] ?? 0),
           isCheck || !isUnchecked(momentId) {
            settle(momentId, seenAs: seen)
            // A read begun later, still on its way, says more than this one.
            learnedAt[momentId] = begun
        }
        return moment
    }

    private func learn(_ sharing: MomentSharing?, of momentId: UUID) {
        known[momentId] = sharing
        learnedAt[momentId] = clock
    }

    func removeAll() {
        held = [:]
        known = [:]
        learnedAt = [:]
        forgotAt = clock
    }

    /// The moment was read after the share was sent: shared, nothing is left to
    /// ask; still at Me, the share did not land and may be asked again.
    func settle(_ momentId: UUID, seenAs sharing: MomentSharing) {
        learn(sharing, of: momentId)
        guard let pending = held[momentId] else { return }
        // Asked for Me, and found at Me: nothing is missing either.
        if sharing.isShared || !pending.sharing.isShared {
            held[momentId] = nil
        } else {
            held[momentId]?.failure = .refused
        }
    }
}
