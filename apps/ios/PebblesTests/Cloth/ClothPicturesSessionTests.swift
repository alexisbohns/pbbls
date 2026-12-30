import CoreGraphics
import Foundation
import Observation
import os
import Testing
@testable import Pebbles

/// The pictures bear people's names: none may pass from one account to the next.
@Suite("Cloth pictures between sessions", .timeLimit(.minutes(1)))
@MainActor
struct ClothPicturesSessionTests {
    private let bench = ClothPicturesBench()
    private var painter: FakeClothPainter { bench.painter }
    private var pictures: ClothPictures { bench.pictures }
    private let job = ClothSamples.job(1)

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
        pictures.sessionStarted()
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

    @Test("sign-out drops a picture already read, that nobody was given yet")
    func signOutDropsARead() async throws {
        await bench.store.write(try StoneSamples.picture(), for: job, epoch: bench.store.epoch)
        let gate = bench.store.holdReads()
        let read = bench.ask(1)
        try await until { gate.reached.wait(timeout: .now()) == .success }
        pictures.forget()
        #expect(await read.value == nil)
        gate.release.signal()
        try await until { pictures.isIdle }
        #expect(pictures.look(job) == nil)
        #expect(painter.opens == 0)
    }

    @Test("sign-out drops an engine being opened")
    func signOutDropsAnOpening() async throws {
        painter.hold()
        let ask = bench.ask(1)
        try await until { painter.opens == 1 }
        pictures.forget()
        #expect(await ask.value == nil)
        painter.release()
        try await until { painter.closes == 1 && pictures.isIdle }
        #expect(painter.painted.isEmpty)
    }

    @Test("between a sign-out and the next session, a screen still closing gets nothing and leaves nothing")
    func nothingBetweenSessions() async throws {
        pictures.forget()
        #expect(!pictures.isOpen)
        #expect(await pictures.picture(job) == nil)
        #expect(pictures.look(job) == nil)
        #expect(try await bench.kept() == 0)
        #expect(!FileManager.default.fileExists(atPath: bench.store.root.path))
        #expect(painter.opens == 0)

        pictures.sessionStarted()

        #expect(await pictures.picture(job) != nil)
        #expect(pictures.look(job) != nil)
        #expect(try await bench.kept() == 1)
    }

    /// Whichever comes first, the new session's screen or `sessionStarted`, the screen has its picture.
    @Test("a screen that asked just before its session started is told to ask again")
    func askedTooSoon() async throws {
        pictures.forget()
        #expect(await pictures.picture(job) == nil)
        let told = OSAllocatedUnfairLock(initialState: 0)
        withObservationTracking { _ = pictures.look(job) } onChange: { told.withLock { $0 += 1 } }
        // What a view puts in the id of its task.
        withObservationTracking { _ = pictures.isOpen } onChange: { told.withLock { $0 += 1 } }
        pictures.sessionStarted()
        #expect(told.withLock { $0 } == 2)
        #expect(pictures.isOpen)
    }

    @Test("a launch already signed in, with nothing to forget, goes on as it was")
    func sessionWithoutAForget() async throws {
        painter.hold()
        let ask = bench.ask(1)
        try await until { painter.opens == 1 }
        let told = OSAllocatedUnfairLock(initialState: 0)
        withObservationTracking { _ = (pictures.look(job), pictures.isOpen) } onChange: { told.withLock { $0 += 1 } }
        pictures.sessionStarted()
        #expect(told.withLock { $0 } == 0)
        painter.release()
        #expect(await ask.value != nil)
        #expect(painter.painted == [job])
    }
}
