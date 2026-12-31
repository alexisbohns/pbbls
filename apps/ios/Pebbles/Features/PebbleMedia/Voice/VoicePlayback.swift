import Observation
import SwiftUI

/// What a screen that only replays a saved voice needs (#1728): one
/// `VoicePlayer` and the first-play rule the capture flow and the edit sheet
/// each carry in their own copy.
///
/// `play` is the player's `onFirstPlay`: it loads the stored voice (a signed
/// download, never on appear) and then toggles, but only if the player is still
/// the one asked, `stop()` has not been called meanwhile, and the load finished
/// (`.ready`). A tap while a load runs does nothing: the player's own `.loading`
/// state begins only inside the task, after the gap in which a second tap could
/// slip in, so `isStarting` closes it. `stop()` is for every way the user
/// leaves (the card closes, another moment, the edit sheet, a delete), whatever
/// the state; it also cancels a load in flight. Turning the card is not one:
/// the machine shows on both faces, so a turn leaves playback running.
@MainActor
@Observable
final class VoicePlayback {
    let player: VoicePlayer
    @ObservationIgnored private var isStarting = false
    /// Bumped by `stop()`, so a start that began before it never toggles.
    @ObservationIgnored private var generation = 0

    init(player: VoicePlayer? = nil) {
        self.player = player ?? VoicePlayer()
    }

    /// The task that loads and plays, for a test to await; nil when a start is already running.
    @discardableResult
    func play(storagePath: String, repo: any PebbleVoiceRepositoryProtocol) -> Task<Void, Never>? {
        guard !isStarting else { return nil }
        isStarting = true
        let token = generation
        return Task {
            defer { if token == generation { isStarting = false } }
            await player.load(storagePath: storagePath, repo: repo)
            guard token == generation, player.state == .ready else { return }
            player.toggle()
        }
    }

    /// One key for all: the first tap loads and plays, the next ones pause and go on.
    func toggle(storagePath: String, repo: () -> any PebbleVoiceRepositoryProtocol) {
        if player.state == .idle { play(storagePath: storagePath, repo: repo()) } else { player.toggle() }
    }

    func stop() {
        generation += 1
        isStarting = false
        player.stop()
    }
}
