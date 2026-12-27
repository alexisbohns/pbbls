import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// Sign-out, pauses, `settled` and the order of the reads.
@Suite("Stone pictures, the edges", .timeLimit(.minutes(1)))
@MainActor
struct StonePicturesEdgeTests {

    @Test("a release before its wait is not lost")
    func releaseBeforeItsWait() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        painter.holdPrepares()
        painter.releasePaint()
        painter.releasePrepare()

        _ = try await painter.paint(stone(10))
        try await painter.prepare(material: "one")

        #expect(painter.painted.count == 1)
    }

    @Test("a kept picture cut short is painted again")
    func truncatedIsPaintedAgain() async throws {
        let bench = PicturesBench()
        await bench.store.write(try StoneSamples.picture(side: 200), for: stone(10), epoch: bench.store.epoch)
        let file = try #require(bench.store.file(for: stone(10)))
        let whole = try Data(contentsOf: file)
        try whole.prefix(whole.count * 9 / 10).write(to: file)

        _ = bench.pictures.ask(stone(10), away: 0)
        try await bench.ready(stone(10))
        try await bench.idle()

        #expect(bench.painter.painted.count == 1)
        #expect(await bench.store.read(stone(10)) != nil)
    }

    @Test("a job that will not encode is drawn and shown")
    func unencodableIsDrawn() async throws {
        let bench = PicturesBench()
        let job = StoneSamples.job(strokes: [GlyphStroke(d: "M0,0 L10,10", width: .nan)])
        let ask = bench.pictures.ask(job, away: 0)
        try await bench.idle()

        #expect(bench.pictures.look(job).isReady)
        ask.cancel()
        #expect(bench.pictures.look(job).isReady)
        #expect(bench.painter.painted.count == 1)
    }

    @Test("sign-out after drawing was given up settles the calls that wait")
    func signOutSettlesWhenUnable() async throws {
        let bench = PicturesBench()
        bench.painter.failOpening([StoneEngineError.unavailable])
        _ = bench.pictures.ask(stone(9), away: 0)
        try await bench.idle()
        let reads = bench.store.holdReads()
        let waiting = Task { await bench.pictures.settled(stone(10), within: .seconds(2)) }
        try await until { bench.sleeper.pending == [.seconds(2)] }

        bench.pictures.forget()

        #expect(bench.pictures.look(stone(10)).isFailed)
        try await until { bench.sleeper.pending.isEmpty }
        reads.signal()
        #expect(await waiting.value)
    }

    @Test("a stone that outlived a sign-out is kept nowhere, however often it is asked again")
    func passingIsRemembered() async throws {
        let bench = PicturesBench()
        let first = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        bench.pictures.forget()
        try await bench.idle()
        first.cancel()
        #expect(bench.pictures.look(stone(10)).isWaiting)

        let again = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        #expect(bench.pictures.look(stone(10)).isReady)
        again.cancel()

        #expect(bench.pictures.look(stone(10)).isWaiting)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
    }

    @Test("looking holds nothing")
    func lookingHoldsNothing() {
        let bench = PicturesBench()
        for size in 1...2000 { _ = bench.pictures.look(stone(size)) }

        #expect(bench.pictures.slotCount == 0)
    }

    @Test("the reads go nearest first, a few at a time, and skip what nobody asks for")
    func readsNearestFirst() async throws {
        let bench = PicturesBench()
        let reads = bench.store.holdReads()
        for (size, away) in [(10, 0), (11, 0), (12, 0)] { _ = bench.pictures.ask(stone(size), away: CGFloat(away)) }
        let gone = bench.pictures.ask(stone(13), away: 1)
        _ = bench.pictures.ask(stone(14), away: 500)
        _ = bench.pictures.ask(stone(15), away: 5)
        #expect(bench.pictures.readOrder == [10, 11, 12])
        gone.cancel()

        reads.signal()
        try await bench.idle()

        #expect(bench.pictures.readOrder == [10, 11, 12, 15, 14])
    }

    @Test("a read does not wait for a drawing")
    func readsWhileDrawing() async throws {
        let bench = PicturesBench()
        await bench.store.write(try StoneSamples.picture(), for: stone(11), epoch: bench.store.epoch)
        bench.painter.holdPaints()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.painter.painted.count == 1 }

        _ = bench.pictures.ask(stone(11), away: 0)
        try await bench.ready(stone(11))

        bench.painter.releaseAllPaints()
    }

    @Test("a drawing does not wait for another stone's read")
    func drawsWhileReading() async throws {
        let bench = PicturesBench()
        bench.painter.holdOpen()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.pictures.pendingReads == 0 }
        let reads = bench.store.holdReads()
        _ = bench.pictures.ask(stone(11), away: 0)

        bench.painter.releaseOpen()
        try await bench.ready(stone(10))

        reads.signal()
        try await bench.idle()
    }

    @Test("work refused again and again waits longer, until a success or a return")
    func interruptionsBackOff() async throws {
        let bench = PicturesBench()
        bench.painter.failPaints(Array(repeating: StoneEngineError.interrupted, count: 3))
        _ = bench.pictures.ask(stone(10), away: 0)
        for seconds in [3, 6, 12] {
            try await until { bench.sleeper.pending == [.seconds(seconds)] }
            bench.sleeper.fire(.seconds(seconds))
        }
        try await bench.ready(stone(10))
        try await bench.idle()

        bench.painter.failPaints(Array(repeating: StoneEngineError.interrupted, count: 3))
        _ = bench.pictures.ask(stone(11), away: 0)
        try await until { bench.sleeper.pending == [.seconds(3)] }
        bench.sleeper.fire(.seconds(3))
        try await until { bench.sleeper.pending == [.seconds(6)] }
        bench.pictures.setPaused(true)
        bench.pictures.setPaused(false)
        try await until { bench.sleeper.pending == [.seconds(3)] }
        bench.sleeper.fire(.seconds(3))
        try await bench.ready(stone(11))
    }

    @Test("a read under way at sign-out gives nothing to the next account")
    func signOutDuringARead() async throws {
        let bench = PicturesBench()
        await bench.store.write(try StoneSamples.picture(), for: stone(10), epoch: bench.store.epoch)
        let reads = bench.store.holdReads()
        _ = bench.pictures.ask(stone(10), away: 0)

        bench.pictures.forget()
        reads.signal()
        try await bench.ready(stone(10))
        try await bench.idle()

        #expect(bench.painter.painted.count == 1)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
    }

    @Test("sign-out while the engine opens closes it and opens another")
    func signOutWhileOpening() async throws {
        let bench = PicturesBench()
        bench.painter.holdOpen()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.painter.opens == 1 }

        bench.pictures.forget()
        bench.painter.releaseOpen()
        try await bench.ready(stone(10))
        try await bench.idle()

        #expect(bench.painter.opens == 2)
        #expect(bench.painter.closes == 1)
        #expect(bench.painter.painted.count == 1)
        #expect(!bench.kept(stone(10)))
    }

    @Test("sign-out closes the engine and empties the pictures nobody shows")
    func signOutEmptiesMemory() async throws {
        let bench = PicturesBench()
        let ask = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        ask.cancel()
        #expect(bench.pictures.look(stone(10)).isReady)

        bench.pictures.forget()

        #expect(bench.painter.closes == 1)
        #expect(bench.pictures.look(stone(10)).isWaiting)
    }

    @Test("a pause while the engine opens closes it, and nothing is drawn")
    func pauseWhileOpening() async throws {
        let bench = PicturesBench()
        bench.painter.holdOpen()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.painter.opens == 1 }

        bench.pictures.setPaused(true)
        bench.painter.releaseOpen()
        try await bench.idle()

        #expect(bench.painter.closes == 1)
        #expect(bench.painter.painted.isEmpty)
        bench.pictures.setPaused(false)
        try await bench.ready(stone(10))
    }

    @Test("settled, cancelled, answers at once and stops asking")
    func settledCancelled() async throws {
        let bench = PicturesBench()
        bench.painter.holdOpen()
        let waiting = Task { await bench.pictures.settled(stone(10), within: .seconds(2)) }
        try await until { bench.sleeper.pending == [.seconds(2)] }

        waiting.cancel()

        #expect(await waiting.value == false)
        #expect(bench.pictures.slotCount == 0)
        bench.painter.releaseOpen()
        try await bench.idle()
        #expect(bench.painter.painted.isEmpty)
    }

    @Test("settled answers true for a stone that fails")
    func settledFails() async throws {
        let bench = PicturesBench()
        bench.painter.fail(stone(10).inputs.pebbleId, with: StoneEngineError.script("bad"))

        #expect(await bench.pictures.settled(stone(10), within: .seconds(2)))
        #expect(bench.pictures.look(stone(10)).isFailed)
    }

    @Test("settled waits through a sign-out for the stone drawn anew")
    func settledAcrossSignOut() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let waiting = Task { await bench.pictures.settled(stone(10), within: .seconds(2)) }
        try await until { bench.painter.painted.count == 1 }

        bench.pictures.forget()
        bench.painter.releaseAllPaints()

        #expect(await waiting.value)
        #expect(bench.painter.painted.count == 2)
    }

    @Test("new work cancels the rest under way")
    func workCancelsTheRest() async throws {
        let bench = PicturesBench()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await bench.idle()
        try await until { bench.sleeper.pending == [.seconds(20)] }
        bench.painter.holdPaints()

        _ = bench.pictures.ask(stone(11), away: 0)
        try await until { bench.painter.painted.count == 2 && bench.sleeper.pending.isEmpty }

        #expect(bench.painter.closes == 0)
        #expect(bench.painter.opens == 1)
        bench.painter.releaseAllPaints()
        try await bench.idle()
        try await until { bench.sleeper.pending == [.seconds(20)] }
    }
}
