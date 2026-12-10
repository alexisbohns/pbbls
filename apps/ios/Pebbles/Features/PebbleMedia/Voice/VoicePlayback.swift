import Observation
import SwiftUI
import os

/// What a screen that only replays a saved voice needs (#1728): one
/// `VoicePlayer` and the first-play rule the capture flow and the edit sheet
/// each carry in their own copy.
///
/// `play` is the row's `onFirstPlay`: it loads the stored voice (a signed
/// download, never on appear) and then toggles, but only if the player is still
/// the one asked, `stop()` has not been called meanwhile, and the load finished
/// (`.ready`). A tap while a load runs does nothing: the player's own `.loading`
/// state begins only inside the task, after the gap in which a second tap could
/// slip in, so `isStarting` closes it. `stop()` is for every way the user
/// leaves (the card closes, another face or moment, the edit sheet, a delete),
/// whatever the state; it also cancels a load in flight.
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

    func stop() {
        generation += 1
        isStarting = false
        player.stop()
    }
}

/// A saved moment's voice, replayable: a chip that opens the voice machine in a
/// sheet (no redo, remove or retry) over the `VoicePlayback` its screen owns, so the screen can stop it
/// the moment the user leaves (the card closes, the edit sheet opens, a delete
/// begins). Never loads on appear and never plays by itself; stops when it
/// disappears. Callers give it `.id(voice.id)` and a fresh playback when an
/// edit replaced the voice; a removed voice removes the row. A signed URL or a
/// download that fails leaves the catalogued "can't be played right now" line;
/// the moment around it still opens and edits.
struct MomentVoiceRow: View {
    let voice: VoiceNote
    let playback: VoicePlayback
    /// The moment's date, for the machine's label.
    var date: Date?

    @State private var listens = false

    /// Optional so a reference render, which has no service, draws the row; the app always has one.
    @Environment(SupabaseService.self) private var supabase: SupabaseService?

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-player")

    var body: some View {
        VoiceChip(durationMs: voice.durationMs, date: date, upload: nil) { listens = true }
            .voiceListeningSheet(
                isPresented: $listens, voice: .existing(voice), player: playback.player, date: date,
                onFirstPlay: play
            )
            .onDisappear { playback.stop() }
    }

    private func play() {
        guard let supabase else {
            Self.logger.error("voice play without a Supabase service in the environment")
            return
        }
        playback.play(storagePath: voice.storagePath, repo: PebbleVoiceRepository(client: supabase.client))
    }
}
