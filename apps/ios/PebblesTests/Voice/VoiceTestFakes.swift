import Foundation
@testable import Pebbles

// Fakes shared by the voice suites: no audio hardware, no real session.

/// One ordered log both fakes append to, so a test can assert the order
/// of calls across them.
@MainActor
final class EventLog {
    var events: [String] = []
}

/// A `VoiceCapturing` with no audio: it writes a stub file, reports whatever
/// duration the test sets, and lets the test raise an interruption.
@MainActor
final class FakeVoiceCapture: VoiceCapturing {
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

/// An audio engine with no audio: the test sets `currentTime`, reads what the
/// player asked of it, and raises the end of the file.
@MainActor
final class FakeEngine: VoicePlaybackEngine {
    var duration: TimeInterval = 10
    var currentTime: TimeInterval = 0
    private(set) var isPlaying = false
    var onFinish: (() -> Void)?
    var level: Double = 0.4
    var playResult = true

    private(set) var playCalls = 0
    private(set) var pauseCalls = 0
    private(set) var stopCalls = 0

    func play() -> Bool {
        playCalls += 1
        guard playResult else { return false }
        isPlaying = true
        return true
    }

    func pause() {
        pauseCalls += 1
        isPlaying = false
    }

    func stop() {
        stopCalls += 1
        isPlaying = false
    }

    func finish() {
        isPlaying = false
        onFinish?()
    }
}
