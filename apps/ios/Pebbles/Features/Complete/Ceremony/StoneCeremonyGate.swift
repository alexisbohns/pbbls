import Foundation

/// Holds the ceremony back until its hero can be seen, and lets it begin once. It keeps
/// both pictures asked for while the step is up, so neither is let go before it shows.
@MainActor
final class StoneCeremonyGate {
    /// The longest the ceremony waits for its hero, counted while the app is active: nothing
    /// is drawn otherwise. The count starts over on each return.
    static let limit = Duration.milliseconds(1500)
    /// The same with a birth: to lose it is worse than a short wait.
    static let birthLimit = Duration.seconds(3)

    private var asks: [StoneAsk] = []
    /// Of two waits, only the latest may let the asks go.
    private var round = 0
    private var opened = false
    private var shut = false
    private var active = true
    /// The wait for the hero under way, dropped when the app stops being active.
    private var attempt: Task<Bool, Never>?
    /// Those waiting for the app to be active again.
    private var sleepers: [CheckedContinuation<Void, Never>] = []

    /// True once, when the ceremony may start: the app is active and the hero is drawn or
    /// cannot be, or `limit` has passed. False when the step was left first, and ever after
    /// the first true. `birth` then has its first image, or has nothing and will not.
    func open(for stone: SuccessStone, pictures: StonePictures, density: Double, night: Bool,
              birth: StoneBirthPlayer? = nil) async -> Bool {
        guard !opened, !shut else { return false }
        release()
        round += 1
        let mine = round
        let hero = StoneJob(inputs: stone.hero, density: density, night: night)
        // The hero first: of two stones as near and read, the one asked first is drawn first.
        // The landing goes before it only if its read ends sooner: one small stone's wait.
        asks = [hero, StoneJob(inputs: stone.landing, density: density, night: night)]
            .map { pictures.ask($0, away: 0) }
        await withTaskCancellationHandler {
            await waitFor(hero, birth: birth, in: pictures, round: mine)
        } onCancel: {
            Task { @MainActor in
                self.attempt?.cancel()
                self.wake()
            }
        }
        guard !Task.isCancelled, !shut else {
            if mine == round { release() }
            return false
        }
        guard mine == round, !opened else { return false }
        opened = true
        return true
    }

    /// Whether the app is active: `.inactive` is not.
    func setActive(_ active: Bool) {
        self.active = active
        if active { wake() } else { attempt?.cancel() }
    }

    /// The flow is closing: nothing starts any more.
    func close() {
        shut = true
        attempt?.cancel()
        wake()
        release()
    }

    private func waitFor(_ hero: StoneJob, birth: StoneBirthPlayer?, in pictures: StonePictures,
                         round mine: Int) async {
        while !Task.isCancelled, !shut, mine == round {
            guard active else {
                await withCheckedContinuation { sleepers.append($0) }
                continue
            }
            let wait = Task { await Self.ready(hero, birth: birth, in: pictures) }
            attempt = wait
            _ = await wait.value
            // Not cancelled: the hero is there, or its time ran out while the app was active.
            if !wait.isCancelled, active { return }
        }
    }

    /// The kept picture first: it is what is shown if the birth is lost.
    private static func ready(_ hero: StoneJob, birth: StoneBirthPlayer?, in pictures: StonePictures) async -> Bool {
        guard let birth else { return await pictures.settled(hero, within: limit) }
        let timer = Task {
            do { try await pictures.sleep(birthLimit) } catch { return }
            birth.giveUp()
        }
        defer { timer.cancel() }
        guard await pictures.settled(hero, within: birthLimit), case .ready = pictures.look(hero) else { return false }
        return await birth.ready(hero, from: pictures)
    }

    private func wake() {
        let waking = sleepers
        sleepers = []
        for sleeper in waking { sleeper.resume() }
    }

    private func release() {
        asks.forEach { $0.cancel() }
        asks = []
    }
}
