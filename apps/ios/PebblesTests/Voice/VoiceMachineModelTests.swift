import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("Voice machine model")
struct VoiceMachineModelTests {

    @MainActor
    private final class Rig {
        let capture = FakeVoiceCapture()
        let recorderClock = ManualTestClock()
        let playerClock = ManualTestClock()
        let engine = FakeEngine()
        let recorder: VoiceRecorder
        let player: VoicePlayer
        var model: VoiceMachineModel!
        var keptMs: Int?
        var upload: AttachedVoice.UploadState?
        var redoCalls = 0
        var retryCalls = 0
        var firstPlayCalls = 0
        /// How many times the engine had been stopped when `onRedo` ran.
        var engineStopsAtRedo: Int?
        let t0 = ContinuousClock.now

        init(withRecorder: Bool = true, allowsRedo: Bool = true, keptMs: Int? = nil) {
            self.keptMs = keptMs
            recorder = VoiceRecorder(
                capture: capture,
                clock: recorderClock,
                beginSession: {},
                restoreSession: {}
            )
            let engine = self.engine
            player = VoicePlayer(
                clock: playerClock,
                makeEngine: { _ in engine },
                download: { $0 },
                beginSession: {},
                restoreSession: {}
            )
            model = VoiceMachineModel(
                recorder: withRecorder ? recorder : nil,
                player: player,
                source: .init(
                    upload: { [unowned self] in self.upload },
                    keptDurationMs: { [unowned self] in self.keptMs },
                    date: nil,
                    allowsRedo: allowsRedo
                ),
                onRedo: { [unowned self] in
                    redoCalls += 1
                    engineStopsAtRedo = self.engine.stopCalls
                },
                onRetryUpload: { [unowned self] in retryCalls += 1 },
                onFirstPlay: { [unowned self] in firstPlayCalls += 1 }
            )
        }

        func at(_ seconds: Double) -> ContinuousClock.Instant {
            t0.advanced(by: .milliseconds(Int(seconds * 1000)))
        }

        func snapshot(at seconds: Double = 0) -> VoiceMachineSnapshot {
            model.snapshot(now: at(seconds))
        }

        func loadVoice() {
            player.load(local: FileManager.default.temporaryDirectory.appendingPathComponent("v.m4a"))
        }
    }

    private func waitUntil(_ condition: () -> Bool) async {
        let deadline = ContinuousClock.now + .seconds(5)
        while !condition(), ContinuousClock.now < deadline {
            await Task.yield()
        }
    }

    private func startRecording(_ rig: Rig) async {
        rig.model.send(.record)
        await waitUntil { rig.recorderClock.sleeperCount == 1 }
    }

    private func tick(_ rig: Rig, seconds: Int) async {
        for _ in 0..<seconds {
            await waitUntil { rig.recorderClock.sleeperCount == 1 }
            rig.recorderClock.advance(by: .seconds(1))
        }
    }

    // MARK: - Smoother

    @Test("the level rises faster than it falls")
    func smoother() {
        var rising = VoiceLevelSmoother()
        #expect(abs(rising.step(toward: 1) - 0.5) < 1e-9)
        #expect(abs(rising.step(toward: 1) - 0.75) < 1e-9)

        var fromOne = VoiceLevelSmoother(value: 1)
        #expect(abs(fromOne.step(toward: 0) - 0.85) < 1e-9)
        #expect(abs(fromOne.step(toward: 0) - 0.7225) < 1e-9)
    }

    // MARK: - Recording

    @Test("the elapsed time runs between whole-second ticks, never reaching the next")
    func elapsedBetweenTicks() async {
        let rig = Rig()
        await startRecording(rig)
        await tick(rig, seconds: 20)
        await waitUntil { rig.recorder.remainingSeconds == 40 }

        let first = rig.snapshot(at: 0)
        #expect(first.phase == .recording)
        #expect(abs(first.elapsed - 20) < 1e-6)

        let later = rig.snapshot(at: 0.4)
        #expect(abs(later.elapsed - 20.4) < 1e-6)
        #expect(abs(later.remaining - 39.6) < 1e-6)
        #expect(later.duration == later.elapsed)

        let stalled = rig.snapshot(at: 1.7)
        #expect(stalled.elapsed < 21)
        #expect(stalled.elapsed > 20.9)
    }

