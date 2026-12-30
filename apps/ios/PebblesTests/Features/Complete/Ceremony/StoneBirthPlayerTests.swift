import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("The birth of the ceremony's stone", .timeLimit(.minutes(1)))
struct StoneBirthPlayerTests {
    private let bench = PicturesBench()
    private let player = StoneBirthPlayer()
    /// The fake film lasts 3 s.
    private let ends = FakeStonePainter.film.clock.ends

    private func begin() async { #expect(await player.ready(StoneSamples.job(), from: bench.pictures)) }

    @Test("of the images asked for while one is drawn, only the last is")
    func drawsOneAtATime() async throws {
        await begin()
        for seconds in [0.1, 0.2, 0.3, 0.4] { player.show(seconds) }
        try await until { bench.painter.birthDraws.last == 0.4 }
        // The first ask starts its drawing once the others are made.
        #expect(bench.painter.birthDraws == [0, 0.4])
        player.show(0.5)
        try await until { bench.painter.birthDraws.last == 0.5 }
    }

    @Test("at its end the picture takes over, and the engine goes back to the other stones")
    func ends() async throws {
        await begin()
        player.show(ends - 0.01)
        player.show(ends)
        #expect(!player.isShowing && player.image == nil && !player.isLost)
        #expect(bench.painter.birthCloses == 1 && !bench.pictures.isABirthOn)
        // An image that was under way goes nowhere.
        try await Task.sleep(for: .milliseconds(50))
        #expect(player.image == nil && !player.isLost)
        player.lose()
        #expect(!player.isLost)
    }

    @Test("a birth left on the way, or whose theme changes, is lost and gives the engine back")
    func leftMidBirth() async throws {
        await begin()
        player.lose()
        player.lose()
        #expect(player.isLost && !player.isShowing && player.image == nil)
        #expect(bench.painter.birthCloses == 1)
        player.show(1)
        #expect(await player.ready(StoneSamples.job(), from: bench.pictures) == false)
        #expect(bench.painter.birthDraws == [0])
    }

    @Test("a birth that fails on the way is lost")
    func failsMidBirth() async throws {
        await begin()
        bench.painter.failLightDraws([StoneEngineError.gpu("gone")])
        player.show(1)
        try await until { player.isLost }
        #expect(!player.isShowing && player.image == nil && bench.painter.birthCloses == 1)
    }

    @Test("a first image that fails, or a birth nobody can give, is no birth")
    func noBirth() async throws {
        bench.painter.failLightDraws([StoneEngineError.script("no")])
        #expect(await player.ready(StoneSamples.job(), from: bench.pictures) == false)
        #expect(!player.isShowing && !player.isLost && !bench.pictures.isABirthOn)
        bench.painter.failBirths([StoneEngineError.script("no")])
        #expect(await StoneBirthPlayer().ready(StoneSamples.job(), from: bench.pictures) == false)
    }

    @Test("a step left closes it, and nothing starts any more")
    func closes() async throws {
        await begin()
        player.close()
        player.close()
        #expect(bench.painter.birthCloses == 1 && !player.isShowing && !player.isLost)
        #expect(await player.ready(StoneSamples.job(), from: bench.pictures) == false)
    }
}
