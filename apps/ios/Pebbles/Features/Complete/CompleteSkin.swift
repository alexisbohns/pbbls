import Foundation

/// The card model the first `complete_pebble` call carries (plan Decision 5).
/// The flow opens on a bare moment, so the proposal is sent unless the
/// pre-write read shows a pebble that already chose a model (a stale read, a
/// retried chain): that choice is kept and the key omitted.
enum CompleteSkin {
    /// What the pre-write read found on the moment.
    enum Existing: Equatable {
        /// No pebble yet.
        case none
        /// A pebble, with its stored skin (nil when it never chose one).
        case pebble(skin: String?)
        /// The read failed.
        case unknown
    }

    /// The skin to send: the proposal, or nil (omit, keep) when the pebble
    /// already has one.
    static func firstCall(proposal: String, existing: Existing) -> String? {
        if case .pebble(skin: .some) = existing { return nil }
        return proposal
    }

    /// The model the pebble holds after the first call: its existing skin,
    /// else the proposal that call sent.
    static func kept(proposal: String, existing: Existing) -> String {
        if case .pebble(skin: .some(let skin)) = existing { return skin }
        return proposal
    }
}