    @Test("the cap ends the take: recorded, a full minute long")
    func capReached() async {
        let rig = Rig()
        rig.capture.endMs = VoiceLimits.maxMs
        await startRecording(rig)
        await tick(rig, seconds: 60)
        await waitUntil { rig.recorder.state != .recording }

        let snapshot = rig.snapshot()
        #expect(snapshot.phase == .recorded)
        #expect(snapshot.duration == 60)
        #expect(snapshot.elapsed == 0)
        #expect(snapshot.remaining == 60)
    }

    @Test("record while recording is dropped")
    func recordWhileRecording() async {
        let rig = Rig()
        await startRecording(rig)
        #expect(rig.snapshot().canRecord == false)
        rig.model.send(.record)
        await Task.yield()
        #expect(rig.capture.beginCalls == 1)
    }

    @Test("stop while recording stops the recorder, not the player")
    func stopRecording() async {
        let rig = Rig()
        rig.capture.endMs = 5_000
        await startRecording(rig)
        #expect(rig.snapshot().canStop)
        rig.model.send(.stop)
        guard case .finished(let voice) = rig.recorder.state else {
            Issue.record("expected finished, got \(rig.recorder.state)")
            return
        }
        #expect(voice.durationMs == 5_000)
        let snapshot = rig.snapshot()
        #expect(snapshot.phase == .recorded)
        #expect(snapshot.duration == 5)
        #expect(rig.engine.stopCalls == 0)
    }

    // MARK: - Listening

    @Test("a kept voice reads recorded, with its length and the date")
    func keptVoice() {
        let rig = Rig(withRecorder: false, keptMs: 12_000)
        rig.loadVoice()
        let snapshot = rig.snapshot()
        #expect(snapshot.phase == .recorded)
        #expect(snapshot.duration == 12)
        #expect(snapshot.remaining == 12)
        #expect(snapshot.canPlay)
        #expect(snapshot.canRecord == false)
    }

    @Test("playing to the end reads finished, and play again clears it")
    func playToTheEnd() {
        let rig = Rig(withRecorder: false, keptMs: 10_000)
        rig.loadVoice()
        rig.model.send(.play)
        #expect(rig.snapshot().phase == .playing)

        rig.engine.finish()
        #expect(rig.snapshot().phase == .finished)

        rig.model.send(.play)
        #expect(rig.snapshot().phase == .playing)

        rig.model.send(.stop)
        #expect(rig.snapshot().phase == .recorded)
    }

    @Test("progress turns into elapsed and remaining")
    func progress() {
        let rig = Rig(withRecorder: false, keptMs: 10_000)
        rig.loadVoice()
        rig.model.send(.play)
        rig.player.seek(to: 0.25)
        let snapshot = rig.snapshot()
        #expect(abs(snapshot.elapsed - 2.5) < 1e-9)
        #expect(abs(snapshot.remaining - 7.5) < 1e-9)
    }

    @Test("play from idle asks the host to load; pause toggles the player")
    func firstPlayAndPause() {
        let rig = Rig(withRecorder: false, keptMs: 10_000)
        rig.model.send(.play)
        #expect(rig.firstPlayCalls == 1)

        rig.loadVoice()
        rig.model.send(.play)
        #expect(rig.firstPlayCalls == 1)
        #expect(rig.player.state == .playing)
        rig.model.send(.pause)
        #expect(rig.player.state == .paused)
    }

    @Test("redo stops the player before it calls the host")
    func redoStopsFirst() {
        let rig = Rig(keptMs: 10_000)
        rig.loadVoice()
        rig.model.send(.play)
        #expect(rig.engine.stopCalls == 0)
        rig.model.send(.redo)
        #expect(rig.redoCalls == 1)
        #expect(rig.engineStopsAtRedo == 1)
    }

    @Test("the intents a context cannot do are dropped, and the flags say so")
    func gating() {
        let listening = Rig(withRecorder: false, allowsRedo: false, keptMs: 10_000)
        listening.loadVoice()
        let snapshot = listening.snapshot()
        #expect(snapshot.canRedo == false)
        listening.model.send(.redo)
        #expect(listening.redoCalls == 0)

        let empty = Rig(withRecorder: false)
        #expect(empty.snapshot().phase == .empty)
        #expect(empty.snapshot().canRecord == false)
        empty.model.send(.record)
        #expect(empty.capture.beginCalls == 0)
    }

