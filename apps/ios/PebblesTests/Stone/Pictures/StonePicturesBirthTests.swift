import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("The birth of a stone, in the queue", .timeLimit(.minutes(1)))
struct StonePicturesBirthTests {
    private let painter = FakeStonePainter()
    private let sleep = ManualSleep()
    private let pictures: StonePictures

    init() {
        pictures = StonePictures(open: { [painter] in try await painter.open() },
                                 store: StonePictureStore(root: StoneSamples.folder()),
                                 sleep: { [sleep] in try await sleep.sleep($0) })
    }

    @Test("a birth ends the lights, and none is given while it lasts")
    func oneAtATime() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job(1)))
        let birth = try #require(await pictures.openBirth(StoneSamples.job(2)))
        #expect(birth.film == FakeStonePainter.film)
        #expect(painter.lightCloses == 1 && painter.opens == 1)
        await #expect(throws: CancellationError.self) { try await light.draw(lean: .zero, moving: true) }
        #expect(await pictures.openLight(StoneSamples.job(1)) == nil)
        _ = try await birth.draw(at: 0.5)
        #expect(painter.birthDraws == [0.5])

        let second = try #require(await pictures.openBirth(StoneSamples.job(3)))
        #expect(painter.birthCloses == 1)
        await #expect(throws: CancellationError.self) { try await birth.draw(at: 0.6) }
        second.close()
        second.close()
        #expect(painter.birthCloses == 2)
        #expect(await pictures.openLight(StoneSamples.job(1)) != nil)
    }

    @Test("the stones asked for wait for the birth to be over")
    func stonesWait() async throws {
        painter.holdOpen()
        let ask = pictures.ask(StoneSamples.job(1), away: 0)
        defer { ask.cancel() }
        try await until { painter.opens == 1 }
        let opening = Task { await pictures.openBirth(StoneSamples.job(2)) }
        try await until { pictures.isABirthOn }
        painter.releaseOpen()
        let birth = try #require(await opening.value)
        try await until { !pictures.busy }
        #expect(painter.painted.isEmpty && !sleep.pending.contains(StonePictures.rest))
        birth.close()
        try await until { painter.painted.count == 1 }
    }

    @Test("what a birth needs is built ahead, without a birth")
    func prepares() async throws {
        await pictures.prepareBirth(like: StoneSamples.job(positiveness: 0).inputs)
        #expect(painter.log == ["prepare birth-0"] && painter.born.isEmpty && pictures.loans.isEmpty)
        try await until { sleep.pending == [StonePictures.rest] }
        let birth = try #require(await pictures.openBirth(StoneSamples.job()))
        await pictures.prepareBirth(like: StoneSamples.job(positiveness: 1).inputs)
        #expect(painter.log.count == 1)
        birth.close()
    }

    @Test("a birth that fails, or that a sign-out ends, says so, and none is on")
    func ends() async throws {
        painter.failBirths([StoneEngineError.script("no")])
        #expect(await pictures.openBirth(StoneSamples.job()) == nil)
        #expect(painter.closes == 0 && !pictures.isABirthOn)

        var birth = try #require(await pictures.openBirth(StoneSamples.job()))
        painter.failLightDraws([StoneEngineError.gpu("gone")])
        await #expect(throws: StoneEngineError.self) { try await birth.draw(at: 0) }
        #expect(painter.closes == 1 && painter.birthCloses == 1 && !pictures.isABirthOn)

        birth = try #require(await pictures.openBirth(StoneSamples.job()))
        pictures.forget()
        await #expect(throws: CancellationError.self) { try await birth.draw(at: 0) }
        #expect(painter.birthCloses == 2 && painter.closes == 2)

        pictures.setPaused(true)
        #expect(await pictures.openBirth(StoneSamples.job()) == nil)
    }

    @Test("a birth left while it opens is given back")
    func leftWhileOpening() async throws {
        painter.holdLights()
        let opening = Task { await pictures.openBirth(StoneSamples.job()) }
        try await until { painter.born.count == 1 }
        opening.cancel()
        #expect(await opening.value == nil)
        painter.releaseLights()
        try await until { painter.birthCloses == 1 && !pictures.busy }
        #expect(!pictures.isABirthOn)
    }
}
