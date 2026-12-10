import Foundation
import Testing
@testable import Pebbles

/// One ordered log both fakes append to, so a test can assert the order
/// of calls across them.
@MainActor
private final class EventLog {
    var events: [String] = []
}

/// A `VoiceCapturing` with no audio: it writes a stub file, reports whatever
/// duration the test sets, and lets the test raise an interruption.
@MainActor
private final class FakeVoiceCapture: VoiceCapturing {
    var permissionGranted = true
    var beginError: Error?
    var endMs = 0
    var level: Double = 0.7
    /// When true, `requestPermission` suspends until `resolvePermission`.
    var holdPermission = false
    var log = EventLog()

    private var pendingPermission: CheckedContinuation<Bool, Never>?
    var isAwaitingPermission: Bool { pendingPermission != nil }
    private(set) var lastMaxMs: Int?

    private(set) var permissionRequests = 0
    private(set) var beginCalls = 0
    private(set) var endCalls = 0
    private(set) var lastURL: URL?
    var onInterruption: (() -> Void)?

    func requestPermission() async -> Bool {
        permissionRequests += 1
        if holdPermission {
            return await withCheckedContinuation { pendingPermission = $0 }
        }
        return permissionGranted
    }

    func resolvePermission(_ granted: Bool) {
        pendingPermission?.resume(returning: granted)
        pendingPermission = nil
    }

    func begin(to url: URL, maxMs: Int) throws {
        log.events.append("capture.begin")
        beginCalls += 1
        lastURL = url
        lastMaxMs = maxMs
        // Writes the file first, so a throwing begin leaves something to clean up.
        try Data("stub".utf8).write(to: url)
        if let beginError { throw beginError }
    }

    func end() -> Int {
        endCalls += 1
        return endMs
    }

    func interrupt() { onInterruption?() }
}

private struct BeginFailure: Error {}

/// Counts the audio-session calls so a test can assert the ambient session
/// came back without touching the real `AVAudioSession`.
@MainActor
private final class SessionSpy {
    private(set) var beginCalls = 0
    private(set) var restoreCalls = 0
    var log = EventLog()
    var beginError: Error?

    func begin() throws {
        beginCalls += 1
        log.events.append("session.begin")
        if let beginError { throw beginError }
    }

    func restore() {
        restoreCalls += 1
        log.events.append("session.restore")
    }
}

@MainActor
@Suite("Voice recorder")
struct VoiceRecorderTests {

    private struct Rig {
        let recorder: VoiceRecorder
        let capture: FakeVoiceCapture
        let clock: ManualTestClock
        let session: SessionSpy
        let log: EventLog
    }

    private func makeRig() -> Rig {
        let capture = FakeVoiceCapture()
        let clock = ManualTestClock()
        let session = SessionSpy()
        let log = EventLog()
        capture.log = log
        session.log = log
        let recorder = VoiceRecorder(
            capture: capture,
            clock: clock,
            beginSession: { try session.begin() },
            restoreSession: { session.restore() }
        )
        return Rig(recorder: recorder, capture: capture, clock: clock, session: session, log: log)
    }

    /// Polls (yielding) until `condition` holds. Bounded in real time so a
    /// regression fails instead of hanging; never a fixed sleep.
    private func waitUntil(_ condition: () -> Bool) async {
        let deadline = ContinuousClock.now + .seconds(5)
        while !condition(), ContinuousClock.now < deadline {
            await Task.yield()
        }
    }

    /// Starts and waits until the countdown is suspended on the clock.
    private func startRecording(_ rig: Rig) async {
        await rig.recorder.start()
        await waitUntil { rig.clock.sleeperCount == 1 }
    }

    /// One second of clock at a time, waiting for the countdown to re-arm in
    /// between, so every tick lands exactly as it would live.
    private func advance(_ rig: Rig, seconds: Int) async {
        for _ in 0..<seconds {
            await waitUntil { rig.clock.sleeperCount == 1 }
            rig.clock.advance(by: .seconds(1))
        }
    }

