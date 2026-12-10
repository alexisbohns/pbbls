import Foundation

/// The two pure rules of the voice machine: which phase the three inputs add
/// up to, and which intents that phase accepts.
enum VoiceMachinePhaseLogic {

    /// First match wins. While the player is playing or paused, playback beats
    /// an upload state; an upload state shows only when the player is at rest
    /// and the recorder is not recording. `uploaded` is not a phase of its own.
    static func phase(
        recorder: VoiceRecorder.State,
        player: VoicePlayer.State,
        upload: AttachedVoice.UploadState?,
        hasVoice: Bool,
        playedToEnd: Bool
    ) -> VoiceMachineSnapshot.Phase {
        if let phase = recorderPhase(recorder) { return phase }
        if let phase = playbackPhase(player) { return phase }
        if let phase = uploadPhase(upload) { return phase }
        switch player {
        case .loading: return .loading
        case .unavailable: return .unavailable
        case .idle, .ready, .playing, .paused: break
        }

        var haveVoice = hasVoice
        if case .finished = recorder { haveVoice = true }

        if player == .ready, playedToEnd, haveVoice { return .finished }
        return haveVoice ? .recorded : .empty
    }

    private static func recorderPhase(_ recorder: VoiceRecorder.State) -> VoiceMachineSnapshot.Phase? {
        switch recorder {
        case .denied: return .denied
        case .failed: return .unavailable
        case .recording: return .recording
        case .idle, .finished: return nil
        }
    }

    private static func playbackPhase(_ player: VoicePlayer.State) -> VoiceMachineSnapshot.Phase? {
        switch player {
        case .playing: return .playing
        case .paused: return .paused
        case .idle, .loading, .ready, .unavailable: return nil
        }
    }

    private static func uploadPhase(_ upload: AttachedVoice.UploadState?) -> VoiceMachineSnapshot.Phase? {
        switch upload {
        case .failed: return .uploadFailed
        case .uploading: return .uploading
        case .uploaded, nil: return nil
        }
    }

    /// The intents a phase accepts. The model drops `record` or `redo` when its
    /// context cannot do it (unavailable keeps both).
    static func allowed(_ phase: VoiceMachineSnapshot.Phase) -> Set<VoiceMachineIntent> {
        switch phase {
        case .empty: return [.record]
        case .recording: return [.stop]
        case .recorded, .finished: return [.play, .redo]
        case .playing: return [.pause, .stop, .redo]
        case .paused: return [.play, .stop, .redo]
        case .uploading: return [.play, .redo]
        case .uploadFailed: return [.retryUpload, .play, .redo]
        case .unavailable: return [.record, .redo]
        case .loading, .denied: return []
        }
    }
}
