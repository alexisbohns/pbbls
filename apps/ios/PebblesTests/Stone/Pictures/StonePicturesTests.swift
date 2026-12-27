import CoreGraphics
import Foundation
import Observation
import os
import Testing
@testable import Pebbles

private extension StonePicture {
    var isWaiting: Bool { if case .waiting = self { true } else { false } }
    var isFailed: Bool { if case .failed = self { true } else { false } }
    var isReady: Bool { if case .ready = self { true } else { false } }
}

@MainActor
private struct Bench {
    let painter = FakeStonePainter()
    let sleeper = ManualSleep()
    let store = StonePictureStore(root: StoneSamples.folder(), version: "test.1")
    let pictures: StonePictures

    init() {
        let (painter, sleeper) = (painter, sleeper)
        pictures = StonePictures(
            open: { try await painter.open() }, store: store, sleep: { try await sleeper.sleep($0) })
    }

    /// Nothing is being read, drawn or written.
    func idle() async throws {
        try await until { pictures.isIdle }
    }

    func ready(_ job: StoneJob) async throws {
        try await until { pictures.look(job).isReady }
    }

    func kept(_ job: StoneJob) -> Bool {
        FileManager.default.fileExists(atPath: store.file(for: job).path)
    }
}

/// A stone named by its size, so that the painter's record reads as the order.
private func stone(_ displayed: Int) -> StoneJob {
    StoneSamples.job(displayed, displayed: displayed)
}

@Suite("Stone pictures", .timeLimit(.minutes(1)))
@MainActor
struct StonePicturesTests {

    @Test("the stone nearest the middle of the screen is drawn first")
    func nearestFirst() async throws {
        let bench = Bench()
        bench.painter.holdOpen()
        _ = bench.pictures.ask(stone(10), away: 300)
        _ = bench.pictures.ask(stone(11), away: 10)
        let third = bench.pictures.ask(stone(12), away: 500)
        third.move(away: 100)
        try await until { bench.pictures.pendingReads == 0 }

        bench.painter.releaseOpen()
        try await bench.idle()

        #expect(bench.painter.paintedDisplayed == [11, 12, 10])
    }

    @Test("one stone is drawn at a time")
    func oneAtATime() async throws {
        let bench = Bench()
        bench.painter.holdPaints()
        for size in 10..<13 { _ = bench.pictures.ask(stone(size), away: 0) }
        try await until { bench.pictures.pendingReads == 0 && bench.painter.painted.count == 1 }

        bench.painter.releaseAllPaints()
        try await bench.idle()

        #expect(bench.painter.painted.count == 3)
        #expect(bench.painter.mostAtOnce == 1)
        #expect(bench.painter.opens == 1)
    }

    @Test("a job asked twice is drawn once, shown to both, and written")
    func sameJobIsDrawnOnce() async throws {
        let bench = Bench()
        bench.painter.holdPaints()
        let first = bench.pictures.ask(stone(10), away: 0)
        _ = bench.pictures.ask(stone(10), away: 5)
        try await until { bench.painter.painted.count == 1 }
        bench.painter.releaseAllPaints()
        try await bench.idle()

        first.cancel()

        #expect(bench.pictures.look(stone(10)).isReady)
        #expect(bench.painter.painted.count == 1)
        #expect(bench.kept(stone(10)))
    }

    @Test("a stone asked again while it is drawn is not drawn twice")
    func askedAgainWhileDrawn() async throws {
        let bench = Bench()
        bench.painter.holdPaints()
        let first = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.painter.painted.count == 1 }
        first.cancel()
        _ = bench.pictures.ask(stone(10), away: 0)

        bench.painter.releaseAllPaints()
        try await bench.idle()

