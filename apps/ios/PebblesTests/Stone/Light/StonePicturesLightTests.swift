import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("The light of the opened stone, in the queue", .timeLimit(.minutes(1)))
struct StonePicturesLightTests {
    private let painter = FakeStonePainter()
    private let sleep = ManualSleep()
    private let pictures: StonePictures

    init() {
        pictures = StonePictures(open: { [painter] in try await painter.open() },
                                 store: StonePictureStore(root: StoneSamples.folder()),
                                 sleep: { [sleep] in try await sleep.sleep($0) })
    }

    @Test("a light shares the engine, which rests only once it is closed")
    func holdsTheRest() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job()))
        try await until { !pictures.busy }
        #expect(painter.opens == 1 && !sleep.pending.contains(StonePictures.rest))
        _ = try await light.draw(lean: .zero, moving: true)
        light.close()
        light.close()
        #expect(painter.lightCloses == 1)
        try await until { sleep.pending == [StonePictures.rest] }
        sleep.fire(StonePictures.rest)
        try await until { painter.closes == 1 }
    }

    @Test("a stone that is awaited comes before the light")
    func stonesFirst() async throws {
        painter.holdOpen()
        let opening = Task { await pictures.openLight(StoneSamples.job(1)) }
        try await until { painter.opens == 1 }
        let ask = pictures.ask(StoneSamples.job(2), away: 0)
        defer { ask.cancel() }
        try await until { pictures.nextToDraw() != nil }
        painter.holdPaints()
        painter.releaseOpen()
        try await until { painter.painted.count == 1 }
        #expect(painter.lit.isEmpty)
        painter.releaseAllPaints()
        #expect(await opening.value != nil)
    }

    @Test("a material waits for the light to be over")
    func preparesAfter() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job()))
        try await until { !pictures.busy }
        pictures.prepare(for: [.kind(positiveness: 0, intensity: 2, families: ["joy"])])
        try await Task.sleep(for: .milliseconds(20))
        #expect(painter.log.isEmpty)
        light.close()
        try await until { painter.log == ["prepare material-0"] }
    }

    @Test("a sign-out ends the light")
    func signOut() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job()))
        try await until { !pictures.busy }
        pictures.forget()
        #expect(painter.lightCloses == 1 && painter.closes == 1)
        await #expect(throws: CancellationError.self) { try await light.draw(lean: .zero, moving: false) }
        #expect(await pictures.openLight(StoneSamples.job()) != nil)
    }

    @Test("in a pause a light has its last image, no other is given, and the engine goes with it")
    func pause() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job()))
        try await until { !pictures.busy }
        pictures.setPaused(true)
        #expect(await pictures.openLight(StoneSamples.job()) == nil)
        _ = try await light.draw(lean: .zero, moving: false)
        #expect(painter.closes == 0)
        light.close()
        #expect(painter.lightCloses == 1 && painter.closes == 1)
        pictures.setPaused(false)
        #expect(await pictures.openLight(StoneSamples.job()) != nil)
    }

    @Test("a stone being drawn as a light loses the engine is drawn again, and no loss is counted")
    func lossUnderAStone() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job()))
        try await until { !pictures.busy }
        painter.holdPaints()
        let ask = pictures.ask(StoneSamples.job(2), away: 0)
        defer { ask.cancel() }
        try await until { painter.painted.count == 1 }
        painter.failLightDraws([StoneEngineError.gpu("lost")])
        await #expect(throws: StoneEngineError.self) { try await light.draw(lean: .zero, moving: true) }
        painter.failPaints([StoneEngineError.unavailable])
        painter.releasePaint()
        // Read while the second try is held: its success would forget the losses.
        try await until { painter.painted.count == 2 }
        #expect(pictures.losses == 0 && pictures.failedCount == 0)
        painter.releaseAllPaints()
        try await until { !pictures.busy }
    }

    @Test("ended or cancelled while it is baked, the bake is given back", arguments: [true, false])
    func endedWhileBaked(paused: Bool) async throws {
        painter.holdLights()
        let opening = Task { await pictures.openLight(StoneSamples.job()) }
        try await until { painter.lit.count == 1 }
        if paused { pictures.setPaused(true) } else { opening.cancel() }
        #expect(await opening.value == nil)
        painter.releaseLights()
        try await until { painter.lightCloses == 1 && !pictures.busy }
        #expect(pictures.lights.isEmpty && pictures.lightAsks.isEmpty)
    }

    @Test("three lights that fail end the asking, and the stones are still drawn")
    func failures() async throws {
        painter.failLights(Array(repeating: StoneEngineError.gpu("lost"), count: 5))
        for _ in 0..<4 { #expect(await pictures.openLight(StoneSamples.job()) == nil) }
        #expect(painter.lit.count == 3 && !pictures.gaveUp)
        #expect(await pictures.settled(StoneSamples.job(2), within: .seconds(30)))
        pictures.setPaused(true)
        pictures.setPaused(false)
        painter.failLights([])
        #expect(await pictures.openLight(StoneSamples.job()) != nil)
    }

    @Test("a light that fails as it is drawn closes the engine it lost")
    func drawFails() async throws {
        let light = try #require(await pictures.openLight(StoneSamples.job()))
        try await until { !pictures.busy }
        painter.failLightDraws([StoneEngineError.gpu("lost")])
        await #expect(throws: StoneEngineError.self) { try await light.draw(lean: .zero, moving: true) }
        #expect(painter.lightCloses == 1 && painter.closes == 1 && pictures.lights.isEmpty)
    }
}
