import Foundation
import Observation

/// What the listening sheet does with a voice, its player and its callers'
/// closures, without a view: the machine on a listening-only model, the two
/// confirmations, and letting go of the audio when the sheet goes away.
///
/// The voice is a value the owner keeps changing (an upload finishes, fails or
/// is retried), so the sheet hands every new value to `update(voice:)` and the
/// machine reads it live.
/// What the owner is told once the listening sheet has finished closing. The
/// sheet asks while it is still on screen; the presenter takes it in `onDismiss`,
/// so the sheet never shows an emptied voice on its way down.
struct VoiceListeningFollowUp: Equatable {
    enum Action: Equatable { case redo, remove }

    private(set) var pending: Action?

    mutating func ask(_ action: Action) {
        pending = action
    }

    /// The asked action, once; nil when there is none.
    mutating func take() -> Action? {
        defer { pending = nil }
        return pending
    }
}

@MainActor
@Observable
final class VoiceListeningSheetModel {

    private(set) var voice: FormVoice
    let player: VoicePlayer
    /// The machine the sheet draws: no recorder, so it can never record.
    @ObservationIgnored private(set) var machine: VoiceMachineModel!

    /// The "current voice will be replaced" question is on screen.
    var asksToRedo = false
    /// The "remove this voice" question is on screen.
    var asksToRemove = false

    init(
        voice: FormVoice,
        player: VoicePlayer,
        date: Date?,
        allowsRedo: Bool,
        onFirstPlay: @escaping () -> Void,
        onRetry: (() -> Void)?
    ) {
        self.voice = voice
        self.player = player
        machine = VoiceMachineModel(
            recorder: nil,
            player: player,
            source: .init(
                upload: { [weak self] in self?.upload },
                keptDurationMs: { [weak self] in self?.durationMs },
                date: date,
                allowsRedo: allowsRedo
            ),
            // The machine has already stopped the player; the sheet asks before anything is replaced.
            onRedo: { [weak self] in self?.asksToRedo = true },
            onRetryUpload: { onRetry?() },
            onFirstPlay: onFirstPlay
        )
    }

    // MARK: - Reading

    var durationMs: Int { voice.durationMs }

    /// The upload state of a kept, pending voice; nil for a saved one.
    var upload: AttachedVoice.UploadState? { voice.uploadState }

    // MARK: - Intents

    func update(voice: FormVoice) {
        guard voice != self.voice else { return }
        self.voice = voice
    }

    func requestRemove() {
        asksToRemove = true
    }

    /// The sheet is going away, by any path: Done, a swipe, redo, remove or the
    /// page underneath leaving. Nothing keeps playing.
    func didDismiss() {
        asksToRedo = false
        asksToRemove = false
        player.stop()
    }
}