        #expect(bench.pictures.look(stone(10)).isReady)
        #expect(bench.painter.painted.count == 1)
    }

    @Test("a picture kept on the device or in memory is not drawn")
    func keptPictureIsNotDrawn() async throws {
        let bench = Bench()
        await bench.store.write(try StoneSamples.picture(), for: stone(10), epoch: bench.store.epoch)
        let ask = bench.pictures.ask(stone(10), away: 0)
        try await bench.ready(stone(10))
        try await bench.idle()
        ask.cancel()
        bench.store.clear()

        _ = bench.pictures.ask(stone(10), away: 0)

        #expect(bench.pictures.look(stone(10)).isReady)
        try await bench.idle()
        #expect(bench.painter.opens == 0)
    }

    @Test("a stone no longer asked for is not drawn")
    func cancelledIsNotDrawn() async throws {
        let bench = Bench()
        bench.painter.holdOpen()
        let gone = bench.pictures.ask(stone(10), away: 0)
        _ = bench.pictures.ask(stone(11), away: 100)
        try await until { bench.pictures.pendingReads == 0 }

        gone.cancel()
        bench.painter.releaseOpen()
        try await bench.idle()

        #expect(bench.painter.paintedDisplayed == [11])
        #expect(bench.pictures.look(stone(10)).isWaiting)
    }

    @Test("a stone cancelled while it is drawn is finished and kept")
    func cancelledWhileDrawnIsKept() async throws {
        let bench = Bench()
        bench.painter.holdPaints()
        let ask = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.painter.painted.count == 1 }

        ask.cancel()
        bench.painter.releaseAllPaints()
        try await bench.idle()

        #expect(bench.pictures.look(stone(10)).isReady)
        #expect(bench.kept(stone(10)))
    }

    @Test("only the views that looked at a stone are told when it comes")
    func onlyItsLookersAreTold() async throws {
        let bench = Bench()
        bench.painter.holdPaints()
        let told = OSAllocatedUnfairLock(initialState: [Int]())
        for size in [10, 11] {
            // As a body does: it looks before it asks.
            withObservationTracking {
                _ = bench.pictures.look(stone(size))
            } onChange: {
                told.withLock { $0.append(size) }
            }
        }
        _ = bench.pictures.ask(stone(10), away: 0)
        _ = bench.pictures.ask(stone(11), away: 100)
        try await until { bench.painter.painted.count == 1 }
        #expect(told.withLock { $0 }.isEmpty)

        bench.painter.releasePaint()
        try await bench.ready(stone(10))

        #expect(told.withLock { $0 } == [10])
        bench.painter.releaseAllPaints()
    }

    @Test("the graphics work refused in the background is drawn again, and counts for nothing", arguments: [
        StoneEngineError.interrupted, .gpu("refused"), .unavailable
    ])
    func backgroundIsNotAFailure(error: StoneEngineError) async throws {
        let bench = Bench()
        bench.painter.failPaints([error, error, error, error])
        _ = bench.pictures.ask(stone(10), away: 0)
        for round in 1...4 {
            bench.painter.holdPaints()
            bench.pictures.setPaused(false)
            try await until { bench.painter.painted.count == round }
            bench.pictures.setPaused(true)
            bench.painter.releaseAllPaints()
            try await bench.idle()
            #expect(bench.pictures.look(stone(10)).isWaiting)
            #expect(bench.painter.closes == round)
            #expect(bench.painter.painted.count == round)
        }

        bench.pictures.setPaused(false)

        try await bench.ready(stone(10))
    }

    @Test("a failure of work that a pause crossed is not counted")
    func pausedAndBackDuringTheWork() async throws {
        let bench = Bench()
        bench.painter.failPaints(Array(repeating: StoneEngineError.gpu("refused"), count: 4))
        _ = bench.pictures.ask(stone(10), away: 0)
        for round in 1...4 {
            bench.painter.holdPaints()
            try await until { bench.painter.painted.count == round }
            bench.pictures.setPaused(true)
            bench.pictures.setPaused(false)
            bench.painter.releasePaint()
        }
        bench.painter.releaseAllPaints()

        try await bench.ready(stone(10))
    }

    @Test("work refused while the app looks active is tried again a little later")
    func interruptedWhileActive() async throws {
        let bench = Bench()
        bench.painter.failPaints([StoneEngineError.interrupted])
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.sleeper.pending == [.seconds(3)] }
        #expect(bench.painter.painted.count == 1)

        bench.sleeper.fire(.seconds(3))

        try await bench.ready(stone(10))
    }

    @Test("an error of the script fails that stone alone")
    func scriptErrorFailsThatStoneOnly() async throws {
        let bench = Bench()
        bench.painter.fail(stone(10).inputs.pebbleId, with: StoneEngineError.script("bad"))
        let ask = bench.pictures.ask(stone(10), away: 0)
        _ = bench.pictures.ask(stone(11), away: 100)
        try await bench.idle()

        #expect(bench.pictures.look(stone(10)).isFailed)
        #expect(bench.pictures.look(stone(11)).isReady)
        ask.cancel()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        #expect(bench.pictures.look(stone(10)).isFailed)
        #expect(bench.painter.painted.count == 2)
    }

    @Test("three graphics errors in a row stop drawing")
    func threeGpuErrorsInARowStopDrawing() async throws {
        let bench = Bench()
        await bench.store.write(try StoneSamples.picture(), for: stone(12), epoch: bench.store.epoch)
        bench.painter.failPaints(Array(repeating: StoneEngineError.gpu("no"), count: 3))
        _ = bench.pictures.ask(stone(10), away: 0)
        _ = bench.pictures.ask(stone(11), away: 100)
        try await bench.idle()

        #expect(bench.painter.painted.count == 3)
        #expect(bench.pictures.look(stone(10)).isFailed)
        #expect(bench.pictures.look(stone(11)).isFailed)

        _ = bench.pictures.ask(stone(13), away: 0)
        _ = bench.pictures.ask(stone(12), away: 0)
        bench.pictures.prepare(for: [stone(14).inputs])
        try await bench.idle()
        #expect(bench.pictures.look(stone(13)).isFailed)
        #expect(bench.pictures.look(stone(12)).isReady)
        #expect(bench.painter.painted.count == 3)
        #expect(bench.painter.log.allSatisfy { !$0.hasPrefix("prepare") })
    }

    @Test("a stone drawn in between starts the count again")
    func errorsNotInARow() async throws {
        let bench = Bench()
        let error = StoneEngineError.gpu("no")
        for round in 0..<3 {
            bench.painter.failPaints([error, error])
            _ = bench.pictures.ask(stone(10 + round), away: 0)
            try await bench.idle()
            #expect(bench.pictures.look(stone(10 + round)).isReady)
        }
    }

    @Test("an engine that will not open is asked again, each time later")
    func openingIsRetried() async throws {
        let bench = Bench()
        bench.painter.failOpening(Array(repeating: StoneEngineError.gpu("not yet"), count: 9))
        _ = bench.pictures.ask(stone(10), away: 0)
        for seconds in [3, 6, 12, 24, 48, 96, 192, 300, 300] {
            try await until { bench.sleeper.pending == [.seconds(seconds)] }
            bench.sleeper.fire(.seconds(seconds))
        }

        try await bench.ready(stone(10))
        #expect(bench.painter.opens == 10)
    }

    @Test("a phone without the graphics to draw is not asked again")
    func noMetalIsFinal() async throws {
        let bench = Bench()
        bench.painter.failOpening([StoneEngineError.unavailable])
        _ = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()

        #expect(bench.pictures.look(stone(10)).isFailed)
        #expect(bench.sleeper.pending.isEmpty)
        #expect(bench.painter.opens == 1)
    }

    @Test("nothing is drawn while paused, and the engine is closed")
    func paused() async throws {
        let bench = Bench()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        bench.pictures.setPaused(true)
        #expect(bench.painter.closes == 1)

        _ = bench.pictures.ask(stone(11), away: 0)
        try await bench.idle()
        #expect(bench.painter.painted.count == 1)

        bench.pictures.setPaused(false)
        try await bench.ready(stone(11))
    }

    @Test("sign-out drops what is under way: nothing is written for the next account")
    func signOutDropsWhatIsUnderWay() async throws {
        let bench = Bench()
        _ = bench.pictures.ask(stone(9), away: 0)
        try await bench.idle()
        bench.painter.holdPaints()
        let offScreen = bench.pictures.ask(stone(8), away: 100)
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.painter.painted.count == 2 }
        offScreen.cancel()

        bench.pictures.forget()

        #expect(bench.pictures.look(stone(9)).isWaiting)
        bench.painter.releaseAllPaints()
        try await bench.idle()
        // What was on screen is drawn anew, shown, and kept nowhere.
        #expect(bench.pictures.look(stone(9)).isReady)
        #expect(bench.pictures.look(stone(10)).isReady)
        #expect(bench.pictures.look(stone(8)).isWaiting)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
    }

    @Test("the engine closes after twenty seconds of rest")
    func engineClosesAfterTwentySecondsOfRest() async throws {
        let bench = Bench()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        try await until { bench.sleeper.pending == [.seconds(20)] }
        #expect(bench.painter.closes == 0)

        bench.sleeper.fire(.seconds(20))
        try await until { bench.painter.closes == 1 }

        _ = bench.pictures.ask(stone(11), away: 0)
        try await bench.ready(stone(11))
        #expect(bench.painter.opens == 2)
    }

    @Test("materials are prepared one at a time, after the stones asked for")
    func preparing() async throws {
        let bench = Bench()
        bench.painter.holdPrepares()
        let inputs = [1, 1, 0, -1].map { StoneSamples.job(positiveness: $0).inputs }
        bench.pictures.prepare(for: inputs)
        try await until { bench.painter.log == ["prepare material-1"] }
        #expect(bench.sleeper.pending.isEmpty)

        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.pictures.pendingReads == 0 }
        bench.painter.releasePrepare()
        try await until { bench.painter.log.count == 3 }
        bench.painter.releaseAllPrepares()
        try await bench.idle()

        #expect(bench.painter.log == [
            "prepare material-1", "paint 10", "prepare material-0", "prepare material--1"
        ])
        try await until { bench.sleeper.pending == [.seconds(20)] }
    }

    @Test("settled asks for the stone while it waits")
    func settled() async throws {
        let bench = Bench()
        let drawn = await bench.pictures.settled(stone(10), within: .seconds(2))

        #expect(drawn)
        #expect(bench.pictures.look(stone(10)).isReady)
    }

    @Test("settled gives up after its time, and stops asking")
    func settledTimesOut() async throws {
        let bench = Bench()
        bench.painter.holdOpen()
        let waiting = Task { await bench.pictures.settled(stone(10), within: .seconds(2)) }
        try await until { bench.sleeper.pending.contains(.seconds(2)) && bench.pictures.pendingReads == 0 }

        bench.sleeper.fire(.seconds(2))

        #expect(await waiting.value == false)
        bench.painter.releaseOpen()
        try await bench.idle()
        #expect(bench.painter.painted.isEmpty)
    }
}
