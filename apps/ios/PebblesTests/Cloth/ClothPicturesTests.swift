import CoreGraphics
import Foundation
import Observation
import os
import Testing
@testable import Pebbles

@MainActor
private struct Bench {
    let painter = FakeClothPainter()
    let sleeper = ManualSleep()
    let store = ClothPictureStore(root: ClothSamples.folder(), version: "test.1")
    let pictures: ClothPictures

    init() {
        let (painter, sleeper) = (painter, sleeper)
        pictures = ClothPictures(
            open: { try await painter.open() }, store: store, sleep: { try await sleeper.sleep($0) })
    }

    func ask(_ number: Int) -> Task<CGImage?, Never> {
        Task { await pictures.picture(ClothSamples.job(number)) }
    }

    /// How many pictures are on the device, once nothing is being drawn or written.
    func kept() async throws -> Int {
        try await until { pictures.isIdle }
        let folder = store.root.appendingPathComponent("test.1").path
        let names = (try? FileManager.default.contentsOfDirectory(atPath: folder)) ?? []
        return names.filter { $0 != "index.json" }.count
    }
}

@Suite("Cloth pictures", .timeLimit(.minutes(1)))
@MainActor
struct ClothPicturesTests {
    private let bench = Bench()
    private var painter: FakeClothPainter { bench.painter }
    private var pictures: ClothPictures { bench.pictures }
    private let job = ClothSamples.job(1)

    @Test("two asks for one picture share one drawing, which is then in memory and on the device")
    func drawsAJobOnce() async throws {
        painter.hold()
        let one = bench.ask(1), other = bench.ask(1)
        try await until { painter.opens == 1 && pictures.waiting == 2 }
        painter.release()

        let first = try #require(await one.value), second = try #require(await other.value)

        #expect(first === second && pictures.look(job) === first)
        #expect(await pictures.picture(job) === first)
        #expect(painter.painted == [job])
        #expect(try await bench.kept() == 1)
    }

    @Test("a picture kept on the device is not drawn")
    func keptPictureIsNotDrawn() async throws {
        await bench.store.write(try StoneSamples.picture(), for: job, epoch: bench.store.epoch)
        #expect(await pictures.picture(job) != nil)
        #expect(pictures.look(job) != nil)
        #expect(painter.opens == 0)
    }

    @Test("nothing is opened until a picture is asked for")
    func costsTheLaunchNothing() async throws {
        let versions = OSAllocatedUnfairLock(initialState: 0)
        @Sendable func version() -> String { versions.withLock { $0 += 1; return "test.1" } }
        let store = ClothPictureStore(root: ClothSamples.folder(), version: version())
        let painter = painter
        let pictures = ClothPictures(open: { try await painter.open() }, store: store)
        pictures.setPaused(true)
        pictures.setPaused(false)
        #expect(pictures.look(job) == nil)
        #expect(painter.opens == 0 && versions.withLock { $0 } == 0)
        #expect(await pictures.picture(job) != nil)
        #expect(painter.opens == 1 && versions.withLock { $0 } > 0)
        store.clear()
    }

    @Test("one who asked and left takes nothing from the other")
    func oneOfTwoLeaves() async throws {
        painter.hold()
        let gone = bench.ask(1), stays = bench.ask(1)
        try await until { pictures.waiting == 2 }
        gone.cancel()
        #expect(await gone.value == nil)
        painter.release()
        #expect(await stays.value != nil)
        #expect(painter.painted.count == 1)
    }

    @Test("a picture nobody waits for any more is not begun, but one begun is finished and kept")
    func everybodyLeaves() async throws {
        painter.hold()
        let first = bench.ask(1)
        try await until { painter.opens == 1 }
        let second = bench.ask(2)
        try await until { pictures.waiting == 2 }
        second.cancel()
        #expect(await second.value == nil)
        painter.release()
        #expect(await first.value != nil)

        painter.hold()
        let third = bench.ask(3)
        try await until { painter.painted.count == 2 }
        third.cancel()
        #expect(await third.value == nil)
        painter.release()
        try await until { pictures.look(ClothSamples.job(3)) != nil }
        #expect(painter.painted == [job, ClothSamples.job(3)])
        #expect(try await bench.kept() == 2)
    }

