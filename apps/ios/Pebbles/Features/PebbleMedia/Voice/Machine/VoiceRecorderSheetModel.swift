import Foundation
import Observation

/// What the recorder sheet does with its recorder, its player and its two
/// callbacks, without a view: a take appearing, redo, keep and cancel.
///
/// The sheet owns the take until `keep()` hands it over; after that the file
/// belongs to the caller and the sheet never touches it again. Every way of
/// dropping a take (cancel, the sheet going away) stops the player first and
/// discards the recorder second, so the player never holds a file that is gone.
@MainActor
@Observable
final class VoiceRecorderSheetModel {

    let recorder: VoiceRecorder
    let player: VoicePlayer
    /// The machine the sheet draws, reading `recorder` and `player`.
    @ObservationIgnored private(set) var machine: VoiceMachineModel!

    /// True once the take has been handed over or the sheet cancelled.
    private(set) var isHandled = false

    /// The moment is made by the recording itself (F5): a take is handed over as
    /// soon as it stops, with nothing to listen to or to press. One under a
    /// second is thrown away by the recorder and never gets here.
    let keepsOnStop: Bool

    @ObservationIgnored private let onDone: (RecordedVoice) -> Void
    @ObservationIgnored private let onCancel: () -> Void
    /// The file the player was last loaded from.
    @ObservationIgnored private var loadedFile: URL?

    init(
        recorder: VoiceRecorder,
        player: VoicePlayer,
        date: Date? = .now,
        keepsOnStop: Bool = false,
        onDone: @escaping (RecordedVoice) -> Void,
        onCancel: @escaping () -> Void
    ) {
        self.recorder = recorder
        self.player = player
        self.keepsOnStop = keepsOnStop
        self.onDone = onDone
        self.onCancel = onCancel
        // A take under review is not kept yet: no upload state, no stored length.
        machine = VoiceMachineModel(
            recorder: recorder,
            player: player,
            source: .init(
                upload: { nil }, keptDurationMs: { nil }, date: date, allowsRedo: true,
                // Once Keep has handed the file over, nothing of the machine may touch it.
                isLocked: { [weak self] in self?.isHandled ?? true }
            ),
            onRedo: { [weak self] in self?.redo() },
            onRetryUpload: {},
            onFirstPlay: { [weak self] in self?.playTake() }
        )
        if keepsOnStop {
            recorder.onFinished = { [weak self] in self?.keep() }
        }
    }

    // MARK: - Reading

    /// The recording under review, if there is one.
    var take: RecordedVoice? {
        if case .finished(let recorded) = recorder.state { return recorded }
        return nil
    }

    var canKeep: Bool {
        !isHandled && VoiceRecorderSheetLogic.canKeep(state: recorder.state)
    }

    var needsDiscardConfirmation: Bool {
        !isHandled && VoiceRecorderSheetLogic.needsDiscardConfirmation(state: recorder.state)
    }

    // MARK: - Intents

    /// The sheet calls this whenever `recorder.state` changes. A take that
    /// appears (stopped by hand, by the 60 s cap or by an interruption) is
    /// loaded into the player, so review starts the same way for all three.
    func recorderStateDidChange() {
        guard let take else {
            loadedFile = nil
            return
        }
        // Handed over already.
        guard !keepsOnStop else { return }
        guard loadedFile != take.fileURL else { return }
        loadedFile = take.fileURL
        player.load(local: take.fileURL)
    }

    /// Hands the take to the caller, once. False when there is nothing to hand
    /// over or it already went.
    @discardableResult
    func keep() -> Bool {
        guard canKeep, let take else { return false }
        isHandled = true
        // The file is the caller's from here on: nothing of ours may be reading it.
        player.stop()
        onDone(take)
        return true
    }

    /// Leaves without a take, throwing away whatever there is. Once, and never
    /// after `keep()`.
    func cancel() {
        guard !isHandled else { return }
        isHandled = true
        player.stop()
        recorder.discard()
        onCancel()
    }

    // MARK: - Machine callbacks

    /// The machine has already stopped the player.
    private func redo() {
        guard !isHandled else { return }
        recorder.discard()
        recorderStateDidChange()
    }

    /// The take was not loaded (it failed, or the player was reset): load it, then play.
    private func playTake() {
        guard !isHandled, let take else { return }
        loadedFile = take.fileURL
        player.load(local: take.fileURL)
        player.toggle()
    }
}
