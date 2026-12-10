import Foundation
import Testing
@testable import Pebbles

@Suite("Voice machine phase logic")
struct VoiceMachinePhaseLogicTests {

    private static let take = RecordedVoice(fileURL: URL(fileURLWithPath: "/tmp/take.m4a"), durationMs: 4_000)

    struct PhaseCase: CustomTestStringConvertible, Sendable {
        let name: String
        let recorder: VoiceRecorder.State
        let player: VoicePlayer.State
        let upload: AttachedVoice.UploadState?
        let hasVoice: Bool
        let playedToEnd: Bool
        let expected: VoiceMachineSnapshot.Phase

        var testDescription: String { name }
    }

    private static func row(
        _ name: String,
        recorder: VoiceRecorder.State = .idle,
        player: VoicePlayer.State = .idle,
        upload: AttachedVoice.UploadState? = nil,
        hasVoice: Bool = false,
        playedToEnd: Bool = false,
        expected: VoiceMachineSnapshot.Phase
    ) -> PhaseCase {
        PhaseCase(name: name, recorder: recorder, player: player, upload: upload,
                  hasVoice: hasVoice, playedToEnd: playedToEnd, expected: expected)
    }

    static let phaseCases: [PhaseCase] = [
        row("denied beats everything", recorder: .denied, player: .playing, upload: .failed, hasVoice: true,
            expected: .denied),
        row("failed recorder reads unavailable", recorder: .failed, expected: .unavailable),
        row("failed recorder beats an upload state", recorder: .failed, upload: .uploading, hasVoice: true,
            expected: .unavailable),
        row("recording", recorder: .recording, expected: .recording),
        row("recording beats a playing player", recorder: .recording, player: .playing, hasVoice: true,
            expected: .recording),
        row("recording beats an upload state", recorder: .recording, upload: .failed, hasVoice: true,
            expected: .recording),
        row("upload failed", player: .ready, upload: .failed, hasVoice: true, expected: .uploadFailed),
        row("upload failed with a player at rest", upload: .failed, hasVoice: true, expected: .uploadFailed),
        row("uploading", player: .ready, upload: .uploading, hasVoice: true, expected: .uploading),
        row("uploading beats loading", player: .loading, upload: .uploading, hasVoice: true, expected: .uploading),
        row("player loading", player: .loading, hasVoice: true, expected: .loading),
        row("player unavailable", player: .unavailable, hasVoice: true, expected: .unavailable),
        row("player playing", player: .playing, hasVoice: true, expected: .playing),
        row("player paused", player: .paused, hasVoice: true, expected: .paused),
        row("playing wins over upload failed", player: .playing, upload: .failed, hasVoice: true, expected: .playing),
        row("playing wins over uploading", player: .playing, upload: .uploading, hasVoice: true, expected: .playing),
        row("paused wins over upload failed", player: .paused, upload: .failed, hasVoice: true, expected: .paused),
        row("ready after playing to the end", player: .ready, hasVoice: true, playedToEnd: true, expected: .finished),
        row("uploaded is not a phase of its own", player: .ready, upload: .uploaded, hasVoice: true, playedToEnd: true,
            expected: .finished),
        row("ready, not yet played to the end", player: .ready, hasVoice: true, expected: .recorded),
        row("uploaded falls through to recorded", player: .ready, upload: .uploaded, hasVoice: true,
            expected: .recorded),
        row("a saved voice with an idle player", hasVoice: true, expected: .recorded),
        row("a take just finished, player idle", recorder: .finished(take), expected: .recorded),
        row("a take just finished, caller says no voice", recorder: .finished(take), hasVoice: false,
            expected: .recorded),
        row("a player at rest ignores played-to-the-end", player: .idle, hasVoice: true, playedToEnd: true,
            expected: .recorded),
        row("upload failed beats played to the end", player: .ready, upload: .failed, hasVoice: true,
            playedToEnd: true, expected: .uploadFailed),
        row("a take played to the end", recorder: .finished(take), player: .ready, playedToEnd: true,
            expected: .finished),
        row("played to the end with nothing to play", player: .ready, playedToEnd: true, expected: .empty),
        row("everything idle, no voice", expected: .empty),
        row("nothing but an uploaded flag", upload: .uploaded, expected: .empty)
    ]

    @Test("the phase follows the spec table, first match wins", arguments: phaseCases)
    func phase(_ c: PhaseCase) {
        let phase = VoiceMachinePhaseLogic.phase(
            recorder: c.recorder, player: c.player, upload: c.upload,
            hasVoice: c.hasVoice, playedToEnd: c.playedToEnd
        )
        #expect(phase == c.expected)
    }

    struct AllowedCase: CustomTestStringConvertible, Sendable {
        let phase: VoiceMachineSnapshot.Phase
        let expected: Set<VoiceMachineIntent>

        var testDescription: String { "\(phase)" }
    }

    static let allowedCases: [AllowedCase] = [
        AllowedCase(phase: .empty, expected: [.record]),
        AllowedCase(phase: .recording, expected: [.stop]),
        AllowedCase(phase: .recorded, expected: [.play, .redo]),
        AllowedCase(phase: .finished, expected: [.play, .redo]),
        AllowedCase(phase: .playing, expected: [.pause, .stop, .redo]),
        AllowedCase(phase: .paused, expected: [.play, .stop, .redo]),
        AllowedCase(phase: .uploading, expected: [.play, .redo]),
        AllowedCase(phase: .uploadFailed, expected: [.retryUpload, .play, .redo]),
        AllowedCase(phase: .unavailable, expected: [.record, .redo]),
        AllowedCase(phase: .loading, expected: []),
        AllowedCase(phase: .denied, expected: [])
    ]

    @Test("each phase allows exactly its intents", arguments: allowedCases)
    func allowed(_ c: AllowedCase) {
        #expect(VoiceMachinePhaseLogic.allowed(c.phase) == c.expected)
    }

    @Test("the allowed table covers all eleven phases")
    func allowedCoversEveryPhase() {
        #expect(Set(Self.allowedCases.map(\.phase)).count == 11)
    }
}
