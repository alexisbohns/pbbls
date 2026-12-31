import Foundation
import Testing
@testable import Pebbles

/// An audio engine with no audio.
@MainActor
private final class StubEngine: VoicePlaybackEngine {
    var duration: TimeInterval = 10
    var currentTime: TimeInterval = 0
    private(set) var isPlaying = false
    var onFinish: (() -> Void)?
    var level: Double = 0
    private(set) var playCalls = 0

    func play() -> Bool {
        playCalls += 1
        isPlaying = true
        return true
    }

    func pause() { isPlaying = false }
    func stop() { isPlaying = false }
}

/// Holds a download until the test lets it go.
@MainActor
private final class DownloadGate {
    private var continuation: CheckedContinuation<Void, Never>?
    private(set) var isWaiting = false
    private var isOpen = false

    func wait() async {
        guard !isOpen else { return }
        isWaiting = true
        await withCheckedContinuation { continuation = $0 }
        isWaiting = false
    }

    /// Lets the waiting download go, and every later one.
    func release() {
        isOpen = true
        continuation?.resume()
        continuation = nil
    }
}

/// The replay rule of a saved moment's voice (#1728): load on the first tap,
/// play only when that load finished and the user has not left, ignore a tap
/// while a start runs, and leave nothing playing after `stop()`.
@MainActor
@Suite("VoicePlayback")
struct VoicePlaybackTests {

    private final class Engines {
        var made: [StubEngine] = []
    }

    private struct Rig {
        let playback: VoicePlayback
        let repo: FakeVoiceRepository
        let gate: DownloadGate?
        let engines: Engines
    }

    private func makeRig(holdsDownload: Bool = false) -> Rig {
        let engines = Engines()
        let gate = holdsDownload ? DownloadGate() : nil
        let player = VoicePlayer(
            clock: ManualTestClock(),
            makeEngine: { _ in
                let engine = StubEngine()
                engines.made.append(engine)
                return engine
            },
            download: { url in
                await gate?.wait()
                return url
            },
            beginSession: {},
            restoreSession: {}
        )
        return Rig(playback: VoicePlayback(player: player), repo: FakeVoiceRepository(), gate: gate, engines: engines)
    }

    private func waitUntilDownloading(_ rig: Rig) async {
        for _ in 0..<200 where rig.gate?.isWaiting != true { await Task.yield() }
    }

    @Test("one key: the first tap loads and plays, the next pauses, the next goes on, with one download")
    func oneKey() async {
        let rig = makeRig()
        func tap() { rig.playback.toggle(storagePath: "u/v/voice.m4a") { rig.repo } }
        tap()
        for _ in 0..<200 where rig.playback.player.state != .playing { await Task.yield() }
        #expect(rig.playback.player.state == .playing)
        tap()
        #expect(rig.playback.player.state == .paused)
        tap()
        #expect(rig.playback.player.state == .playing)
        #expect(rig.repo.signedURLRequests == ["u/v/voice.m4a"])
    }

    @Test
    func theFirstTapLoadsTheStoredVoiceAndPlaysIt() async {
        let rig = makeRig()
        await rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)?.value
        #expect(rig.repo.signedURLRequests == ["u/v/voice.m4a"])
        #expect(rig.playback.player.state == .playing)
        #expect(rig.engines.made.last?.playCalls == 1)
    }

    @Test
    func nothingLoadsUntilTheFirstTap() {
        let rig = makeRig()
        #expect(rig.playback.player.state == .idle)
        #expect(rig.repo.signedURLRequests.isEmpty)
    }

    @Test
    func aTapWhileTheStartRunsDoesNothing() async {
        let rig = makeRig(holdsDownload: true)
        let first = rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)
        await waitUntilDownloading(rig)
        #expect(rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo) == nil)
        rig.gate?.release()
        await first?.value
        #expect(rig.repo.signedURLRequests.count == 1)
        #expect(rig.playback.player.state == .playing)
        #expect(rig.engines.made.count == 1)
    }

    @Test
    func stopWhileLoadingLeavesNothingToPlay() async {
        let rig = makeRig(holdsDownload: true)
        let task = rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)
        await waitUntilDownloading(rig)
        rig.playback.stop()
        rig.gate?.release()
        await task?.value
        #expect(rig.playback.player.state == .idle)
        #expect(rig.engines.made.isEmpty)
    }

    @Test
    func aTapAfterAStopStartsAgain() async {
        let rig = makeRig(holdsDownload: true)
        let stale = rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)
        await waitUntilDownloading(rig)
        rig.playback.stop()
        let again = rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)
        #expect(again != nil)
        rig.gate?.release()
        await stale?.value
        await again?.value
    }

    @Test
    func stopAfterPlayingRewindsAndRests() async {
        let rig = makeRig()
        await rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)?.value
        rig.playback.stop()
        #expect(rig.playback.player.state == .ready)
        #expect(rig.playback.player.progress == 0)
    }

    @Test
    func aSignedUrlThatFailsLeavesTheVoiceUnavailable() async {
        let rig = makeRig()
        rig.repo.signedURLResult = .failure(FakeVoiceFailure(tag: "gone"))
        await rig.playback.play(storagePath: "u/v/voice.m4a", repo: rig.repo)?.value
        #expect(rig.playback.player.state == .unavailable)
        #expect(rig.engines.made.isEmpty)
    }

    @Test
    func aDownloadThatFailsLeavesTheVoiceUnavailable() async {
        let failing = VoicePlayer(
            clock: ManualTestClock(),
            makeEngine: { _ in StubEngine() },
            download: { _ in throw FakeVoiceFailure(tag: "offline") },
            beginSession: {},
            restoreSession: {}
        )
        let playback = VoicePlayback(player: failing)
        await playback.play(storagePath: "u/v/voice.m4a", repo: FakeVoiceRepository())?.value
        #expect(failing.state == .unavailable)
    }
}
