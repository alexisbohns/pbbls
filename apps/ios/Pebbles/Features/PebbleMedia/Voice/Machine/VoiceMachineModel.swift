import Foundation
import Observation

/// Reads the voice recorder, the voice player and the upload state as one
/// `VoiceMachineSnapshot`, and routes a skin's six intents back to them. A
/// skin holds no state: it calls `snapshot(now:)` once per frame and `send`.
///
/// `recorder` is nil where the voice can only be listened to (the read-only
/// moment page).
@MainActor
@Observable
final class VoiceMachineModel {

    struct Source {
        var upload: () -> AttachedVoice.UploadState?
        /// A kept or saved voice's length; nil when there is none.
        var keptDurationMs: () -> Int?
        var date: Date?
        /// False on the read-only moment page.
        var allowsRedo: Bool
        /// True once the owner has taken the recording over: the machine then
        /// drops every intent and every key reads dead.
        var isLocked: () -> Bool = { false }
    }

    @ObservationIgnored private let recorder: VoiceRecorder?
    @ObservationIgnored private let player: VoicePlayer
    @ObservationIgnored private let source: Source
    @ObservationIgnored private let onRedo: () -> Void
    @ObservationIgnored private let onRetryUpload: () -> Void
    @ObservationIgnored private let onFirstPlay: () -> Void

    /// True from the player's last finish until the next play or redo.
    @ObservationIgnored private var playedToEnd = false
    @ObservationIgnored private var seenFinishCount: Int
    @ObservationIgnored private var smoother = VoiceLevelSmoother()
    /// The recorder's whole-second reading, and when this model first saw it:
    /// the recorder only moves once a second, the skin draws every frame.
    @ObservationIgnored private var lastRemainingSeconds: Int?
    @ObservationIgnored private var lastTickAt: ContinuousClock.Instant?

    private static let capSeconds = TimeInterval(VoiceLimits.maxMs / 1000)
    /// Keeps the in-between time from ever reaching the next whole second.
    private static let justUnderASecond: TimeInterval = 0.999
    /// The last seconds before the cap that a skin warns about.
    private static let warningSeconds = 5

    init(
        recorder: VoiceRecorder?,
        player: VoicePlayer,
        source: Source,
        onRedo: @escaping () -> Void,
        onRetryUpload: @escaping () -> Void,
        onFirstPlay: @escaping () -> Void
    ) {
        self.recorder = recorder
        self.player = player
        self.source = source
        self.onRedo = onRedo
        self.onRetryUpload = onRetryUpload
        self.onFirstPlay = onFirstPlay
        self.seenFinishCount = player.finishCount
    }

    // MARK: - Reading

    /// Everything a skin draws, at `now`. Steps the level smoother once, so
    /// call it once per frame.
    func snapshot(now: ContinuousClock.Instant) -> VoiceMachineSnapshot {
        noteFinish()
        let phase = currentPhase()

        let timing = timing(for: phase, now: now)
        let level = smoothedLevel(in: phase)
        let secondsLeft = phase == .recording ? Self.wholeSecondsLeft(timing.remaining) : 0

        return VoiceMachineSnapshot(
            phase: phase,
            elapsed: timing.elapsed,
            duration: timing.duration,
            remaining: timing.remaining,
            level: level,
            canRecord: permits(.record, in: phase),
            canPlay: permits(.play, in: phase),
            canStop: permits(.stop, in: phase),
            canRedo: permits(.redo, in: phase),
            date: source.date,
            secondsLeft: secondsLeft,
            isNearCap: phase == .recording && secondsLeft <= Self.warningSeconds
        )
    }

    /// The meter's loudness, smoothed while the tape moves; at rest the smoother
    /// is cleared and the level reads 0, as the contract says.
    private func smoothedLevel(in phase: VoiceMachineSnapshot.Phase) -> Double {
        let target: Double
        switch phase {
        case .recording: target = recorder?.currentLevel() ?? 0
        case .playing: target = player.currentLevel()
        default:
            smoother = VoiceLevelSmoother()
            return 0
        }
        return smoother.step(toward: target)
    }

