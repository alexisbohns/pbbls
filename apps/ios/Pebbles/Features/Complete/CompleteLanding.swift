import Foundation

/// Where the Complete flow lands once its card is confirmed (plan Decision 10).
enum CompleteLanding {
    /// Capture and Home: the Path opens the moment's held card.
    case openOnPath
    /// The held card: it is already open, and its print is the landing.
    case stayOnHost
}

/// What the flow does on its way out after "Looks good".
enum CompleteExit: Equatable {
    case dismiss
    case dismissAndOpen(UUID)
}

/// The success step's two phases (plan Decision 3): the stone ceremony, then
/// "Its card". Only moves forward.
enum SuccessPhase {
    case ceremony
    case card
}
