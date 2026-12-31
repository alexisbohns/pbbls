import Foundation
import Testing
@testable import Pebbles

@Suite("Cloth band scroll")
struct ClothBandScrollTests {
    private let screen = 393.0

    /// Six people of 90, 26 apart, and as much room at each end.
    private let people = [26.0, 142, 258, 374, 490, 606].map { (left: Double) in left...(left + 90) }
    private var width: Double { 722 }
    private var end: Double { width - screen }

    @Test("within its ends, the cloth moves with the scroll", arguments: [0.0, -100, -329])
    func free(left: Double) {
        #expect(ClothBandStops.hold(left: left, width: width, screen: screen) == 0)
    }

    @Test("past an end, the cloth stays on the screen's edge")
    func held() {
        #expect(80 + ClothBandStops.hold(left: 80, width: width, screen: screen) == 0)
        #expect(-409 + ClothBandStops.hold(left: -409, width: width, screen: screen) + width == screen)
    }

    @Test("a cloth that shrank to the screen under a scroll is brought back to its place")
    func shrunk() {
        #expect(ClothBandStops.hold(left: -329, width: screen, screen: screen) == 329)
        #expect(ClothBandStops.hold(left: 0, width: screen, screen: screen) == 0)
    }

    @Test("a cloth narrower than the screen is not moved, wherever it is laid", arguments: [0.0, 46.5, -10])
    func narrow(left: Double) {
        #expect(ClothBandStops.hold(left: left, width: 300, screen: screen) == 0)
    }

    @Test("both ends are stops, and nothing lies past them")
    func ends() {
        let stops = ClothBandStops.stops(people, width: width, screen: screen)
        #expect(stops.first == 0 && stops.last == end)
        #expect(stops.allSatisfy { (0...end).contains($0) })
        #expect(ClothBandStops.rest(near: 5_000, people: people, width: width, screen: screen) == end)
        #expect(ClothBandStops.rest(near: -5_000, people: people, width: width, screen: screen) == 0)
    }

    @Test("everyone who can reach the start of the screen stops there", arguments: [320.0, 375, 393, 402, 430, 440])
    func everyone(screen: Double) throws {
        let inputs = try ClothBenchInputs.load(
            from: ClothGolden.root.appendingPathComponent("packages/cloth/golden/inputs.json"))
        for band in [try ClothBenchBand.six(inputs), try .twelve(inputs)] {
            let (piece, names) = try band.placed(inputs)
            let people = ClothBenchPicture(title: "", piece: piece, names: names, files: [("", false)]).people
            let width = piece.size.width, room = people[0].lowerBound
            for (name, person) in zip(names, people) where person.lowerBound - room < width - screen {
                // Let go a little to either side of them.
                for x in [-20.0, 0, 20] {
                    let rest = ClothBandStops.rest(
                        near: person.lowerBound - room + x, people: people, width: width, screen: screen)
                    let isEnd = x != 0 && rest == width - screen
                    #expect(isEnd || abs(person.lowerBound - rest - room) < 0.001, "\(name.text), \(x)")
                }
            }
        }
    }

    @Test("without anyone it rests where it was going")
    func loose() {
        #expect(ClothBandStops.rest(near: 137, people: [], width: width, screen: screen) == 137)
    }
}
