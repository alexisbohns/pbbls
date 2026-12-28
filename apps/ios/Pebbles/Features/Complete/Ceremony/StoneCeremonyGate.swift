import Foundation

/// Holds the ceremony back until its hero can be seen, and lets it begin once. It keeps
/// both pictures asked for while the step is up, so neither is let go before it shows.
@MainActor
final class StoneCeremonyGate {
    /// The longest the ceremony waits for its hero.
    static let limit = Duration.milliseconds(1500)

    private var asks: [StoneAsk] = []
    /// Of two waits, only the latest may let the asks go.
    private var round = 0
    private var opened = false
    private var shut = false

    /// True once, when the ceremony may start: the hero is drawn or cannot be, or `limit`
    /// has passed. False when the step was left first, and ever after the first true.
    func open(for stone: SuccessStone, pictures: StonePictures, density: Double, night: Bool) async -> Bool {
        guard !opened, !shut else { return false }
        release()
        round += 1
        let mine = round
        let hero = StoneJob(inputs: stone.hero, density: density, night: night)
        // The hero first: of two stones as near, the one asked first is drawn first.
        asks = [hero, StoneJob(inputs: stone.landing, density: density, night: night)]
            .map { pictures.ask($0, away: 0) }
        _ = await pictures.settled(hero, within: Self.limit)
        guard !Task.isCancelled, !shut else {
            if mine == round { release() }
            return false
        }
        guard mine == round, !opened else { return false }
        opened = true
        return true
    }

    /// The flow is closing: nothing starts any more.
    func close() {
        shut = true
        release()
    }

    private func release() {
        asks.forEach { $0.cancel() }
        asks = []
    }
}
