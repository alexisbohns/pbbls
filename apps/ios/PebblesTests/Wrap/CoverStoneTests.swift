import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

@Suite("The cover's stones")
struct CoverStoneTests {
    private static let drawing = [GlyphStroke(d: "M10 10 L190 190", width: 6)]
    private static let ids = (0..<3).map { "00000000-0000-4000-8000-00000000000\($0)" }

    /// A small stone on day 3, then a medium and a large one on day 9.
    private static let cover = MonthCover(
        days: [
            CoverDay(day: 3, pebbles: [pebble(0, intensity: 1, polarity: .lowlight)]),
            CoverDay(day: 9, pebbles: [
                pebble(1, intensity: 2, polarity: .neutral), pebble(2, intensity: 3, polarity: .highlight)
            ])
        ],
        soulsInOrder: [], soulsByPresence: [])

    private static func pebble(_ at: Int, intensity: Int, polarity: ValencePolarity) -> CoverPebble {
        CoverPebble(momentId: ids[at], emotionId: "emotion-\(at)", intensity: intensity, polarity: polarity)
    }

    private static let seats = [
        ClothSeat(x: 100, y: 300, width: 19.14), ClothSeat(x: 200, y: 50, width: 27.84),
        ClothSeat(x: 300, y: 180, width: 40.02)
    ]

    /// The moment as the phone holds it once loaded. Its pebble has an id of its own.
    private static func moment(_ id: String) throws -> MomentSummary {
        let momentId = try #require(UUID(uuidString: id))
        let uuid = try #require(UUID(uuidString: "10000000-0000-4000-8000-000000000000"))
        let glyph = PebbleGlyph(id: uuid, name: nil, strokes: drawing, viewBox: "0 0 200 200", source: nil)
        let pebble = MomentSummary.PebbleSummary(
            id: uuid, intensity: 2, positiveness: 1, visibility: .private, emotion: nil, glyph: glyph, souls: [])
        return MomentSummary(
            id: momentId, name: nil, happenedAt: .distantPast, createdAt: .distantPast, firstSnapPath: nil,
            pebble: pebble)
    }

    /// Every moment loaded.
    private static let loaded = WrapLookups(moment: { try? moment($0) }, families: { _ in ["joy"] })

    private static func stones(
        _ lookups: WrapLookups = loaded, seats: [ClothSeat] = seats, side: CGFloat = 361
    ) -> [CoverStone] {
        CoverStone.of(cover, seats: seats, lookups: lookups, side: side)
    }

    /// By day, then by place in the day.
    private static func inOrder(_ stones: [CoverStone]) -> [CoverStone] {
        stones.sorted { ($0.day, $0.index) < ($1.day, $1.index) }
    }

    @Test("the sand is raked for the same pebbles, in the same order, on days counted from the 1st")
    func pebbles() {
        #expect(CoverStone.pebbles(Self.cover) == [
            .init(day: 4, intensity: 1), .init(day: 10, intensity: 2), .init(day: 10, intensity: 3)
        ])
    }

    @Test("the harness's October runs from the 1st to the 31st at most")
    func october() throws {
        let cover = try #require(try WrapPayloads.month("month-full").cover)
        let days = CoverStone.pebbles(cover).map(\.day)
        #expect(days.first == 1)
        #expect(days.allSatisfy { (1...31).contains($0) })
    }

    @Test("the 31st asks for the ring's 31, and an intensity the script has no size for is held to it")
    func edges() {
        let cover = MonthCover(
            days: [CoverDay(day: 30, pebbles: [
                Self.pebble(0, intensity: 0, polarity: .neutral), Self.pebble(1, intensity: 4, polarity: .neutral)
            ])],
            soulsInOrder: [], soulsByPresence: [])
        #expect(CoverStone.pebbles(cover) == [.init(day: 31, intensity: 1), .init(day: 31, intensity: 3)])
    }

    @Test("a light month's three sizes are those of the approved picture")
    func sizes() async {
        let seats = await ClothRings().seats(CoverStone.pebbles(Self.cover))
        let longest = Self.inOrder(Self.stones(seats: seats)).map { max($0.size.width, $0.size.height) }
        #expect(longest.count == 3)
        for (side, expected) in zip(longest, [19.14, 27.84, 40.02]) {
            #expect(abs(side - expected) < 0.001)
        }
    }

    @Test("a stone keeps its outline's proportions and scales with the sand", arguments: [361, 180.5] as [CGFloat])
    func proportions(side: CGFloat) {
        let stones = Self.inOrder(Self.stones(side: side))
        for (stone, seat) in zip(stones, Self.seats) {
            #expect(abs(max(stone.size.width, stone.size.height) - seat.width * side / 361) < 0.001)
            #expect(abs(stone.centre.x - seat.x * side / 361) < 0.001)
            #expect(abs(stone.centre.y - seat.y * side / 361) < 0.001)
        }
        for (stone, group) in zip(stones, [ValenceSizeGroup.small, .medium, .large]) {
            let outline = PebbleOutlineGeometry.aspectRatio(for: group)
            #expect(abs(stone.size.width / stone.size.height - outline) < 0.001)
        }
        #expect(stones.map(\.inputs.displayed) == stones.map { StoneInputs.displayed(in: $0.size) })
    }

    @Test("a stone comes with its moment, drawn from its pebble, and only then")
    func comesWithItsMoment() throws {
        #expect(Self.stones(WrapLookups()).isEmpty)
        let moment = try Self.moment(Self.ids[1])
        let stones = Self.stones(WrapLookups(
            moment: { $0 == Self.ids[1] ? moment : nil }, families: { _ in ["peace", "joy"] }))
        let stone = try #require(stones.first)
        #expect(stones.count == 1)
        // Its own place, whatever the others wait for.
        #expect(stone.centre == CGPoint(x: 200, y: 50))
        #expect(stone.id == "9.0")
        #expect(stone.inputs.pebbleId == moment.pebble?.id)
        #expect(stone.inputs.pebbleId != moment.id)
        #expect(stone.inputs.strokes == Self.drawing)
        #expect(stone.inputs.families == ["peace", "joy"])
        #expect(stone.inputs.positiveness == 1)
    }

    @Test("opened from Home, which has moments for the cover alone, the stones are there and felt")
    func fromHome() {
        var home = Self.loaded
        home.moment = { _ in nil }
        #expect(Self.stones(home).isEmpty)
        home.coverMoment = { try? Self.moment($0) }
        #expect(Self.stones(home).count == 3)
        let felt = CoverStone.beats(Self.cover, seats: Self.seats, lookups: home).map(\.isSeen)
        #expect(felt == [true, true, true])
    }

    @Test("the lowest stones are drawn last")
    func lowestLast() {
        #expect(Self.stones().map(\.centre.y) == [50, 180, 300])
    }

    @Test("seats that are not this month's place no stone")
    func otherSeats() {
        #expect(Self.stones(seats: []).isEmpty)
        #expect(Self.stones(seats: Array(Self.seats.prefix(2))).isEmpty)
    }
}
