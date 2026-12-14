import SwiftUI

/// The turn button's animation (#1146 §Turn), shared by every control that
/// turns the held card: a 0.42 s spring without bounce, or under Reduce Motion
/// a 0.15 s crossfade. The drag's settles stay with the card.
enum CardTurnMotion {
    @MainActor
    static func turn(_ turn: CardTurnModel, reduceMotion: Bool) {
        if reduceMotion {
            // The outgoing face is hidden from VoiceOver at once; the picture crossfades.
            withAnimation(.easeInOut(duration: 0.15)) { _ = turn.beginTurn(reduceMotion: true) }
            return
        }
        guard turn.beginTurn(reduceMotion: false) else { return }
        withAnimation(.spring(duration: 0.42, bounce: 0), completionCriteria: .logicallyComplete) {
            turn.progress = 1
        } completion: {
            land(turn)
        }
    }

    /// The landing commits the other face at 0 with no animation, so no frame
    /// shows the new face at 180°.
    @MainActor
    static func land(_ turn: CardTurnModel) {
        withTransaction(Transaction(animation: nil)) { turn.settled() }
    }
}
