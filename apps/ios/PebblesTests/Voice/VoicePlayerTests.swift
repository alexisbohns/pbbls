import Foundation
import Testing
@testable import Pebbles

/// An audio engine with no audio: the test sets `currentTime`, reads what the
/// player asked of it, and raises the end of the file.
@MainActor
private final class FakeEngine: VoicePlaybackEngine {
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

/// Counts the audio-session calls so a test can assert the ambient session
/// came back without touching the real `AVAudioSession`.
@MainActor
private final class PlaybackSessionSpy {
    private(set) var beginCalls = 0
    private(set) var restoreCalls = 0
    var beginError: Error?

    func begin() throws {
        beginCalls += 1
        if let beginError { throw beginError }
    }

    func restore() { restoreCalls += 1 }
}

@MainActor
@Suite("VoicePlayer")
struct VoicePlayerTests {

    @MainActor
    private final class Rig {
        /// Implicitly unwrapped so a test can release the player (`= nil`) and
        /// watch what its teardown does to the fakes.
        var player: VoicePlayer!
        let clock = ManualTestClock()
        let session = PlaybackSessionSpy()
        var engines: [FakeEngine] = []
        var openedURLs: [URL] = []
        var openError: Error?
        var downloadResult: Result<URL, Error>
        var downloadRequests: [URL] = []
        /// When set, a download waits here until the test calls `releaseDownload()`.
        private var downloadGate: CheckedContinuation<Void, Never>?
        private(set) var isDownloadWaiting = false
        var holdsDownloads = false

        var engine: FakeEngine? { engines.last }

        init(downloadResult: Result<URL, Error>) {
            self.downloadResult = downloadResult
            // The closures below capture `self` weakly: they are only created
            // once all stored properties are set.
            let holder = Holder()
            player = VoicePlayer(
                clock: clock,
                makeEngine: { url in try holder.rig?.open(url) ?? FakeEngine() },
                download: { url in try await holder.rig?.fetch(url) ?? url },
                beginSession: { try holder.rig?.session.begin() },
                restoreSession: { holder.rig?.session.restore() }
            )
            holder.rig = self
            self.holder = holder
        }

        private var holder: Holder?

        func open(_ url: URL) throws -> FakeEngine {
            if let openError { throw openError }
            openedURLs.append(url)
            let engine = FakeEngine()
            engines.append(engine)
            return engine
        }

        func fetch(_ url: URL) async throws -> URL {
            downloadRequests.append(url)
            if holdsDownloads {
                isDownloadWaiting = true
                await withCheckedContinuation { downloadGate = $0 }
                isDownloadWaiting = false
            }
            return try downloadResult.get()
        }

        func releaseDownload() {
            downloadGate?.resume()
            downloadGate = nil
        }
    }

    /// Breaks the init-order knot between the rig and the player's closures.
    @MainActor
    private final class Holder {
        weak var rig: Rig?
    }

