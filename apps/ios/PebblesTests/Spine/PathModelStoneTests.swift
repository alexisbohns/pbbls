import Foundation
import Testing
@testable import Pebbles

/// The Path has its stones' materials readied: once for what it loaded, not again for the same.
@MainActor
@Suite("Path model stones")
struct PathModelStoneTests {
    @MainActor
    private final class Calls { var made: [[StoneInputs]] = [] }

    private func model(_ calls: Calls) -> PathModel {
        let model = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
        model.stones = PathStones(families: { _ in ["joy"] }, prepare: { calls.made.append($0) })
        return model
    }

    @Test("a load prepares every pebble's stone at its size on the Path")
    func prepares() async throws {
        let calls = Calls()
        await model(calls).load { SpineFixtureWeek.moments }
        let inputs = try #require(calls.made.first)
        let pebbles = SpineFixtureWeek.moments.compactMap(\.pebble)
        #expect(inputs.map(\.pebbleId) == pebbles.map(\.id))
        for (stone, pebble) in zip(inputs, pebbles) {
            #expect(stone == StoneInputs(pebble: pebble, families: ["joy"],
                                         size: SpineLayout.stoneSize(pebble.valence.sizeGroup)))
        }
    }

    @Test("the same stones are not prepared again, others are")
    func onlyWhenTheSetChanges() async {
        let calls = Calls()
        let model = model(calls)
        await model.load { SpineFixtureWeek.moments }
        await model.load { SpineFixtureWeek.moments }
        await model.load { SpineFixtureWeek.moments.reversed() }
        #expect(calls.made.count == 1)
        await model.load { Array(SpineFixtureWeek.moments.prefix(3)) }
        #expect(calls.made.count == 2)
    }
}
