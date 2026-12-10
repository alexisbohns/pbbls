import Foundation
import Observation
import os

/// The audio-engine seam. `SystemVoicePlaybackEngine` (an `AVAudioPlayer`) is
/// the real one; tests use a fake, so the player's rules never need audio.
@MainActor
protocol VoicePlaybackEngine: AnyObject {
    /// Seconds.
    var duration: TimeInterval { get }
    var currentTime: TimeInterval { get set }
    var isPlaying: Bool { get }
    /// Raised when playback reaches the end of the file by itself.
    var onFinish: (() -> Void)? { get set }
    /// How loud it is right now, 0 to 1. Read each frame by the machine; only
    /// meaningful while playing.
    var level: Double { get }
    /// False when the engine could not start.
    func play() -> Bool
    func pause()
    func stop()
}

/// Plays one voice note (#1728): a pending recording from its local file, or a
/// stored one, which is downloaded to a temp file first (it is at most a
/// megabyte) and then played locally.
///
/// Progress follows the injected clock, so tests drive it without waiting.
/// `makeEngine`, `download` and the two session closures default to the real
/// implementations; tests pass fakes.
@MainActor
@Observable
final class VoicePlayer {

    enum State: Equatable {
        case idle
        case loading
        case ready
        case playing
        case paused
        case unavailable
    }

    private(set) var state: State = .idle
    /// 0 to 1.
    private(set) var progress: Double = 0
    /// Bumped each time playback reaches the end by itself (not on `stop()`,
    /// `pause()` or a new load), so a view can react to the finish.
    private(set) var finishCount = 0

    @ObservationIgnored private let clock: any Clock<Duration>
    @ObservationIgnored private let makeEngine: @MainActor (URL) throws -> VoicePlaybackEngine
    @ObservationIgnored private let download: (URL) async throws -> URL
    @ObservationIgnored private let beginSession: () throws -> Void
    @ObservationIgnored private let restoreSession: () -> Void
    @ObservationIgnored private var engine: VoicePlaybackEngine?
    @ObservationIgnored private var downloadedFile: URL?
    @ObservationIgnored private var ticker: Task<Void, Never>?
    /// Bumped by every load, so an older load that finishes late is dropped.
    @ObservationIgnored private var loadGeneration = 0
    @ObservationIgnored private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-player")

    private static let tickMs = 100

    init(
        clock: any Clock<Duration> = ContinuousClock(),
        makeEngine: @escaping @MainActor (URL) throws -> VoicePlaybackEngine = SystemVoicePlaybackEngine.make,
        download: @escaping (URL) async throws -> URL = VoiceDownload.toTempFile,
        beginSession: @escaping () throws -> Void = VoiceAudioSession.beginPlayback,
        restoreSession: @escaping () -> Void = VoiceAudioSession.restoreAmbient
    ) {
        self.clock = clock
        self.makeEngine = makeEngine
        self.download = download
        self.beginSession = beginSession
        self.restoreSession = restoreSession
    }

    /// A released player must not leave a voice playing or the audio session
    /// on `.playback`. A `@MainActor` class's deinit is not main-actor
    /// isolated, so the engine and the session are handed to a main-actor task
    /// (a player is released on the main thread in practice, but a hop is
    /// correct wherever it is). The task captures the engine and the restore
    /// closure, never `self`, which is already gone. The ticker holds the
    /// player only weakly (see `startTicker`), so releasing it ends playback
    /// here rather than letting the clock loop keep it alive. The temp
    /// download is deleted right away.
    deinit {
        ticker?.cancel()
        if let downloadedFile { try? FileManager.default.removeItem(at: downloadedFile) }
        guard let engine else { return }
        let restore = restoreSession
        Task { @MainActor in
            engine.stop()
            restore()
        }
    }

    // MARK: - Loading

    /// A pending voice, played from its local recording. The file stays the
    /// caller's: the player never deletes it.
    func load(local url: URL) {
        beginLoading()
        attachEngine(for: url)
    }

    /// A stored voice: asks for a signed URL, downloads the file, plays it
    /// locally. `.unavailable` when the URL, the download or the audio fails.
    func load(storagePath: String, repo: PebbleVoiceRepositoryProtocol) async {
        let generation = beginLoading()
        state = .loading

        let remote: URL
        do {
            remote = try await repo.signedURL(storagePath: storagePath)
        } catch {
            fail("signed URL failed", generation: generation, error: error)
            return
        }
        // Stopped, or a newer source loaded, while the URL was coming: no download.
        guard generation == loadGeneration else { return }

        let file: URL
        do {
            file = try await download(remote)
        } catch {
            fail("download failed", generation: generation, error: error)
            return
        }

        guard generation == loadGeneration else {
            Self.remove(file)
            return
        }
        downloadedFile = file
        attachEngine(for: file)
    }

    // MARK: - Transport

