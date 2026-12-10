import AVFoundation
import Foundation
import os

/// The real audio engine: an `AVAudioPlayer` over a local file. Deliberately
/// thin: every rule lives in `VoicePlayer`, where a fake can exercise it.
@MainActor
final class SystemVoicePlaybackEngine: NSObject, VoicePlaybackEngine, AVAudioPlayerDelegate {

    var onFinish: (() -> Void)?

    private let player: AVAudioPlayer

    private enum EngineError: Error { case notPlayable }

    static func make(url: URL) throws -> VoicePlaybackEngine {
        try SystemVoicePlaybackEngine(url: url)
    }

    private init(url: URL) throws {
        player = try AVAudioPlayer(contentsOf: url)
        super.init()
        player.isMeteringEnabled = true
        guard player.prepareToPlay() else { throw EngineError.notPlayable }
        player.delegate = self
    }

    var duration: TimeInterval { player.duration }
    var isPlaying: Bool { player.isPlaying }

    var currentTime: TimeInterval {
        get { player.currentTime }
        set { player.currentTime = newValue }
    }

    var level: Double {
        guard player.isPlaying else { return 0 }
        player.updateMeters()
        return VoiceLevel.normalized(decibels: player.averagePower(forChannel: 0))
    }

    func play() -> Bool { player.play() }
    func pause() { player.pause() }
    func stop() { player.stop() }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor [weak self] in self?.onFinish?() }
    }
}

/// Fetches a signed Storage URL into a temp `.m4a` the audio engine can open.
enum VoiceDownload {

    private struct BadResponse: Error {}

    static func toTempFile(from url: URL) async throws -> URL {
        let (downloaded, response) = try await URLSession.shared.download(from: url)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            try? FileManager.default.removeItem(at: downloaded)
            throw BadResponse()
        }
        // The system deletes `downloaded` on its own schedule; the player owns this copy.
        let kept = FileManager.default.temporaryDirectory
            .appendingPathComponent("voice-dl-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        try FileManager.default.moveItem(at: downloaded, to: kept)
        return kept
    }
}