    /// Whole seconds, rounded up, clamped to the cap.
    private static func wholeSecondsLeft(_ remaining: TimeInterval) -> Int {
        min(max(Int((remaining - 1e-9).rounded(.up)), 0), Int(capSeconds))
    }

    private func currentPhase() -> VoiceMachineSnapshot.Phase {
        let recorderState = recorder?.state ?? .idle
        var hasVoice = source.keptDurationMs() != nil
        if case .finished = recorderState { hasVoice = true }
        return VoiceMachinePhaseLogic.phase(
            recorder: recorderState,
            player: player.state,
            upload: source.upload(),
            hasVoice: hasVoice,
            playedToEnd: playedToEnd
        )
    }

    private func permits(_ intent: VoiceMachineIntent, in phase: VoiceMachineSnapshot.Phase) -> Bool {
        guard !source.isLocked() else { return false }
        guard VoiceMachinePhaseLogic.allowed(phase).contains(intent) else { return false }
        switch intent {
        case .record: return recorder != nil
        case .redo: return source.allowsRedo
        case .stop, .play, .pause, .retryUpload: return true
        }
    }

    private struct Timing {
        var elapsed: TimeInterval
        var duration: TimeInterval
        var remaining: TimeInterval
    }

    private func timing(for phase: VoiceMachineSnapshot.Phase, now: ContinuousClock.Instant) -> Timing {
        if phase == .recording, let recorder {
            let elapsed = recordingElapsed(recorder, now: now)
            return Timing(elapsed: elapsed, duration: elapsed, remaining: Self.capSeconds - elapsed)
        }
        lastRemainingSeconds = nil
        lastTickAt = nil

        let duration = listeningDuration()
        let elapsed = player.progress * duration
        return Timing(elapsed: elapsed, duration: duration, remaining: duration - elapsed)
    }

    /// The recorder counts whole seconds, so the time since it last changed is
    /// added, held just under the next second.
    private func recordingElapsed(_ recorder: VoiceRecorder, now: ContinuousClock.Instant) -> TimeInterval {
        let seconds = recorder.remainingSeconds
        if seconds != lastRemainingSeconds || lastTickAt == nil {
            lastRemainingSeconds = seconds
            lastTickAt = now
        }
        let sinceTick = lastTickAt.map { Self.seconds($0.duration(to: now)) } ?? 0
        let between = min(max(sinceTick, 0), Self.justUnderASecond)
        return min(Self.capSeconds - TimeInterval(seconds) + between, Self.capSeconds)
    }

    /// A take under review reports its own length; otherwise the kept voice's.
    private func listeningDuration() -> TimeInterval {
        if case .finished(let recorded)? = recorder?.state {
            return TimeInterval(recorded.durationMs) / 1000
        }
        return TimeInterval(source.keptDurationMs() ?? 0) / 1000
    }

    private static func seconds(_ duration: Duration) -> TimeInterval {
        let parts = duration.components
        return TimeInterval(parts.seconds) + TimeInterval(parts.attoseconds) / 1e18
    }

    // MARK: - Intents

    /// Does what the phase allows and drops the rest.
    func send(_ intent: VoiceMachineIntent) {
        noteFinish()
        guard permits(intent, in: currentPhase()) else { return }

        switch intent {
        case .record:
            guard let recorder else { return }
            playedToEnd = false
            Task { await recorder.start() }
        case .stop:
            if recorder?.state == .recording {
                recorder?.stop()
            } else {
                player.stop()
            }
        case .play:
            playedToEnd = false
            if player.state == .idle {
                onFirstPlay()
            } else {
                player.toggle()
            }
        case .pause:
            player.toggle()
        case .redo:
            playedToEnd = false
            player.stop()
            onRedo()
        case .retryUpload:
            onRetryUpload()
        }
    }

    /// Folds a finish the player reported since the last look into
    /// `playedToEnd`.
    private func noteFinish() {
        guard player.finishCount != seenFinishCount else { return }
        seenFinishCount = player.finishCount
        playedToEnd = true
    }
}