    /// Play from ready or paused, pause from playing; nothing otherwise.
    func toggle() {
        guard let engine else { return }
        switch state {
        case .ready, .paused:
            do {
                try beginSession()
            } catch {
                Self.logger.error("could not begin playback: \(error.localizedDescription, privacy: .private)")
                // `beginPlayback` sets the category before it activates, so a
                // failed activation has still left the session off ambient.
                restoreSession()
                return
            }
            guard engine.play() else {
                Self.logger.error("the audio engine would not start")
                restoreSession()
                return
            }
            state = .playing
            startTicker()
        case .playing:
            engine.pause()
            stopTicker()
            refreshProgress()
            state = .paused
            // Every state but playing rests on the ambient session; resuming
            // begins playback again.
            restoreSession()
        case .idle, .loading, .unavailable:
            break
        }
    }

    /// How loud the voice is right now, 0 to 1: the engine's level while
    /// playing, silence otherwise. A plain method, not an observed property:
    /// the host polls it every frame.
    func currentLevel() -> Double {
        state == .playing ? (engine?.level ?? 0) : 0
    }

    /// Jump to `fraction` (clamped to 0...1) of the voice.
    func seek(to fraction: Double) {
        guard let engine, [.ready, .playing, .paused].contains(state) else { return }
        let clamped = min(max(fraction, 0), 1)
        engine.currentTime = clamped * engine.duration
        progress = clamped
    }

    /// Halts playback and gives the audio session back. Safe in any state; the
    /// views call it when they disappear. A load still in flight is cancelled:
    /// its late completion attaches nothing (and deletes its own download), and
    /// the player is `.idle`, so nothing can start playing after the user left.
    func stop() {
        if state == .loading {
            loadGeneration += 1
            state = .idle
        }
        stopTicker()
        if let engine {
            engine.stop()
            engine.currentTime = 0
            if state == .playing || state == .paused { state = .ready }
        }
        progress = 0
        restoreSession()
    }

    // MARK: - Private

    /// Stops the old source, forgets it and returns the generation of the load
    /// that starts now.
    @discardableResult
    private func beginLoading() -> Int {
        stop()
        loadGeneration += 1
        engine = nil
        if let downloadedFile { Self.remove(downloadedFile) }
        downloadedFile = nil
        state = .idle
        return loadGeneration
    }

    private func attachEngine(for url: URL) {
        do {
            let engine = try makeEngine(url)
            engine.onFinish = { [weak self, weak engine] in
                guard let self, let engine else { return }
                self.finished(engine)
            }
            self.engine = engine
            state = .ready
        } catch {
            Self.logger.error("could not open the voice: \(error.localizedDescription, privacy: .private)")
            state = .unavailable
        }
    }

    /// `step` is a fixed phrase and stays readable; the error text can carry a
    /// signed URL or a path, so it is private, as in `PebbleVoiceRepository`.
    private func fail(_ step: String, generation: Int, error: Error) {
        guard generation == loadGeneration else { return }
        Self.logger.error("\(step, privacy: .public): \(error.localizedDescription, privacy: .private)")
        // A load abandoned by its caller is not a missing voice.
        state = error is CancellationError ? .idle : .unavailable
    }

    private func finished(_ finishedEngine: VoicePlaybackEngine) {
        guard let engine, engine === finishedEngine else { return }
        finishCount += 1
        stopTicker()
        engine.currentTime = 0
        progress = 0
        state = .ready
        restoreSession()
    }

    /// The loop owns only the clock; the player is reached through a weak
    /// closure on each tick, so a released player is not kept alive by it.
    private func startTicker() {
        stopTicker()
        let clock = self.clock
        ticker = Task { [weak self] in
            await Self.runTicker(clock) { self?.tick() ?? false }
        }
    }

    private func stopTicker() {
        ticker?.cancel()
        ticker = nil
    }

    /// Calls `tick` every `tickMs` on the injected clock until it says to stop
    /// (or the task is cancelled), one deadline per step measured from the
    /// start so ticks do not drift.
    private nonisolated static func runTicker<C: Clock>(
        _ clock: C,
        tick: @MainActor () -> Bool
    ) async where C.Duration == Duration {
        let start = clock.now
        var count = 0
        while !Task.isCancelled {
            count += 1
            do {
                try await clock.sleep(until: start.advanced(by: .milliseconds(count * tickMs)), tolerance: nil)
            } catch {
                return
            }
            guard await tick() else { return }
        }
    }

    /// One progress step. False ends the loop: not playing any more, or an
    /// engine that stopped without saying so (a call took the audio), which
    /// leaves the voice paused rather than stuck on playing.
    private func tick() -> Bool {
        guard state == .playing, let engine else { return false }
        refreshProgress()
        if !engine.isPlaying {
            state = .paused
            restoreSession()
            return false
        }
        return true
    }

    private func refreshProgress() {
        guard let engine, engine.duration > 0 else { return }
        progress = min(max(engine.currentTime / engine.duration, 0), 1)
    }

    private static func remove(_ url: URL) {
        try? FileManager.default.removeItem(at: url)
    }
}
