import AVFoundation
import UIKit
import os

/// The real microphone: an `AVAudioRecorder` writing AAC, mono, 22 050 Hz,
/// 48 kbps to the file it is given (about 360 KB a minute, under the 400 KB
/// the bucket allows). Deliberately thin: every rule (cap, floor, what an
/// interruption means) lives in `VoiceRecorder`, where a fake can exercise it.
@MainActor
final class SystemVoiceCapture: NSObject, VoiceCapturing {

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
    private var maxMs = 0

    func requestPermission() async -> Bool {
        await AVAudioApplication.requestRecordPermission()
    }

    func begin(to url: URL, maxMs: Int) throws {
        let recorder = try AVAudioRecorder(url: url, settings: Self.settings)
        recorder.isMeteringEnabled = true
        guard recorder.record(forDuration: TimeInterval(maxMs) / 1000) else {
            throw CaptureError.couldNotStart
        }
        self.recorder = recorder
        self.maxMs = maxMs
        observeInterruptions()
    }

    var level: Double {
        guard let recorder, recorder.isRecording else { return 0 }
        recorder.updateMeters()
        return VoiceLevel.normalized(decibels: recorder.averagePower(forChannel: 0))
    }

    /// How long was recorded, best reading first: the length of the finished
    /// file; else, if the recorder had already stopped itself (the
    /// `record(forDuration:)` hard stop), the limit; else the recorder's own
    /// time read just before stopping. An `AVAudioRecorder` reports
    /// `currentTime` 0 once stopped, so the live reading is only valid before
    /// `stop()`.
    ///
    /// Whether the hard stop fired is read here, from `isRecording`, before
    /// `stop()`, and not from `audioRecorderDidFinishRecording`: that callback
    /// also fires for our own `stop()`, and a late one could mark the NEXT
    /// recording as stopped by the limit. So the recorder has no delegate.
    func end() -> Int {
        guard let recorder else { return 0 }
        let stoppedItself = !recorder.isRecording
        let liveSeconds = stoppedItself ? 0 : recorder.currentTime
        recorder.stop()
        self.recorder = nil
        stopObserving()
        if let seconds = Self.fileSeconds(recorder.url), seconds > 0 {
            return Int((seconds * 1000).rounded())
        }
        if stoppedItself { return maxMs }
        return Int((liveSeconds * 1000).rounded())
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
