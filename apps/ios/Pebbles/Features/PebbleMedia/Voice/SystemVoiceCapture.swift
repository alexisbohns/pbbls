import AVFoundation
import UIKit
import os

/// The real microphone: an `AVAudioRecorder` writing AAC, mono, 22 050 Hz,
/// 48 kbps to the file it is given (about 360 KB a minute, under the 400 KB
/// the bucket allows). Deliberately thin: every rule (cap, floor, what an
/// interruption means) lives in `VoiceRecorder`, where a fake can exercise it.
@MainActor
final class SystemVoiceCapture: VoiceCapturing {

    var onInterruption: (() -> Void)?

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-capture")
    private static let settings: [String: Any] = [
        AVFormatIDKey: kAudioFormatMPEG4AAC,
        AVSampleRateKey: 22_050,
        AVNumberOfChannelsKey: 1,
        AVEncoderBitRateKey: 48_000
    ]

    private var recorder: AVAudioRecorder?
    private var observers: [NSObjectProtocol] = []

    func requestPermission() async -> Bool {
        await AVAudioApplication.requestRecordPermission()
    }

    func begin(to url: URL) throws {
        let recorder = try AVAudioRecorder(url: url, settings: Self.settings)
        guard recorder.record(forDuration: TimeInterval(VoiceLimits.maxMs) / 1000) else {
            throw CaptureError.couldNotStart
        }
        self.recorder = recorder
        observeInterruptions()
    }

    /// The length of the file the recorder wrote. An `AVAudioRecorder` that hit
    /// its own hard stop reports `currentTime` 0, so the finished file is the
    /// one reading that is right on every path.
    func end() -> Int {
        guard let recorder else { return 0 }
        let liveSeconds = recorder.isRecording ? recorder.currentTime : 0
        recorder.stop()
        self.recorder = nil
        stopObserving()
        let seconds = Self.fileSeconds(recorder.url) ?? liveSeconds
        return Int((seconds * 1000).rounded())
    }

    // MARK: - Private

    private enum CaptureError: Error { case couldNotStart }

    private static func fileSeconds(_ url: URL) -> TimeInterval? {
        do {
            let file = try AVAudioFile(forReading: url)
            return Double(file.length) / file.processingFormat.sampleRate
        } catch {
            logger.error("could not read the recorded file: \(error.localizedDescription, privacy: .public)")
            return nil
        }
    }

    private func observeInterruptions() {
        let center = NotificationCenter.default
        let began = center.addObserver(
            forName: AVAudioSession.interruptionNotification, object: nil, queue: .main
        ) { [weak self] note in
            let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            guard raw == AVAudioSession.InterruptionType.began.rawValue else { return }
            MainActor.assumeIsolated { self?.onInterruption?() }
        }
        let background = center.addObserver(
            forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.onInterruption?() }
        }
        observers = [began, background]
    }

    private func stopObserving() {
        observers.forEach(NotificationCenter.default.removeObserver)
        observers = []
    }
}