    @Test("whoever looked is told when the picture comes, and when it is forgotten")
    func lookersAreTold() async throws {
        let told = OSAllocatedUnfairLock(initialState: 0)
        func look() -> CGImage? {
            withObservationTracking { pictures.look(job) } onChange: { told.withLock { $0 += 1 } }
        }
        #expect(look() == nil)
        _ = await pictures.picture(job)
        #expect(told.withLock { $0 } == 1)
        #expect(look() != nil)
        pictures.forget()
        #expect(told.withLock { $0 } == 2)
        #expect(look() == nil)
    }

    @Test("work refused in the background is done again on return, and counts for nothing", arguments: [
        ClothError.interrupted, .gpu("refused"), .unavailable
    ])
    func backgroundIsNotAFailure(error: ClothError) async throws {
        painter.failPaints(Array(repeating: error, count: 4))
        let ask = bench.ask(1)
        for round in 1...4 {
            painter.hold()
            pictures.setPaused(false)
            try await until { painter.opens == round }
            painter.release()
            painter.hold()
            try await until { painter.painted.count == round }
            pictures.setPaused(true)
            painter.release()
            try await until { painter.closes == round }
        }
        #expect(pictures.waiting == 1 && bench.sleeper.pending.isEmpty)

        pictures.setPaused(false)

        #expect(await ask.value != nil)
    }

    @Test("nothing is drawn while paused, and the engine is closed")
    func paused() async throws {
        #expect(await pictures.picture(job) != nil)
        pictures.setPaused(true)
        #expect(painter.closes == 1)
        let ask = bench.ask(2)
        try await until { pictures.waiting == 1 }
        await bench.store.settled()
        #expect(painter.painted.count == 1)
        pictures.setPaused(false)
        #expect(await ask.value != nil)
    }

    @Test("work refused while the app looks active is tried again, each time later")
    func interruptedWhileActive() async throws {
        painter.failPaints(Array(repeating: ClothError.interrupted, count: 4))
        let ask = bench.ask(1)
        for seconds in [3, 6, 12, 24] {
            try await until { bench.sleeper.pending == [.seconds(seconds)] }
            bench.sleeper.fire(.seconds(seconds))
        }
        #expect(await ask.value != nil)
    }

    @Test("a job that cannot be drawn fails alone, and is not tried again")
    func aBadJobFailsAlone() async throws {
        painter.fail(job, with: ClothError.script("bad"))
        #expect(await pictures.picture(job) == nil)
        #expect(await pictures.picture(ClothSamples.job(2)) != nil)
        #expect(await pictures.picture(job) == nil)
        #expect(painter.painted.count == 2)
    }

    @Test("a number that is none is refused, and nobody waits for ever", arguments: [Double.nan, .infinity])
    func notANumber(density: Double) async throws {
        let job = ClothSamples.job(density: density)
        painter.fail(job, with: ClothError.script("not a number"))
        #expect(await pictures.picture(job) == nil)
    }

    @Test("three graphics errors in a row stop the drawing, not the reading")
    func threeErrorsInARow() async throws {
        await bench.store.write(try StoneSamples.picture(), for: ClothSamples.job(3), epoch: bench.store.epoch)
        painter.failPaints(Array(repeating: ClothError.gpu("no"), count: 3))
        let one = bench.ask(1), other = bench.ask(2)
        #expect(await one.value == nil)
        #expect(await other.value == nil)
        #expect(painter.painted.count == 3)
        #expect(await pictures.picture(ClothSamples.job(4)) == nil)
        #expect(await pictures.picture(ClothSamples.job(3)) != nil)
        #expect(painter.painted.count == 3)
    }

