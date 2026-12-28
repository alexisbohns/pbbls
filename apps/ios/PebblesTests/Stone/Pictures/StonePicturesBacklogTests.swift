import Foundation
import Testing
@testable import Pebbles

/// Drawing is quicker than saving: the pictures waiting to be written are weighed.
@MainActor
@Suite("Stone pictures, unsaved", .serialized, .timeLimit(.minutes(1)))
struct StonePicturesBacklogTests {
    /// Twelve of the fake engine's pictures, 32 points a side.
    private static let twelve = 12 * 32 * 32 * 4

    /// Asks for `count` stones over a store that saves nothing until told, and waits
    /// until the twelfth is drawn.
    private func full(_ bench: PicturesBench, asking count: Int) async throws -> DispatchSemaphore {
        let writes = bench.store.holdEachWrite()
        for size in 1...count { bench.ask(stone(size), away: CGFloat(size)) }
        try await until { bench.painter.painted.count >= 12 }
        // Time for a thirteenth, were one to come.
        try await Task.sleep(for: .milliseconds(200))
        return writes
    }

    /// Stone 1 at the painter, and the others read and waiting. Asked for together, the
    /// first drawn would be the first whose read ends, whichever it is.
    private func firstDrawing(_ bench: PicturesBench, then sizes: ClosedRange<Int>) async throws -> [StoneAsk] {
        bench.ask(stone(1), away: 1)
        try await until { bench.painter.painted.count == 1 }
        let asks = sizes.map { bench.ask(stone($0), away: CGFloat($0)) }
        try await until { bench.pictures.pendingReads == 0 }
        return asks
    }

    private func letThrough(_ writes: DispatchSemaphore) {
        for _ in 0..<100 { writes.signal() }
    }

    @Test("the thirteenth stone waits for a write to end")
    func thirteenthWaits() async throws {
        let bench = PicturesBench(unsavedLimit: Self.twelve)
        let writes = try await full(bench, asking: 15)
        #expect(bench.painter.painted.count == 12)
        // Waiting for the writes is not rest: the engine stays open.
        #expect(!bench.sleeper.pending.contains(.seconds(20)))
        #expect(bench.painter.closes == 0)

        writes.signal()
        try await until { bench.painter.painted.count == 13 }
        try await Task.sleep(for: .milliseconds(200))
        #expect(bench.painter.painted.count == 13)

        letThrough(writes)
        try await bench.idle()
        #expect(bench.painter.painted.count == 15)
        #expect(bench.kept(stone(15)))
        try await until { bench.sleeper.pending == [.seconds(20)] }
    }

    @Test("sign-out while a stone waits: the writes dropped end, and the stones on screen are drawn anew")
    func forgetWhileWaiting() async throws {
        let bench = PicturesBench(unsavedLimit: Self.twelve)
        let writes = try await full(bench, asking: 13)

        bench.pictures.forget()
        letThrough(writes)
        try await bench.idle()

        #expect(bench.painter.painted.count == 25)
        #expect(bench.pictures.look(stone(13)).isReady)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
    }

    @Test("a pause while a stone waits closes the engine, and nothing is drawn until the app is back")
    func pauseWhileWaiting() async throws {
        let bench = PicturesBench(unsavedLimit: Self.twelve)
        let writes = try await full(bench, asking: 13)

        bench.pictures.setPaused(true)
        #expect(bench.painter.closes == 1)
        letThrough(writes)
        try await bench.idle()
        #expect(bench.painter.painted.count == 12)

        bench.pictures.setPaused(false)
        try await bench.idle()
        #expect(bench.painter.painted.count == 13)
    }

    @Test("an engine left with nothing to draw once the writes end rests")
    func restsOnceTheWaitingStoneIsGone() async throws {
        let bench = PicturesBench(unsavedLimit: Self.twelve)
        let writes = bench.store.holdEachWrite()
        for size in 1...12 { bench.ask(stone(size), away: 0) }
        try await until { bench.painter.painted.count == 12 }
        let last = bench.ask(stone(13), away: 1)
        try await Task.sleep(for: .milliseconds(200))

        last.cancel()
        letThrough(writes)
        try await bench.idle()

        try await until { bench.sleeper.pending == [.seconds(20)] }
        #expect(bench.painter.painted.count == 12)
    }

    @Test("a write that fails has ended")
    func failedWritesEnd() async throws {
        // A file where the folder should be: no write can succeed.
        let root = StoneSamples.folder()
        try Data().write(to: root)
        let painter = FakeStonePainter()
        let pictures = StonePictures(
            open: { try await painter.open() }, store: StonePictureStore(root: root, version: "test"),
            unsavedLimit: Self.twelve)
        let asks = (1...15).map { pictures.ask(stone($0), away: 0) }

        try await until { pictures.isIdle }

        #expect(painter.painted.count == 15)
        asks.forEach { $0.cancel() }
    }

    @Test("a list of sixty small stones never waits for its writes")
    func aListDoesNotWait() {
        // 252 pixels a side: a stone of a person's page, its shadow included, on an iPhone.
        #expect(60 * 252 * 252 * 4 < StonePictures.unsavedLimit)
    }

    @Test("a picture heavier than the limit is drawn, and the next one waits for it")
    func heavierThanTheLimit() async throws {
        let bench = PicturesBench(unsavedLimit: 1)
        let writes = bench.store.holdEachWrite()
        for size in 1...3 { bench.ask(stone(size), away: CGFloat(size)) }
        try await until { bench.painter.painted.count == 1 }
        try await Task.sleep(for: .milliseconds(200))
        #expect(bench.painter.painted.count == 1)

        letThrough(writes)
        try await bench.idle()
        #expect(bench.painter.painted.count == 3)
        #expect(bench.pictures.unsaved == 0)
    }

    @Test("the engine is told of the next six stones, the nearest first, and no more of those gone")
    func tellsWhatComesNext() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let asks = try await firstDrawing(bench, then: 2...9)
        asks[1].cancel()
        bench.painter.releaseAllPaints()
        try await bench.idle()

        #expect(bench.painter.paintedDisplayed == [1, 2, 4, 5, 6, 7, 8, 9])
        #expect(bench.painter.expected[1] == [4, 5, 6, 7, 8, 9])
        #expect(bench.painter.expected.last == [])
    }

    @Test("once the stones that waited are gone, the engine is told that nothing comes")
    func tellsThatNothingComes() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        try await firstDrawing(bench, then: 2...4).forEach { $0.cancel() }
        bench.painter.releaseAllPaints()
        try await bench.idle()

        #expect(bench.painter.paintedDisplayed == [1])
        #expect(bench.painter.expected.count == 2)
        #expect(bench.painter.expected.last == [])
    }
}
