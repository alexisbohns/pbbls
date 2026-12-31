import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("Voice recorder sheet model")
struct VoiceRecorderSheetModelTests {

    /// Remembers whether a file was still there each time the player gave the audio session back.
    @MainActor
    private final class StopProbe {
        var file: () -> URL? = { nil }
        var lastFileExisted: Bool?

        func note() { lastFileExisted = file().map { FileManager.default.fileExists(atPath: $0.path) } }
    }

    @MainActor
    private final class Rig {
        let capture = FakeVoiceCapture()
        let recorderClock = ManualTestClock()
        let engine = FakeEngine()
        let recorder: VoiceRecorder
        let player: VoicePlayer
        var model: VoiceRecorderSheetModel!
        var kept: [RecordedVoice] = []
        var cancelCalls = 0
        /// What the world looked like when the sheet said it was cancelled.
        var recorderStateAtCancel: VoiceRecorder.State?
        /// Whether the take's file still existed the last time the player gave the audio session back
        /// (the end of every `player.stop()`): true only if the player stopped before the file went.
        var fileExistedAtLastPlayerStop: Bool? { stops.lastFileExisted }
        private let stops = StopProbe()
        let t0 = ContinuousClock.now

        init(keepsOnStop: Bool = false) {
            recorder = VoiceRecorder(
                capture: capture, clock: recorderClock, beginSession: {}, restoreSession: {}
            )
            let engine = self.engine
            let stops = self.stops
            player = VoicePlayer(
                clock: ManualTestClock(), makeEngine: { _ in engine }, download: { $0 },
                beginSession: {},
                restoreSession: { stops.note() }
            )
            model = VoiceRecorderSheetModel(
                recorder: recorder,
                player: player,
                date: nil,
                keepsOnStop: keepsOnStop,
                onDone: { [unowned self] in kept.append($0) },
                onCancel: { [unowned self] in
                    cancelCalls += 1
                    recorderStateAtCancel = self.recorder.state
                }
            )
            stops.file = { [weak self] in self?.takeFile }
        }

        func snapshot() -> VoiceMachineSnapshot { model.machine.snapshot(now: t0) }

        /// Records `ms` of voice and stops by hand.
        func recordTake(ms: Int = 5_000) async {
            capture.endMs = ms
            model.machine.send(.record)
            await waitUntil { recorderClock.sleeperCount == 1 }
            model.machine.send(.stop)
            model.recorderStateDidChange()
        }

        var takeFile: URL? { model.take?.fileURL }
    }

    // MARK: - Kept at once (F5)

    @Test("a take that makes a moment by itself is handed over as it stops, once")
    func keepsOnStop() async {
        let rig = Rig(keepsOnStop: true)
        await rig.recordTake()
        rig.model.recorderStateDidChange()
        rig.model.cancel()
        #expect(rig.kept.count == 1 && rig.cancelCalls == 0)
        #expect(rig.kept.first.map { FileManager.default.fileExists(atPath: $0.fileURL.path) } == true)
    }

    /// The view is told of a stop at its next update: these never tell it.
    @Test("a stopped take is kept though its sheet is cancelled or gone before the view knew", arguments: [1, 2])
    func keptBeforeTheViewKnows(closings: Int) async {
        let rig = Rig(keepsOnStop: true)
        rig.capture.endMs = 5_000
        rig.model.machine.send(.record)
        await waitUntil { rig.recorderClock.sleeperCount == 1 }
        rig.model.machine.send(.stop)
        for _ in 0..<closings { rig.model.cancel() }
        #expect(rig.kept.count == 1 && rig.cancelCalls == 0)
        #expect(rig.kept.first.map { FileManager.default.fileExists(atPath: $0.fileURL.path) } == true)
    }

    @Test("an interruption, or the app leaving the screen, hands the take over at once: no view is updated there")
    func keptOnInterruption() async {
        let rig = Rig(keepsOnStop: true)
        rig.capture.endMs = 3_000
        rig.model.machine.send(.record)
        await waitUntil { rig.recorderClock.sleeperCount == 1 }
        rig.capture.interrupt()
        #expect(rig.kept.map(\.durationMs) == [3_000])
        rig.model.cancel()
        #expect(rig.kept.count == 1 && rig.cancelCalls == 0)
    }

