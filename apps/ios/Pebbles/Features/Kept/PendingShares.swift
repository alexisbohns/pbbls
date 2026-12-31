import Foundation
import Observation

/// Moments kept whose sharing did not go through (F12): what was asked, and
/// how it failed. In memory only: after a kill the moment says what it is.
/// `SignedOutPurge` empties it, as it holds people's names.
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
            guard failure == .refused else {
                return String(localized: "Your moment is kept, but we couldn't check who can see it.")
            }
            return ShareWords(pick: FacePick(level: sharing.level, people: Array(sharing.connectionIds)),
                              names: names).notYet
        }
    }

    private var held: [UUID: Pending] = [:]

    func pending(for momentId: UUID) -> Pending? { held[momentId] }

    func set(_ pending: Pending, for momentId: UUID) { held[momentId] = pending }

    func clear(_ momentId: UUID) {
        if held[momentId] != nil { held[momentId] = nil }
    }

    func removeAll() { held = [:] }

    /// The moment was read after the share was sent: shared, nothing is left to
    /// ask; still at Me, the share did not land and may be asked again.
    func settle(_ momentId: UUID, seenAs sharing: MomentSharing) {
        guard let pending = held[momentId] else { return }
        // Asked for Me, and found at Me: nothing is missing either.
        if sharing.isShared || !pending.sharing.isShared {
            held[momentId] = nil
        } else {
            held[momentId]?.failure = .refused
        }
    }
}
