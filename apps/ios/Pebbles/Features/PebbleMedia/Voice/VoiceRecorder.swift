import Foundation
import Observation
import os

/// A finished recording: a temp `.m4a` and how long it runs.
struct RecordedVoice: Equatable {
    let fileURL: URL
    let durationMs: Int
}

/// The microphone seam. `SystemVoiceCapture` is the real one; tests use a fake,
/// so the recorder's rules never need audio hardware.
@MainActor
protocol VoiceCapturing: AnyObject {
    func requestPermission() async -> Bool
    /// Starts recording into `url`. `maxMs` is a hard stop the capture enforces
    /// itself, so a stalled main actor cannot let a recording run long.
    func begin(to url: URL, maxMs: Int) throws
    /// Stops and returns how long was recorded, in milliseconds.
    func end() -> Int
    /// Raised when the system takes the microphone away (a call, the app
    /// leaving the foreground). The recorder stops and keeps what was said.
    var onInterruption: (() -> Void)? { get set }
    /// How loud it is right now, 0 to 1. Read each frame by the machine; only
    /// meaningful while recording.
    var level: Double { get }
}

/// The time-boxed voice recorder (#1728): a 60 s countdown that stops by
/// itself and keeps the recording, a one-second floor under which a recording
/// is thrown away, and a stop-and-keep on interruption.
///
/// Time comes from the injected clock only, so the cap is testable without
/// waiting. The cap is also handed to the capture as a hard stop, so a stalled
/// main actor cannot let a recording run long.
@MainActor
@Observable
final class VoiceRecorder {

    enum State: Equatable {
        case idle
        case recording
        case finished(RecordedVoice)
        case denied
        case failed
    }

    private(set) var state: State = .idle
    /// Whole seconds left, 60 down to 0.
    private(set) var remainingSeconds: Int = VoiceRecorder.capSeconds

    /// Called as a recording ends and is kept, by hand, at the cap or on an
    /// interruption: at once, where a view would learn it at its next update, which
    /// in the background never comes.
    @ObservationIgnored var onFinished: (() -> Void)?

    @ObservationIgnored private let capture: VoiceCapturing
    @ObservationIgnored private let clock: any Clock<Duration>
    @ObservationIgnored private let beginSession: () throws -> Void
    @ObservationIgnored private let restoreSession: () -> Void
    @ObservationIgnored private var countdown: Task<Void, Never>?
    @ObservationIgnored private var currentFile: URL?
    @ObservationIgnored private var isStarting = false
    /// Bumped by `stop()` and `discard()`: a `start()` waiting on the permission
    /// prompt compares it afterwards and gives up if the user already left.
    @ObservationIgnored private var generation = 0
    @ObservationIgnored private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-recorder")

    private static let capSeconds = VoiceLimits.maxMs / 1000

    /// `beginSession` and `restoreSession` default to the real shared audio
    /// session; tests pass spies.
    init(
        capture: VoiceCapturing,
        clock: any Clock<Duration> = ContinuousClock(),
        beginSession: @escaping () throws -> Void = VoiceAudioSession.beginRecording,
        restoreSession: @escaping () -> Void = VoiceAudioSession.restoreAmbient
    ) {
        self.capture = capture
        self.clock = clock
        self.beginSession = beginSession
        self.restoreSession = restoreSession
        capture.onInterruption = { [weak self] in self?.interrupted() }
    }

    /// Asks for the microphone the first time, then records. A no-op while a
    /// recording is running (or about to).
    func start() async {
        guard state != .recording, !isStarting else { return }
        isStarting = true
        let myGeneration = generation
        defer {
            if myGeneration == generation { isStarting = false }
        }

        deleteCurrentFile()
        remainingSeconds = Self.capSeconds
        state = .idle

        let granted = await capture.requestPermission()
        guard myGeneration == generation else { return }
        guard granted else {
            state = .denied
            return
        }

        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("voice-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        do {
            try beginSession()
            try capture.begin(to: url, maxMs: VoiceLimits.maxMs)
        } catch {
            Self.logger.error("could not start recording: \(error.localizedDescription, privacy: .public)")
            restoreSession()
            remove(url)
            state = .failed
            return
        }

        currentFile = url
        state = .recording
        let clock = self.clock
        countdown = Task { [weak self] in await self?.runCountdown(clock) }
    }

    /// Ends the recording and keeps it, unless it is under a second.
    func stop() {
        cancelPendingStart()
        guard state == .recording else { return }
        finishRecording()
    }

    /// How loud the room is right now, 0 to 1: the capture's level while
    /// recording, silence otherwise. A plain method, not an observed property:
    /// the host polls it every frame.
    func currentLevel() -> Double {
        state == .recording ? capture.level : 0
    }

    /// Throws away whatever there is (a running recording, a finished one) and
    /// goes back to idle.
    func discard() {
        cancelPendingStart()
        if state == .recording {
            countdown?.cancel()
            countdown = nil
            _ = capture.end()
            restoreSession()
        }
        deleteCurrentFile()
        remainingSeconds = Self.capSeconds
        state = .idle
    }

    // MARK: - Private

    /// A `start()` still waiting on the permission prompt must not begin once
    /// the user has stopped or discarded.
    private func cancelPendingStart() {
        guard isStarting else { return }
        generation += 1
        isStarting = false
    }

    private func interrupted() {
        guard state == .recording else { return }
        finishRecording()
    }

    /// Counts down on the injected clock, one deadline per second measured from
    /// the start so ticks do not drift, and stops at zero.
    private func runCountdown<C: Clock>(_ clock: C) async where C.Duration == Duration {
        let start = clock.now
        for tick in 1...Self.capSeconds {
            do {
                try await clock.sleep(until: start.advanced(by: .seconds(tick)), tolerance: nil)
            } catch {
                return
            }
            guard state == .recording else { return }
            remainingSeconds = Self.capSeconds - tick
        }
        finishRecording()
    }

    /// Stop, restore the ambient session, then keep or drop by the floor.
    private func finishRecording() {
        countdown?.cancel()
        countdown = nil
        let recordedMs = capture.end()
        restoreSession()

        guard let url = currentFile, recordedMs >= VoiceLimits.minMs else {
            deleteCurrentFile()
            remainingSeconds = Self.capSeconds
            state = .idle
            return
        }
        state = .finished(RecordedVoice(fileURL: url, durationMs: min(recordedMs, VoiceLimits.maxMs)))
        onFinished?()
    }

    private func deleteCurrentFile() {
        guard let url = currentFile else { return }
        currentFile = nil
        remove(url)
    }

    private func remove(_ url: URL) {
        guard FileManager.default.fileExists(atPath: url.path) else { return }
        do {
            try FileManager.default.removeItem(at: url)
        } catch {
            let name = url.lastPathComponent
            let reason = error.localizedDescription
            Self.logger.error("could not delete \(name, privacy: .public): \(reason, privacy: .public)")
        }
    }
}
