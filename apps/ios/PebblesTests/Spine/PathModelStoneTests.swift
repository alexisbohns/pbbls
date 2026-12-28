import Foundation
import Testing
@testable import Pebbles

/// The Path has its stones' materials readied: one pebble for each kind it loaded, and once.
@MainActor
@Suite("Path model stones", .timeLimit(.minutes(1)))
struct PathModelStoneTests {
    private let painter = FakeStonePainter()
    private let sleeper = ManualSleep()

    private func model() -> PathModel {
        PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
    }

    private func pictures() -> StonePictures {
        StonePictures(open: { [painter] in try await painter.open() },
                      store: StonePictureStore(root: StoneSamples.folder(), version: "test"),
                      sleep: { [sleeper] in try await sleeper.sleep($0) })
    }

    /// An appearance of the tab, as `PathView` makes one: the hosts are set again, then the feed loads.
    private func appear(
        _ model: PathModel, _ pictures: StonePictures, _ moments: [MomentSummary]
    ) async throws {
        model.stones = PathStones(
            families: { SpineFixtureWeek.family(of: $0.emotion).map { [$0] } ?? [] },
            prepare: { pictures.prepare(for: $0) })
        await model.load { moments }
        try await until { pictures.isIdle && pictures.toPrepare.isEmpty }
    }

    @Test("one pebble for each valence and families is handed over, without its sign")
    func oneOfEachKind() async throws {
        var made: [[StoneInputs]] = []
        let model = model()
        model.stones = PathStones(families: { _ in ["joy"] }, prepare: { made.append($0) })
        await model.load { SpineFixtureWeek.moments + SpineFixtureWeek.moments }
        let kinds = try #require(made.first)
        let valences = Set(SpineFixtureWeek.moments.compactMap(\.pebble?.valence))
        #expect(kinds.count == valences.count)
        #expect(Set(kinds).count == kinds.count)
        #expect(kinds.allSatisfy { $0.strokes == nil && $0.families == ["joy"] })
    }

    @Test("a return to the tab leaves the resting engine shut")
    func aReturnOpensNothing() async throws {
        let (model, pictures) = (model(), pictures())
        try await appear(model, pictures, SpineFixtureWeek.moments)
        try await until { sleeper.pending == [StonePictures.rest] }
        sleeper.fire(StonePictures.rest)
        try await until { painter.closes == 1 }
        let prepared = painter.log

        try await appear(model, pictures, SpineFixtureWeek.moments)
        #expect(painter.opens == 1)
        #expect(painter.log == prepared)
    }

    @Test("a reload with one new kind of pebble prepares that one alone")
    func oneNewKind() async throws {
        let (model, pictures) = (model(), pictures())
        let first = SpineFixtureWeek.moments.filter { $0.pebble?.positiveness != -1 }
        let lowlight = try #require(SpineFixtureWeek.moments.first { $0.pebble?.positiveness == -1 })
        try await appear(model, pictures, first)
        let before = painter.log.count
        try await appear(model, pictures, first + [lowlight])
        #expect(Array(painter.log.dropFirst(before)) == ["prepare material--1"])
    }

    @Test("stones told of before the palettes are told of again with their families")
    func latePalettes() async throws {
        var made: [[StoneInputs]] = []
        var families = [StoneInputs.unloadedFamily]
        let model = model()
        model.stones = PathStones(families: { _ in families }, prepare: { made.append($0) })
        await model.load { SpineFixtureWeek.moments }
        families = ["joy"]
        model.readyStones()
        #expect(made.count == 2)
        #expect(made.last?.allSatisfy { $0.families == ["joy"] } == true)
    }
}