    private func makeRig(download: Result<URL, Error>? = nil) throws -> Rig {
        let file = FileManager.default.temporaryDirectory
            .appendingPathComponent("test-dl-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        try Data("stub".utf8).write(to: file)
        return Rig(downloadResult: download ?? .success(file))
    }

    private func waitUntil(_ condition: () -> Bool) async {
        let deadline = ContinuousClock.now + .seconds(5)
        while !condition(), ContinuousClock.now < deadline {
            await Task.yield()
        }
    }

    private func exists(_ url: URL?) -> Bool {
        guard let url else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    private let local = URL(fileURLWithPath: "/tmp/local-voice.m4a")

    // MARK: - Loading

    @Test("a stored voice whose signed URL fails is unavailable")
    func playerMissingFileIsUnavailable() async throws {
        let rig = try makeRig()
        let repo = FakeVoiceRepository()
        repo.signedURLResult = .failure(FakeVoiceFailure(tag: "gone"))

        await rig.player.load(storagePath: "u/v/voice.m4a", repo: repo)

        #expect(rig.player.state == .unavailable)
        #expect(rig.engines.isEmpty)
        #expect(rig.downloadRequests.isEmpty)
    }

    @Test("a stored voice whose download fails is unavailable")
    func failedDownloadIsUnavailable() async throws {
        let rig = try makeRig(download: .failure(FakeVoiceFailure(tag: "offline")))

        await rig.player.load(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository())

        #expect(rig.player.state == .unavailable)
    }

    @Test("a file the audio engine cannot open is unavailable")
    func unplayableFileIsUnavailable() async throws {
        let rig = try makeRig()
        rig.openError = FakeVoiceFailure(tag: "corrupt")

        await rig.player.load(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository())
        #expect(rig.player.state == .unavailable)

        rig.player.load(local: local)
        #expect(rig.player.state == .unavailable)
    }

    @Test("a stored voice downloads, then is ready to play from the local copy")
    func storedVoiceDownloadsThenIsReady() async throws {
        let rig = try makeRig()
        let repo = FakeVoiceRepository()
        let signed = URL(fileURLWithPath: "/tmp/signed-voice.m4a")
        repo.signedURLResult = .success(signed)

        await rig.player.load(storagePath: "u/v/voice.m4a", repo: repo)

        #expect(repo.signedURLRequests == ["u/v/voice.m4a"])
        #expect(rig.downloadRequests == [signed])
        #expect(rig.player.state == .ready)
        #expect(rig.player.progress == 0)
        #expect(rig.openedURLs.count == 1)
    }

    @Test("stopping during a stored voice's download cancels the load")
    func stopDuringAStorageLoadCancelsIt() async throws {
        let file = FileManager.default.temporaryDirectory
            .appendingPathComponent("test-dl-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        try Data("stub".utf8).write(to: file)
        let rig = try makeRig(download: .success(file))
        rig.holdsDownloads = true
        let player = try #require(rig.player)

        let load = Task { await player.load(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository()) }
        await waitUntil { rig.isDownloadWaiting }
        #expect(player.state == .loading)

        player.stop()
        #expect(player.state == .idle)
        let restoresAfterStop = rig.session.restoreCalls

        rig.releaseDownload()
        await load.value

        #expect(player.state == .idle)
        #expect(rig.engines.isEmpty)
        #expect(rig.session.beginCalls == 0)
        #expect(rig.session.restoreCalls == restoresAfterStop)
        #expect(!exists(file))
    }

    @Test("toggling after a cancelled load does nothing")
    func toggleAfterACancelledLoadDoesNothing() async throws {
        let rig = try makeRig()
        rig.holdsDownloads = true
        let player = try #require(rig.player)

        let load = Task { await player.load(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository()) }
        await waitUntil { rig.isDownloadWaiting }
        player.stop()
        rig.releaseDownload()
        await load.value

        player.toggle()

        #expect(player.state == .idle)
        #expect(rig.engines.isEmpty)
        #expect(rig.session.beginCalls == 0)
    }

    @Test("a local voice is ready at once and its file is left alone")
    func localVoiceIsReady() throws {
        let rig = try makeRig()
        rig.player.load(local: local)

        #expect(rig.player.state == .ready)
        #expect(rig.openedURLs == [local])
    }

    @Test("the temp download goes when a new source is loaded")
    func downloadIsDeletedWhenANewSourceLoads() async throws {
        let rig = try makeRig()
        await rig.player.load(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository())
        let downloaded = try #require(rig.openedURLs.first)
        #expect(exists(downloaded))

        rig.player.load(local: local)

        #expect(!exists(downloaded))
    }

    @Test("the temp download goes when the player is torn down")
    func downloadIsDeletedWhenThePlayerIsReleased() async throws {
        var rig: Rig? = try makeRig()
        await rig?.player.load(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository())
        let downloaded = try #require(rig?.openedURLs.first)
        #expect(exists(downloaded))

        rig = nil

        #expect(!exists(downloaded))
    }

    @Test("toggling before anything is loaded does nothing")
    func toggleBeforeLoadDoesNothing() throws {
        let rig = try makeRig()

        rig.player.toggle()

        #expect(rig.player.state == .idle)
        #expect(rig.session.beginCalls == 0)
    }

    // MARK: - Playing

    @Test("toggle plays, pauses and plays again")
    func toggleCyclesPlayAndPause() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)

        rig.player.toggle()
        #expect(rig.player.state == .playing)
        #expect(rig.session.beginCalls == 1)
        #expect(engine.playCalls == 1)

        rig.player.toggle()
        #expect(rig.player.state == .paused)
        #expect(engine.pauseCalls == 1)

        rig.player.toggle()
        #expect(rig.player.state == .playing)
        #expect(engine.playCalls == 2)
        #expect(rig.session.beginCalls == 2)
    }

    @Test("progress follows the engine on the clock while playing")
    func progressFollowsTheEngine() async throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        await waitUntil { rig.clock.sleeperCount == 1 }

        engine.currentTime = 2.5
        rig.clock.advance(by: .milliseconds(100))
        await waitUntil { rig.player.progress > 0 }
        #expect(rig.player.progress == 0.25)

        await waitUntil { rig.clock.sleeperCount == 1 }
        engine.currentTime = 5
        rig.clock.advance(by: .milliseconds(100))
        await waitUntil { rig.player.progress == 0.5 }
        #expect(rig.player.progress == 0.5)
    }