    @Test("a picture drawn in between starts the count again")
    func errorsNotInARow() async throws {
        for number in 1...3 {
            painter.failPaints([ClothError.gpu("no"), ClothError.gpu("no")])
            #expect(await bench.ask(number).value != nil)
        }
    }

    @Test("an engine that will not open is asked again, each time later")
    func openingIsRetried() async throws {
        painter.failOpening(Array(repeating: ClothError.script("not yet"), count: 9))
        let ask = bench.ask(1)
        for seconds in [3, 6, 12, 24, 48, 96, 192, 300, 300] {
            try await until { bench.sleeper.pending == [.seconds(seconds)] }
            bench.sleeper.fire(.seconds(seconds))
        }
        #expect(await ask.value != nil)
        #expect(painter.opens == 10)
    }

    @Test("a phone without the graphics to draw is not asked again")
    func noMetalIsFinal() async throws {
        painter.failOpening([ClothError.unavailable])
        #expect(await pictures.picture(job) == nil)
        #expect(await pictures.picture(ClothSamples.job(2)) == nil)
        #expect(painter.opens == 1 && bench.sleeper.pending.isEmpty)
    }

    /// Asked for after the sign-out, the second picture is drawn and written after whatever the first left.
    @Test("sign-out drops a drawing under way: nothing of it in memory or on the device")
    func signOutDropsWhatIsUnderWay() async throws {
        #expect(await pictures.picture(ClothSamples.job(9)) != nil)
        painter.hold()
        let ask = bench.ask(1)
        try await until { painter.painted.count == 2 }

        pictures.forget()

        #expect(await ask.value == nil)
        #expect(pictures.look(ClothSamples.job(9)) == nil)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
        #expect(painter.closes == 1)
        painter.release()
        #expect(await bench.ask(2).value != nil)
        #expect(pictures.look(job) == nil)
        #expect(try await bench.kept() == 1)
        #expect(await bench.store.read(job) == nil)
    }

    @Test("sign-out drops a write under way")
    func signOutDropsAWrite() async throws {
        let release = bench.store.holdWrites()
        #expect(await pictures.picture(job) != nil)
        pictures.forget()
        release.signal()
        #expect(try await bench.kept() == 0)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
    }

    @Test("sign-out drops a picture being read, and an engine being opened")
    func signOutDropsAReadAndAnOpening() async throws {
        await bench.store.write(try StoneSamples.picture(), for: job, epoch: bench.store.epoch)
        let release = bench.store.holdReads()
        let read = bench.ask(1)
        try await until { pictures.waiting == 1 }
        // Read from the file before it goes, or not at all: neither may show.
        pictures.forget()
        release.signal()
        #expect(await read.value == nil)

        painter.hold()
        let opened = bench.ask(2)
        try await until { painter.opens == 1 }
        pictures.forget()
        #expect(await opened.value == nil)
        painter.release()
        try await until { painter.closes == 1 }
        #expect(painter.painted.isEmpty)
        #expect(pictures.look(job) == nil)
    }

    @Test("the engine closes after twenty seconds with nothing to draw, and opens again")
    func closesAtRest() async throws {
        #expect(await pictures.picture(job) != nil)
        try await until { bench.sleeper.pending == [.seconds(20)] }
        #expect(painter.closes == 0)
        // Work in between starts the rest again.
        painter.hold()
        let second = bench.ask(2)
        try await until { painter.painted.count == 2 }
        #expect(bench.sleeper.pending.isEmpty)
        painter.release()
        #expect(await second.value != nil)
        try await until { bench.sleeper.pending == [.seconds(20)] }

        bench.sleeper.fire(.seconds(20))

        try await until { painter.closes == 1 }
        #expect(await bench.ask(3).value != nil)
        #expect(painter.opens == 2)
    }
}
