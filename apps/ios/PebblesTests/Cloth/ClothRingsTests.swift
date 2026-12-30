import Foundation
import os
import Testing
@testable import Pebbles

@Suite("Where a month's stones sit")
struct ClothRingsTests {
    private struct Pebble: Decodable { let day: Int, intensity: Int }

    /// `packages/cloth/golden/ring.json`, to two decimals.
    private struct Month: Decodable {
        let name: String
        let pebbles: [Pebble]
        let places: [ClothSeat]

        var asked: [ClothSand.Pebble] { pebbles.map { .init(day: $0.day, intensity: $0.intensity) } }
    }

    private static func golden() throws -> [Month] {
        let url = ClothGolden.root.appendingPathComponent("packages/cloth/golden/ring.json")
        return try JSONDecoder().decode([Month].self, from: Data(contentsOf: url))
    }

    private struct Broken: Error {}

    /// Stands in for the script: counts its runs, and fails as long as it is told to.
    private final class FakeScript: Sendable {
        private let state = OSAllocatedUnfairLock(initialState: (runs: 0, failures: 0))

        var runs: Int { state.withLock { $0.runs } }

        init(failures: Int = 0) { state.withLock { $0.failures = failures } }

        func run(_ pebbles: [ClothSand.Pebble]) throws -> [ClothSeat] {
            let failing = state.withLock { state in
                state.runs += 1
                defer { state.failures -= 1 }
                return state.failures > 0
            }
            // Long enough for a second ask to arrive meanwhile.
            Thread.sleep(forTimeInterval: 0.05)
            if failing { throw Broken() }
            return pebbles.map { ClothSeat(x: Double($0.day), y: 0, width: 1) }
        }
    }

    private static func isClose(_ seat: ClothSeat, _ place: ClothSeat) -> Bool {
        abs(seat.x - place.x) <= 0.0051 && abs(seat.y - place.y) <= 0.0051 && abs(seat.width - place.width) <= 0.0051
    }

    private static func pebble(_ day: Int, _ intensity: Int = 2) -> ClothSand.Pebble {
        .init(day: day, intensity: intensity)
    }

    @Test("the golden months sit where the package puts them, in the order asked")
    func goldenMonths() async throws {
        let months = try Self.golden()
        #expect(months.count == 9)
        let rings = ClothRings()
        for month in months {
            let seats = await rings.seats(month.asked)
            #expect(seats.count == month.places.count, "\(month.name)")
            #expect(zip(seats, month.places).allSatisfy(Self.isClose), "\(month.name)")
        }
    }

    @Test("a month given out of day order is answered in that order")
    func unsortedMonth() async throws {
        // Sixty crowded pebbles, not in day order: without the script they would sit elsewhere.
        let month = try #require(try Self.golden().first { $0.name == "sixty" })
        #expect(month.asked.map(\.day) != month.asked.map(\.day).sorted())

        let seats = await ClothRings().seats(month.asked)

        #expect(seats.count == 60)
        #expect(zip(seats, month.places).allSatisfy(Self.isClose))
    }

    @Test("asked twice at once, the script runs once")
    func askedTwice() async {
        let script = FakeScript()
        let rings = ClothRings(run: script.run)
        let month = [Self.pebble(3), Self.pebble(9)]

        async let first = rings.seats(month)
        async let second = rings.seats(month)
        let answers = await [first, second]

        #expect(script.runs == 1)
        #expect(answers[0] == answers[1])
        #expect(answers[0].map(\.x) == [3, 9])
    }

    @Test("only the last twelve months asked for are remembered")
    func twelveMonths() async {
        let script = FakeScript()
        let rings = ClothRings(run: script.run)
        for day in 1...12 { _ = await rings.seats([Self.pebble(day)]) }
        // Asked again, the first is no longer the oldest: the second is.
        _ = await rings.seats([Self.pebble(1)])
        _ = await rings.seats([Self.pebble(13)])
        #expect(script.runs == 13)

        _ = await rings.seats([Self.pebble(1)])
        #expect(script.runs == 13)
        _ = await rings.seats([Self.pebble(2)])
        #expect(script.runs == 14)
    }

    @Test("an empty month gives no seat")
    func emptyMonth() async {
        #expect(await ClothRings().seats([]).isEmpty)
    }

    @Test("without the script, each stone still sits on its day, sized by its intensity")
    func scriptFails() async {
        let script = FakeScript(failures: .max)
        let month = [Self.pebble(16, 3), Self.pebble(8, 1), Self.pebble(32, 2)]

        let seats = await ClothRings(run: script.run).seats(month)

        // Day 8 is a quarter turn clockwise from the foot, day 16 the top, day 32 the foot.
        let expected = [(180.5, 49.5, 46.0), (49.5, 180.5, 22.0), (180.5, 311.5, 32.0)]
            .map { ClothSeat(x: $0.0, y: $0.1, width: $0.2 * 0.87) }
        #expect(seats.count == 3)
        #expect(zip(seats, expected).allSatisfy(Self.isClose))
    }

    @Test("without the script, no two days share a place, and a full month's stones shrink as the ring's do")
    func scriptFailsOnAFullMonth() async throws {
        let month = (1...31).map { Self.pebble($0, 3) }

        let seats = await ClothRings(run: FakeScript(failures: .max).run).seats(month)
        let ring = try ClothScript(bundle: .main).ring(month)

        #expect(Set(seats.map { "\($0.x.rounded()) \($0.y.rounded())" }).count == 31)
        #expect(zip(seats, ring).allSatisfy { abs($0.width - $1.width) < 1e-9 })
    }

    @Test("a failed ask is not remembered")
    func failureNotKept() async {
        let script = FakeScript(failures: 1)
        let rings = ClothRings(run: script.run)
        let month = [Self.pebble(3)]

        let fallen = await rings.seats(month)
        let answered = await rings.seats(month)
        _ = await rings.seats(month)

        #expect(fallen != answered)
        #expect(answered.map(\.x) == [3])
        #expect(script.runs == 2)
    }
}