    @Test("pausing keeps the progress and stops the clock")
    func pausingKeepsProgress() async throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        await waitUntil { rig.clock.sleeperCount == 1 }
        engine.currentTime = 4

        rig.player.toggle()

        #expect(rig.player.state == .paused)
        #expect(rig.player.progress == 0.4)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("seeking moves the engine and the progress, clamped")
    func seekMovesTheEngine() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)

        rig.player.seek(to: 0.3)
        #expect(engine.currentTime == 3)
        #expect(rig.player.progress == 0.3)

        rig.player.seek(to: 7)
        #expect(engine.currentTime == 10)
        #expect(rig.player.progress == 1)

        rig.player.seek(to: -1)
        #expect(engine.currentTime == 0)
    }

    @Test("finishing by itself returns to ready and restores the ambient session")
    func finishingRestoresAmbientAndReturnsToReady() async throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        await waitUntil { rig.clock.sleeperCount == 1 }
        engine.currentTime = 9
        rig.clock.advance(by: .milliseconds(100))
        await waitUntil { rig.player.progress > 0 }
        let restoredBefore = rig.session.restoreCalls

        engine.finish()

        #expect(rig.player.state == .ready)
        #expect(rig.player.progress == 0)
        #expect(engine.currentTime == 0)
        #expect(rig.session.restoreCalls == restoredBefore + 1)
        #expect(rig.clock.sleeperCount == 0)

        rig.player.toggle()
        #expect(rig.player.state == .playing)
    }

    @Test("the level is silent until the voice plays, then the engine's")
    func levelFollowsPlayback() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        #expect(rig.player.currentLevel() == 0)

        rig.player.toggle()
        #expect(rig.player.currentLevel() == 0.4)

        rig.player.toggle()
        #expect(rig.player.state == .paused)
        #expect(rig.player.currentLevel() == 0)
    }

    @Test("the finish counter moves only when the voice ends by itself")
    func finishCountCountsNaturalEnds() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        #expect(rig.player.finishCount == 0)
        rig.player.toggle()

        engine.finish()
        #expect(rig.player.finishCount == 1)

        rig.player.toggle()
        rig.player.stop()
        #expect(rig.player.finishCount == 1)

        rig.player.toggle()
        rig.player.toggle()
        #expect(rig.player.finishCount == 1)

        rig.player.load(local: local)
        #expect(rig.player.finishCount == 1)
    }

    @Test("stopping halts playback, rewinds and restores the ambient session")
    func stopRestoresAmbient() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        engine.currentTime = 6
        let restoredBefore = rig.session.restoreCalls

        rig.player.stop()

        #expect(rig.player.state == .ready)
        #expect(rig.player.progress == 0)
        #expect(engine.stopCalls >= 1)
        #expect(engine.currentTime == 0)
        #expect(rig.session.restoreCalls == restoredBefore + 1)
        #expect(rig.clock.sleeperCount == 0)
    }

    @Test("stopping is safe in every state")
    func stopIsSafeAnywhere() async throws {
        let rig = try makeRig()
        rig.player.stop()
        #expect(rig.player.state == .idle)

        let repo = FakeVoiceRepository()
        repo.signedURLResult = .failure(FakeVoiceFailure(tag: "gone"))
        await rig.player.load(storagePath: "u/v/voice.m4a", repo: repo)
        rig.player.stop()
        #expect(rig.player.state == .unavailable)
    }

    @Test("loading a new source stops the old one first")
    func loadingANewSourceStopsTheOldOne() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let old = try #require(rig.engine)
        rig.player.toggle()
        #expect(old.isPlaying)

        let other = URL(fileURLWithPath: "/tmp/other-voice.m4a")
        rig.player.load(local: other)

        #expect(old.stopCalls >= 1)
        #expect(!old.isPlaying)
        #expect(rig.player.state == .ready)
        #expect(rig.player.progress == 0)
        #expect(rig.engines.count == 2)
        #expect(rig.openedURLs == [local, other])
    }

    @Test("an engine that stops on its own leaves the voice paused")
    func aStalledEngineLeavesTheVoicePaused() async throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        await waitUntil { rig.clock.sleeperCount == 1 }

        engine.pause()
        rig.clock.advance(by: .milliseconds(100))
        await waitUntil { rig.player.state != .playing }

        #expect(rig.player.state == .paused)
    }

    @Test("a session that will not start leaves the voice ready")
    func sessionFailureLeavesTheVoiceReady() throws {
        let rig = try makeRig()
        rig.session.beginError = FakeVoiceFailure(tag: "busy")
        rig.player.load(local: local)
        let restoredBefore = rig.session.restoreCalls

        rig.player.toggle()

        #expect(rig.player.state == .ready)
        #expect(rig.engine?.playCalls == 0)
        // `beginPlayback` may have set the category before it threw.
        #expect(rig.session.restoreCalls == restoredBefore + 1)
    }

    @Test("pausing gives the audio session back to ambient")
    func pausingRestoresAmbient() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        rig.player.toggle()
        let restoredBefore = rig.session.restoreCalls

        rig.player.toggle()

        #expect(rig.player.state == .paused)
        #expect(rig.session.restoreCalls == restoredBefore + 1)
    }

    @Test("resuming begins playback again")
    func resumingBeginsPlaybackAgain() throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        rig.player.toggle()
        rig.player.toggle()
        #expect(rig.session.beginCalls == 1)

        rig.player.toggle()

        #expect(rig.player.state == .playing)
        #expect(rig.session.beginCalls == 2)
        #expect(rig.engine?.playCalls == 2)
    }

    @Test("releasing a paused player leaves the session on ambient")
    func releasingAPausedPlayerLeavesAmbient() async throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        rig.player.toggle()
        let restoredBefore = rig.session.restoreCalls
        #expect(engine.stopCalls == 0)

        rig.player = nil
        await waitUntil { rig.session.restoreCalls > restoredBefore && engine.stopCalls > 0 }

        #expect(rig.session.restoreCalls > restoredBefore)
        #expect(!engine.isPlaying)
        #expect(engine.stopCalls > 0)
    }

    @Test("releasing a playing player stops the engine and restores ambient")
    func releasingAPlayingPlayerStopsTheEngineAndRestoresAmbient() async throws {
        let rig = try makeRig()
        rig.player.load(local: local)
        let engine = try #require(rig.engine)
        rig.player.toggle()
        await waitUntil { rig.clock.sleeperCount == 1 }
        #expect(engine.isPlaying)

        rig.player = nil
        await waitUntil { rig.session.restoreCalls >= 1 && engine.stopCalls >= 1 }

        #expect(!engine.isPlaying)
        #expect(engine.stopCalls >= 1)
        #expect(rig.session.restoreCalls >= 1)
        // The ticker let go with the player: nothing is left on the clock.
        await waitUntil { rig.clock.sleeperCount == 0 }
        #expect(rig.clock.sleeperCount == 0)
    }
}
