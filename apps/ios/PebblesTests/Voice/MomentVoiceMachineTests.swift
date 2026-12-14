import Foundation
import Testing
@testable import Pebbles

/// Holds a download until the test lets it go.
@MainActor
private final class HeldDownload {
    private var continuation: CheckedContinuation<Void, Never>?
    private(set) var isWaiting = false
    private var isOpen = false

    func wait() async {
        guard !isOpen else { return }
        isWaiting = true
        await withCheckedContinuation { continuation = $0 }
        isWaiting = false
    }

    func release() {
        isOpen = true
        continuation?.resume()
        continuation = nil
    }
}

/// The magnéto drawn inline on a saved moment's page: the listening machine over
/// the page's `VoicePlayback`. Asserted on the model and the playback, not on views.
@MainActor
@Suite("Moment voice machine")
struct MomentVoiceMachineTests {

    private static let note = VoiceNote(id: UUID(), storagePath: "u/v/voice.m4a", durationMs: 42_000)

    private final class Engines {
        var made: [FakeEngine] = []
    }

    private struct Rig {
        let model: VoiceListeningSheetModel
        let playback: VoicePlayback
        let repo: FakeVoiceRepository
        let download: HeldDownload?
        let engines: Engines
        let t0 = ContinuousClock.now
    }

    private func makeRig(holdsDownload: Bool = false, hasService: Bool = true) -> Rig {
        let engines = Engines()
        let held = holdsDownload ? HeldDownload() : nil
        let player = VoicePlayer(
            clock: ManualTestClock(),
            makeEngine: { _ in
                let engine = FakeEngine()
                engines.made.append(engine)
                return engine
            },
            download: { url in
                await held?.wait()
                return url
            },
            beginSession: {},
            restoreSession: {}
        )
        let playback = VoicePlayback(player: player)
        let repo = FakeVoiceRepository()
        let model = MomentVoiceMachine.makeModel(
            voice: Self.note, playback: playback, date: nil,
            repository: { hasService ? repo : nil }
        )
        return Rig(model: model, playback: playback, repo: repo, download: held, engines: engines)
    }

    private func snapshot(_ rig: Rig) -> VoiceMachineSnapshot {
        rig.model.machine.snapshot(now: rig.t0)
    }

    private func waitUntilDownloading(_ rig: Rig) async {
        for _ in 0..<200 where rig.download?.isWaiting != true { await Task.yield() }
    }

    private func waitUntil(_ rig: Rig, _ state: VoicePlayer.State) async {
        for _ in 0..<200 where rig.playback.player.state != state { await Task.yield() }
    }

    @Test
    func nothingLoadsUntilTheFirstTap() {
        let rig = makeRig()
        #expect(rig.playback.player.state == .idle)
        #expect(rig.repo.signedURLRequests.isEmpty)
    }

    @Test
    func firstPlayLoadsOnce() async {
        let rig = makeRig(holdsDownload: true)
        rig.model.machine.send(.play)
        await waitUntilDownloading(rig)
        rig.model.machine.send(.play)
        rig.download?.release()
        await waitUntil(rig, .playing)
        #expect(rig.repo.signedURLRequests == ["u/v/voice.m4a"])
        #expect(rig.playback.player.state == .playing)
        #expect(rig.engines.made.count == 1)
        #expect(rig.engines.made.first?.playCalls == 1)
    }

    @Test
    func voiceUnavailable() async {
        let rig = makeRig()
        rig.repo.signedURLResult = .failure(FakeVoiceFailure(tag: "gone"))
        rig.model.machine.send(.play)
        await waitUntil(rig, .unavailable)
        #expect(rig.playback.player.state == .unavailable)
        let snapshot = snapshot(rig)
        #expect(snapshot.phase == .unavailable)
        #expect(!snapshot.canPlay)
        #expect(!snapshot.canStop)
        #expect(!snapshot.canRecord)
        #expect(!snapshot.canRedo)
    }

    @Test
    func stopOnLeave() async {
        let rig = makeRig(holdsDownload: true)
        rig.model.machine.send(.play)
        await waitUntilDownloading(rig)
        rig.playback.stop()
        rig.download?.release()
        for _ in 0..<50 { await Task.yield() }
        #expect(rig.playback.player.state == .idle)
        #expect(rig.engines.made.isEmpty)
    }

    @Test
    func aMissingServiceLoadsNothing() async {
        let rig = makeRig(hasService: false)
        rig.model.machine.send(.play)
        for _ in 0..<20 { await Task.yield() }
        #expect(rig.playback.player.state == .idle)
        #expect(rig.repo.signedURLRequests.isEmpty)
    }
}