    @Test("the 60 s cap hands the take over by itself")
    func keptAtTheCap() async {
        let rig = Rig(keepsOnStop: true)
        rig.capture.endMs = 60_000
        rig.model.machine.send(.record)
        for _ in 1...60 {
            await waitUntil { rig.recorderClock.sleeperCount == 1 }
            rig.recorderClock.advance(by: .seconds(1))
        }
        await waitUntil { rig.recorder.state != .recording }
        #expect(rig.kept.map(\.durationMs) == [60_000])
        rig.model.cancel()
        #expect(rig.kept.count == 1 && rig.cancelCalls == 0)
    }

    @Test("a recording under one second is thrown away, and the recorder stays")
    func tooShort() async {
        let rig = Rig(keepsOnStop: true)
        await rig.recordTake(ms: 900)
        #expect(rig.kept.isEmpty && rig.model.take == nil && !rig.model.isHandled)
    }

    private static func waitUntil(_ condition: () -> Bool) async {
        let deadline = ContinuousClock.now + .seconds(5)
        while !condition(), ContinuousClock.now < deadline {
            await Task.yield()
        }
    }

    private func waitUntil(_ condition: () -> Bool) async { await Self.waitUntil(condition) }

    // MARK: - A take appears

    @Test("stopping by hand lands in review: a take, ready to play, recorded phase")
    func stopByHand() async {
        let rig = Rig()
        await rig.recordTake(ms: 5_000)

        #expect(rig.model.take?.durationMs == 5_000)
        #expect(rig.model.canKeep)
        #expect(rig.player.state == .ready)
        #expect(rig.snapshot().phase == .recorded)
        #expect(rig.kept.isEmpty)
        #expect(rig.cancelCalls == 0)
    }

    @Test("an interruption after three seconds lands in review exactly like a stop")
    func interruption() async {
        let rig = Rig()
        rig.capture.endMs = 3_000
        rig.model.machine.send(.record)
        await waitUntil { rig.recorderClock.sleeperCount == 1 }

        rig.capture.interrupt()
        rig.model.recorderStateDidChange()

        #expect(rig.snapshot().phase == .recorded)
        #expect(rig.model.take?.durationMs == 3_000)
        #expect(rig.player.state == .ready)
        #expect(rig.model.canKeep)
        #expect(rig.kept.isEmpty)
    }

    @Test("a take under the one-second floor never reaches review")
    func underTheFloor() async {
        let rig = Rig()
        await rig.recordTake(ms: 400)

        #expect(rig.model.take == nil)
        #expect(!rig.model.canKeep)
        #expect(rig.snapshot().phase == .empty)
    }

    // MARK: - Redo

    @Test("redo while playing stops the engine, discards the take and its file, back to empty")
    func redoWhilePlaying() async throws {
        let rig = Rig()
        await rig.recordTake()
        let file = try #require(rig.takeFile)
        #expect(FileManager.default.fileExists(atPath: file.path))

        rig.model.machine.send(.play)
        #expect(rig.snapshot().phase == .playing)
        #expect(rig.engine.isPlaying)

        rig.model.machine.send(.redo)

        #expect(rig.engine.stopCalls >= 1)
        #expect(!rig.engine.isPlaying)
        // The player gave the file up before the recorder deleted it.
        #expect(rig.fileExistedAtLastPlayerStop == true)
        #expect(rig.recorder.state == .idle)
        #expect(!FileManager.default.fileExists(atPath: file.path))
        #expect(rig.snapshot().phase == .empty)
        #expect(rig.model.take == nil)
        #expect(rig.kept.isEmpty)
        #expect(rig.cancelCalls == 0)
    }

