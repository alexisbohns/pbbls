import Foundation
import Testing
@testable import Pebbles

/// Saving a long band takes memory beside its picture, and so does drawing one: never both at once.
@Suite("Cloth pictures being saved", .timeLimit(.minutes(1)))
@MainActor
struct ClothPicturesSavingTests {
    private let bench = ClothPicturesBench()
    private var painter: FakeClothPainter { bench.painter }
    private var pictures: ClothPictures { bench.pictures }
    private let first = ClothSamples.job(1), second = ClothSamples.job(2)

    /// Time enough for the second to be looked for on the device, and drawn if it could be.
    private func expectTheSecondWaits() async throws {
        try await until { pictures.waiting == 1 }
        #expect(await bench.store.read(second) == nil)
        try await Task.sleep(for: .milliseconds(100))
        #expect(painter.painted == [first] && pictures.waiting == 1)
        // Waiting is not rest.
        #expect(bench.sleeper.pending.isEmpty)
    }

    private func expectItClosesAtRest(closed: Int = 0) async throws {
        try await until { bench.sleeper.pending == [.seconds(20)] }
        #expect(painter.closes == closed)
        bench.sleeper.fire(.seconds(20))
        try await until { painter.closes == closed + 1 }
    }

    @Test("a second long band is drawn once the first is saved, by the same engine", arguments: [false, true])
    func longBandsWait(askedTogether: Bool) async throws {
        painter.drawLong()
        let saving = bench.store.holdWrites()
        if askedTogether { painter.hold() }
        let one = bench.ask(1)
        if askedTogether {
            try await until { painter.opens == 1 }
        } else {
            #expect(await one.value != nil)
            try await until { bench.sleeper.pending == [.seconds(20)] }
        }
        let other = bench.ask(2)
        if askedTogether {
            try await until { pictures.waiting == 2 }
            painter.release()
        }
        // The first is given before it is saved.
        #expect(await one.value != nil)
        try await expectTheSecondWaits()

        saving.signal()

        #expect(await other.value != nil)
        #expect(painter.painted == [first, second] && painter.opens == 1)
        #expect(try await bench.kept() == 2)
        try await expectItClosesAtRest()
    }

    @Test("small pieces do not wait for one another")
    func smallPiecesDoNotWait() async throws {
        let saving = bench.store.holdWrites()
        #expect(await bench.ask(1).value != nil)
        #expect(await bench.ask(2).value != nil)
        saving.signal()
        #expect(try await bench.kept() == 2)
    }

    @Test("a long band that could not be saved lets the next be drawn")
    func failedWrite() async throws {
        // A file where the folder should be.
        try Data().write(to: bench.store.root)
        defer { try? FileManager.default.removeItem(at: bench.store.root) }
        painter.drawLong()
        let saving = bench.store.holdWrites()
        #expect(await bench.ask(1).value != nil)
        let other = bench.ask(2)
        try await expectTheSecondWaits()

        saving.signal()

        #expect(await other.value != nil)
        #expect(try await bench.kept() == 0)
        try await expectItClosesAtRest()
    }

    @Test("a sign-out drops the save, and the next session's band is drawn after it")
    func signOut() async throws {
        painter.drawLong()
        let saving = bench.store.holdWrites()
        #expect(await bench.ask(1).value != nil)
        pictures.forget()
        pictures.sessionStarted()
        let other = bench.ask(2)
        try await expectTheSecondWaits()

        saving.signal()

        #expect(await other.value != nil)
        #expect(try await bench.kept() == 1)
        #expect(await bench.store.read(first) == nil)
        try await expectItClosesAtRest(closed: 1)
    }

    @Test("a sign-out while a band waits gives it nothing, and leaves nothing running")
    func signOutWhileWaiting() async throws {
        painter.drawLong()
        let saving = bench.store.holdWrites()
        #expect(await bench.ask(1).value != nil)
        let other = bench.ask(2)
        try await expectTheSecondWaits()
        pictures.forget()
        #expect(await other.value == nil)
        saving.signal()
        #expect(try await bench.kept() == 0)
        #expect(painter.painted == [first] && painter.closes == 1 && bench.sleeper.pending.isEmpty)
    }

    @Test("a pause while a band waits closes the engine, and the return draws it")
    func pausedWhileWaiting() async throws {
        painter.drawLong()
        let saving = bench.store.holdWrites()
        #expect(await bench.ask(1).value != nil)
        let other = bench.ask(2)
        try await expectTheSecondWaits()
        pictures.setPaused(true)
        #expect(painter.closes == 1)
        saving.signal()
        try await until { pictures.isIdle }
        #expect(painter.painted == [first] && pictures.waiting == 1)

        pictures.setPaused(false)

        #expect(await other.value != nil)
        try await expectItClosesAtRest(closed: 1)
    }

    @Test("the engine closes at rest when whoever waited has left")
    func theOneWaitingLeaves() async throws {
        painter.drawLong()
        let saving = bench.store.holdWrites()
        #expect(await bench.ask(1).value != nil)
        let other = bench.ask(2)
        try await expectTheSecondWaits()
        other.cancel()
        #expect(await other.value == nil)
        saving.signal()
        try await expectItClosesAtRest()
        #expect(painter.painted == [first])
    }
}