    @Test("a locked source drops every intent and reads every key dead")
    func locked() {
        let rig = Rig(keptMs: 10_000)
        rig.loadVoice()
        var locked = false
        rig.model = VoiceMachineModel(
            recorder: rig.recorder, player: rig.player,
            source: .init(upload: { nil }, keptDurationMs: { 10_000 }, date: nil, allowsRedo: true,
                          isLocked: { locked }),
            onRedo: { rig.redoCalls += 1 }, onRetryUpload: {}, onFirstPlay: {}
        )
        #expect(rig.snapshot().canPlay)
        locked = true
        let snapshot = rig.snapshot()
        #expect(!snapshot.canPlay && !snapshot.canRedo && !snapshot.canStop && !snapshot.canRecord)
        rig.model.send(.redo)
        rig.model.send(.play)
        #expect(rig.redoCalls == 0)
        #expect(rig.player.state != .playing)
    }

    @Test("retry upload reaches the host only from a failed upload")
    func retry() {
        let rig = Rig(keptMs: 10_000)
        rig.model.send(.retryUpload)
        #expect(rig.retryCalls == 0)
        rig.upload = .failed
        #expect(rig.snapshot().phase == .uploadFailed)
        rig.model.send(.retryUpload)
        #expect(rig.retryCalls == 1)
    }

    @Test("the level is smoothed toward the recorder, then the player")
    func levelFollowsTheEngine() async {
        let rig = Rig()
        await startRecording(rig)
        rig.capture.level = 1
        #expect(abs(rig.snapshot(at: 0).level - 0.5) < 1e-9)
        #expect(abs(rig.snapshot(at: 0.1).level - 0.75) < 1e-9)
    }

    @Test("the level is 0 whenever the tape is not moving")
    func levelAtRest() async {
        let rig = Rig()
        rig.capture.endMs = 5_000
        await startRecording(rig)
        rig.capture.level = 1
        #expect(rig.snapshot(at: 0).level > 0.4)

        rig.model.send(.stop)
        #expect(rig.snapshot().phase == .recorded)
        #expect(rig.snapshot().level == 0)

        // The smoother restarts from silence, not from where the last take left it.
        rig.loadVoice()
        rig.model.send(.play)
        #expect(rig.snapshot().phase == .playing)
        rig.model.send(.pause)
        #expect(rig.snapshot().phase == .paused)
        #expect(rig.snapshot().level == 0)
    }

    @Test("seconds left round up, and the warning holds for the last five")
    func secondsLeftAndNearCap() async {
        let rig = Rig()
        await startRecording(rig)
        await tick(rig, seconds: 54)
        await waitUntil { rig.recorder.remainingSeconds == 6 }
        _ = rig.snapshot(at: 0)
        let early = rig.snapshot(at: 0.2)
        #expect(early.phase == .recording)
        #expect(abs(early.elapsed - 54.2) < 1e-6)
        #expect(early.secondsLeft == 6)
        #expect(early.isNearCap == false)

        await tick(rig, seconds: 1)
        await waitUntil { rig.recorder.remainingSeconds == 5 }
        let edge = rig.snapshot(at: 1)
        #expect(abs(edge.elapsed - 55) < 1e-6)
        #expect(edge.secondsLeft == 5)
        #expect(edge.isNearCap)

        await tick(rig, seconds: 4)
        await waitUntil { rig.recorder.remainingSeconds == 1 }
        _ = rig.snapshot(at: 2)
        let last = rig.snapshot(at: 2.9)
        #expect(abs(last.elapsed - 59.9) < 1e-6)
        #expect(last.secondsLeft == 1)
        #expect(last.isNearCap)
    }

    @Test("outside a recording there are no seconds left and no warning")
    func secondsLeftAtRest() {
        let rig = Rig(withRecorder: false, keptMs: 10_000)
        rig.loadVoice()
        let snapshot = rig.snapshot()
        #expect(snapshot.secondsLeft == 0)
        #expect(snapshot.isNearCap == false)
    }
}