    private func fileExists(_ url: URL?) -> Bool {
        guard let url else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    @Test("it stops itself at the cap and keeps the recording")
    func stopsItselfAtTheCap() async {
        let rig = makeRig()
        rig.capture.endMs = VoiceLimits.maxMs
        await startRecording(rig)
        #expect(rig.recorder.state == .recording)
        #expect(rig.recorder.remainingSeconds == 60)

        await advance(rig, seconds: 59)
        await waitUntil { rig.recorder.remainingSeconds == 1 }
        #expect(rig.recorder.state == .recording)
        #expect(rig.recorder.remainingSeconds == 1)

        await advance(rig, seconds: 1)
        await waitUntil { rig.recorder.state != .recording }

        guard case .finished(let voice) = rig.recorder.state else {
            Issue.record("expected finished, got \(rig.recorder.state)")
            return
        }
        #expect(voice.durationMs == 60_000)
        #expect(rig.recorder.remainingSeconds == 0)
        #expect(fileExists(voice.fileURL))
        #expect(rig.capture.endCalls == 1)
        #expect(rig.session.restoreCalls == 1)
    }

    @Test("the countdown counts down in whole seconds")
    func countsDown() async {
        let rig = makeRig()
        await startRecording(rig)
        await advance(rig, seconds: 12)
        await waitUntil { rig.recorder.remainingSeconds == 48 }
        #expect(rig.recorder.remainingSeconds == 48)
    }

    @Test("a recording under one second is discarded with its file")
    func underOneSecondIsDiscarded() async {
        let rig = makeRig()
        rig.capture.endMs = 800
        await startRecording(rig)
        let url = rig.capture.lastURL
        #expect(fileExists(url))

        rig.recorder.stop()

        #expect(rig.recorder.state == .idle)
        #expect(!fileExists(url))
        #expect(rig.session.restoreCalls == 1)
    }

    @Test("a refused microphone permission is denied and nothing begins")
    func refusedPermissionIsDenied() async {
        let rig = makeRig()
        rig.capture.permissionGranted = false

        await rig.recorder.start()

        #expect(rig.recorder.state == .denied)
        #expect(rig.capture.beginCalls == 0)
        #expect(rig.session.beginCalls == 0)
    }

    @Test("an interruption keeps what was said")
    func interruptionKeepsWhatWasSaid() async {
        let rig = makeRig()
        rig.capture.endMs = 12_000
        await startRecording(rig)
        await advance(rig, seconds: 12)
        await waitUntil { rig.recorder.remainingSeconds == 48 }

        rig.capture.interrupt()

        guard case .finished(let voice) = rig.recorder.state else {
            Issue.record("expected finished, got \(rig.recorder.state)")
            return
        }
        #expect(voice.durationMs == 12_000)
        #expect(fileExists(voice.fileURL))
        #expect(rig.session.restoreCalls == 1)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("an interruption under one second discards")
    func interruptionUnderOneSecondDiscards() async {
        let rig = makeRig()
        rig.capture.endMs = 400
        await startRecording(rig)
        let url = rig.capture.lastURL

        rig.capture.interrupt()

        #expect(rig.recorder.state == .idle)
        #expect(!fileExists(url))
        #expect(rig.session.restoreCalls == 1)
    }

    @Test("a begin that throws is failed, with the ambient session back and no file")
    func beginThrowingIsFailed() async {
        let rig = makeRig()
        rig.capture.beginError = BeginFailure()

        await rig.recorder.start()

        #expect(rig.recorder.state == .failed)
        #expect(rig.capture.lastURL != nil)
        #expect(!fileExists(rig.capture.lastURL))
        #expect(rig.session.restoreCalls == 1)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("an audio session that cannot start is failed and nothing begins")
    func sessionThrowingIsFailed() async {
        let rig = makeRig()
        rig.session.beginError = BeginFailure()

        await rig.recorder.start()

        #expect(rig.recorder.state == .failed)
        #expect(rig.capture.beginCalls == 0)
        #expect(rig.session.restoreCalls == 1)
    }

    @Test("the audio session is set before the capture begins")
    func sessionBeginsBeforeCapture() async {
        let rig = makeRig()
        await startRecording(rig)
        #expect(rig.log.events == ["session.begin", "capture.begin"])
    }

    @Test("the capture is handed the cap as its hard stop")
    func captureReceivesTheCap() async {
        let rig = makeRig()
        await startRecording(rig)
        #expect(rig.capture.lastMaxMs == VoiceLimits.maxMs)
        rig.recorder.discard()
    }

    @Test("stopping keeps a recording of a second or more")
    func stopKeeps() async {
        let rig = makeRig()
        rig.capture.endMs = 5_300
        await startRecording(rig)

        rig.recorder.stop()

        guard case .finished(let voice) = rig.recorder.state else {
            Issue.record("expected finished, got \(rig.recorder.state)")
            return
        }
        #expect(voice.durationMs == 5_300)
        #expect(fileExists(voice.fileURL))
        #expect(rig.session.restoreCalls == 1)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("the level is silent when idle and the capture's while recording")
    func levelFollowsRecording() async {
        let rig = makeRig()
        #expect(rig.recorder.currentLevel() == 0)

        await startRecording(rig)
        #expect(rig.recorder.currentLevel() == 0.7)

        rig.capture.endMs = 5_000
        rig.recorder.stop()
        #expect(rig.recorder.currentLevel() == 0)
    }

    @Test("discard deletes the file and goes back to idle")
    func discardDeletesTheFile() async {
        let rig = makeRig()
        rig.capture.endMs = 5_000
        await startRecording(rig)
        rig.recorder.stop()
        guard case .finished(let voice) = rig.recorder.state else {
            Issue.record("expected finished")
            return
        }

        rig.recorder.discard()

        #expect(rig.recorder.state == .idle)
        #expect(rig.recorder.remainingSeconds == 60)
        #expect(!fileExists(voice.fileURL))
    }

    @Test("discarding while recording stops the capture and restores the session")
    func discardWhileRecording() async {
        let rig = makeRig()
        rig.capture.endMs = 5_000
        await startRecording(rig)
        let url = rig.capture.lastURL

        rig.recorder.discard()

        #expect(rig.recorder.state == .idle)
        #expect(rig.capture.endCalls == 1)
        #expect(!fileExists(url))
        #expect(rig.session.restoreCalls == 1)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("starting again deletes the previous finished file")
    func startingAgainDeletesThePreviousFile() async {
        let rig = makeRig()
        rig.capture.endMs = 5_000
        await startRecording(rig)
        rig.recorder.stop()
        guard case .finished(let first) = rig.recorder.state else {
            Issue.record("expected finished")
            return
        }
        #expect(fileExists(first.fileURL))

        rig.capture.holdPermission = true
        let starting = Task { await rig.recorder.start() }
        await waitUntil { rig.capture.isAwaitingPermission }
        #expect(rig.recorder.state == .idle)
        #expect(!fileExists(first.fileURL))
        rig.capture.resolvePermission(true)
        await starting.value
        await waitUntil { rig.clock.sleeperCount == 1 }

        #expect(rig.recorder.state == .recording)
        #expect(rig.capture.lastURL != first.fileURL)
        #expect(rig.recorder.remainingSeconds == 60)
        rig.recorder.discard()
    }

    @Test("starting while recording is a no-op")
    func startWhileRecordingIsNoOp() async {
        let rig = makeRig()
        await startRecording(rig)

        await rig.recorder.start()

        #expect(rig.capture.beginCalls == 1)
        #expect(rig.capture.permissionRequests == 1)
        #expect(rig.recorder.state == .recording)
        rig.recorder.discard()
    }

    @Test("stop while idle is a no-op")
    func stopWhileIdleIsNoOp() async {
        let rig = makeRig()

        rig.recorder.stop()

        #expect(rig.recorder.state == .idle)
        #expect(rig.capture.endCalls == 0)
        #expect(rig.session.restoreCalls == 0)
    }

    @Test("the recording is written under the temporary directory as .m4a")
    func fileLivesInTemporaryDirectory() async {
        let rig = makeRig()
        await startRecording(rig)
        let url = rig.capture.lastURL
        #expect(url?.pathExtension == "m4a")
        #expect(url?.deletingLastPathComponent().standardizedFileURL
            == FileManager.default.temporaryDirectory.standardizedFileURL)
        rig.recorder.discard()
    }

    // MARK: - stop / discard / start during the permission prompt

    @Test("discarding during the permission prompt never starts recording")
    func discardDuringPermissionPromptNeverStartsRecording() async {
        let rig = makeRig()
        rig.capture.holdPermission = true
        let starting = Task { await rig.recorder.start() }
        await waitUntil { rig.capture.isAwaitingPermission }

        rig.recorder.discard()
        rig.capture.resolvePermission(true)
        await starting.value

        #expect(rig.recorder.state == .idle)
        #expect(rig.capture.beginCalls == 0)
        #expect(rig.session.beginCalls == 0)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("stopping during the permission prompt never starts recording")
    func stopDuringPermissionPromptNeverStartsRecording() async {
        let rig = makeRig()
        rig.capture.holdPermission = true
        let starting = Task { await rig.recorder.start() }
        await waitUntil { rig.capture.isAwaitingPermission }

        rig.recorder.stop()
        rig.capture.resolvePermission(true)
        await starting.value

        #expect(rig.recorder.state == .idle)
        #expect(rig.capture.beginCalls == 0)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("a refusal after the user already left does not show as denied")
    func refusalAfterLeavingIsIdle() async {
        let rig = makeRig()
        rig.capture.holdPermission = true
        let starting = Task { await rig.recorder.start() }
        await waitUntil { rig.capture.isAwaitingPermission }

        rig.recorder.discard()
        rig.capture.resolvePermission(false)
        await starting.value

        #expect(rig.recorder.state == .idle)
    }

    @Test("starting twice during the permission prompt begins once")
    func startTwiceDuringPermissionPromptBeginsOnce() async {
        let rig = makeRig()
        rig.capture.holdPermission = true
        let first = Task { await rig.recorder.start() }
        await waitUntil { rig.capture.isAwaitingPermission }

        await rig.recorder.start()
        rig.capture.resolvePermission(true)
        await first.value
        await waitUntil { rig.clock.sleeperCount == 1 }

        #expect(rig.capture.permissionRequests == 1)
        #expect(rig.capture.beginCalls == 1)
        #expect(rig.recorder.state == .recording)
        rig.recorder.discard()
    }
}