    @Test("after a redo the next take is loaded afresh")
    func redoThenRecordAgain() async throws {
        let rig = Rig()
        await rig.recordTake()
        let first = try #require(rig.takeFile)
        rig.model.machine.send(.redo)

        await rig.recordTake(ms: 7_000)

        let second = try #require(rig.takeFile)
        #expect(second != first)
        #expect(rig.player.state == .ready)
        #expect(rig.snapshot().duration == 7)
    }

    // MARK: - Keep

    @Test("keep hands the take over once, stops the player first, and never discards it")
    func keep() async throws {
        let rig = Rig()
        await rig.recordTake()
        let take = try #require(rig.model.take)
        rig.model.machine.send(.play)

        #expect(rig.model.keep())

        #expect(rig.kept == [take])
        #expect(!rig.engine.isPlaying)
        #expect(FileManager.default.fileExists(atPath: take.fileURL.path))
        #expect(rig.recorder.state == .finished(take))

        // A second tap, and the sheet going away afterwards, hand nothing over again.
        #expect(!rig.model.keep())
        rig.model.cancel()
        #expect(rig.kept.count == 1)
        #expect(rig.cancelCalls == 0)
        #expect(FileManager.default.fileExists(atPath: take.fileURL.path))
        #expect(rig.recorder.state == .finished(take))
    }

    @Test("after keep the machine is dead: redo, record and play cannot touch the handed-over file")
    func nothingTouchesAKeptTake() async throws {
        let rig = Rig()
        await rig.recordTake()
        let take = try #require(rig.model.take)
        #expect(rig.model.keep())
        let stopsAfterKeep = rig.engine.stopCalls

        for intent: VoiceMachineIntent in [.redo, .record, .play, .pause, .stop] {
            rig.model.machine.send(intent)
        }
        let snapshot = rig.snapshot()

        #expect(FileManager.default.fileExists(atPath: take.fileURL.path))
        #expect(rig.recorder.state == .finished(take))
        #expect(rig.capture.beginCalls == 1)
        #expect(!rig.engine.isPlaying)
        #expect(rig.engine.stopCalls == stopsAfterKeep)
        #expect(!snapshot.canRecord && !snapshot.canPlay && !snapshot.canStop && !snapshot.canRedo)
        #expect(rig.kept == [take])
        #expect(rig.cancelCalls == 0)
    }

    @Test("with no take there is nothing to keep")
    func keepNothing() {
        let rig = Rig()
        #expect(!rig.model.canKeep)
        #expect(!rig.model.keep())
        #expect(rig.kept.isEmpty)
    }

    // MARK: - Cancel

    @Test("cancel with a take asks first, then stops the player before it discards")
    func cancelWithATake() async throws {
        let rig = Rig()
        await rig.recordTake()
        let file = try #require(rig.takeFile)
        rig.model.machine.send(.play)
        let stopsBefore = rig.engine.stopCalls

        #expect(rig.model.needsDiscardConfirmation)
        rig.model.cancel()

        #expect(rig.engine.stopCalls > stopsBefore)
        #expect(rig.fileExistedAtLastPlayerStop == true)
        #expect(rig.recorderStateAtCancel == .idle)
        #expect(!FileManager.default.fileExists(atPath: file.path))
        #expect(rig.cancelCalls == 1)
        #expect(rig.kept.isEmpty)
    }

    @Test("cancel with no take asks nothing and calls onCancel once")
    func cancelEmpty() {
        let rig = Rig()
        #expect(!rig.model.needsDiscardConfirmation)
        rig.model.cancel()
        rig.model.cancel()
        #expect(rig.cancelCalls == 1)
    }

    @Test("cancel while recording stops the microphone and discards")
    func cancelWhileRecording() async {
        let rig = Rig()
        rig.model.machine.send(.record)
        await waitUntil { rig.recorderClock.sleeperCount == 1 }

        #expect(!rig.model.needsDiscardConfirmation)
        rig.model.cancel()

        #expect(rig.recorder.state == .idle)
        #expect(rig.capture.endCalls == 1)
        #expect(rig.cancelCalls == 1)
    }
}
