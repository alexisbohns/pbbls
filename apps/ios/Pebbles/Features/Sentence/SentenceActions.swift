import Foundation

/// The button after the last question.
struct SentenceEnd {
    let label: LocalizedStringResource
    var isBusy = false
    /// Stays shown until a press succeeds.
    var failure: SentenceFailure?
    let press: () -> Void

    /// Not while a press is under way, nor once there is nothing left to try.
    var takesPress: Bool { !isBusy && failure?.canRetry != false }
}

struct SentenceActions {
    /// An answer to one of the first two questions: seen, then the question leaves.
    let answer: (SentenceState.Action) -> Void
    let send: (SentenceState.Action) -> Void
    /// The list's sheet was pulled down.
    let closeAll: () -> Void
    let back: () -> Void
    let close: () -> Void
}
