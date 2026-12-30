import Testing
@testable import Pebbles

@Suite("Cloth band scroll")
struct ClothBandScrollTests {
    private let screen = 393.0

    /// Six people of 90, 26 apart, and as much room at each end.
    private let people = (0..<6).map { 26 + Double($0) * 116...116 + Double($0) * 116 }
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

    @Test("both ends are stops, and nothing lies past them")
    func ends() {
        let stops = ClothBandStops.stops(people, width: width, screen: screen)
        #expect(stops.first == 0 && stops.last == end)
        #expect(stops.allSatisfy { (0...end).contains($0) })
        #expect(ClothBandStops.rest(near: 5_000, people: people, width: width, screen: screen) == end)
        #expect(ClothBandStops.rest(near: -5_000, people: people, width: width, screen: screen) == 0)
    }

    @Test("between the ends, someone is whole at the start and someone is cut at the far edge",
          arguments: [320.0, 375, 393, 402, 430, 440])
    func cut(screen: Double) {
        let stops = ClothBandStops.stops(people, width: width, screen: screen).dropFirst().dropLast()
        #expect(!stops.isEmpty)
        for stop in stops {
            let first = people.first { $0.upperBound > stop }
            #expect((first?.lowerBound ?? 0) >= stop, "\(stop) cuts whoever comes first")
            #expect(people.contains { $0.lowerBound + 8 <= stop + screen && stop + screen <= $0.upperBound - 8 },
                    "nobody is cut at \(stop + screen)")
        }
    }

    @Test("without anyone it rests where it was going")
    func loose() {
        #expect(ClothBandStops.rest(near: 137, people: [], width: width, screen: screen) == 137)
    }
}
