import Foundation
import Testing
@testable import Pebbles

@Suite("Who is on a pebble's band, and where")
struct PebbleBandTests {
    private static let drawing = [GlyphStroke(d: "M10 10 L190 190", width: 6)]

    // MARK: - Who

    private static func id(_ number: Int) -> String {
        String(format: "44444444-4444-4444-8444-%012d", number)
    }

    /// A pebble with these people, as `v_moments_full` sends them.
    private static func moment(_ souls: [(number: Int, name: String)]) throws -> MomentDetail {
        let list = souls.map { #"{"id": "\#(id($0.number))", "name": "\#($0.name)"}"# }.joined(separator: ",")
        let json = """
        {"id": "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a01", "user_id": "5f0e1d2c-3b4a-4958-8776-655443322110",
         "happened_at": "2026-10-08T19:00:00+00:00", "created_at": "2026-10-08T19:10:00+00:00",
         "updated_at": "2026-10-08T19:10:00+00:00", "snaps": [],
         "pebble": {"id": "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a01", "intensity": 2, "positiveness": 1,
                    "visibility": "private",
                    "emotion": {"id": "22222222-2222-4222-8222-222222222222", "slug": "joy", "name": "Joy"},
                    "souls": [\(list)]}}
        """
        return try JSONDecoder().decode(MomentDetail.self, from: Data(json.utf8))
    }

    private static func people(
        _ souls: [(number: Int, name: String)], undrawn: Set<Int> = []
    ) throws -> [PebbleBand.Person] {
        let drawn = souls.filter { !undrawn.contains($0.number) }.map { (id($0.number), drawing) }
        let glyphs = Dictionary(drawn, uniquingKeysWith: { first, _ in first })
        return PebbleBand.people(try moment(souls), glyphs: glyphs, order: [])
    }

    @Test("people stand in the order the object names them", arguments: [
        [String](), [PebbleBandTests.id(9), PebbleBandTests.id(3), PebbleBandTests.id(5)]
    ])
    func objectsOrder(order: [String]) throws {
        let detail = try Self.moment((1...10).map { ($0, "P\($0)") })
        let snapshot = MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil)
        let object = ObjectPeople.line(
            for: snapshot, soulNames: [:], order: order, locale: SpineStrings.appLocale, namedInFull: .max)
        let ids = PebbleBand.people(detail, glyphs: [:], order: order).map(\.id)
        #expect(ids == object.line.named)
        #expect(ids.count == 10)
        #expect(ids.first == Self.id(order.isEmpty ? 1 : 9))
    }

    @Test("a blank name is skipped, two namesakes are two people, a repeated person counts once")
    func whoCounts() throws {
        let people = try Self.people([(1, "Léa"), (2, "   "), (3, "Léa"), (1, "Léa"), (4, "")])
        #expect(people.map(\.id) == [Self.id(1), Self.id(3)])
        #expect(people.map(\.name) == ["Léa", "Léa"])
    }

    @Test("someone whose drawing is not here yet is there by their name, over bare cloth")
    func undrawn() throws {
        let people = try Self.people([(1, "Mara"), (2, "Elio")], undrawn: [2])
        #expect(people.map(\.strokes) == [Self.drawing, nil])
        let band = try #require(PebbleBand.of(people, width: 393, textScale: 1))
        #expect(try Self.cloth(band).marks.map(\.strokes) == [Self.drawing, nil])
        #expect(band.names.map(\.text) == ["Mara", "Elio"])
    }

    @Test("a name of emoji alone needs a drawing to be on the band")
    func emojiAlone() throws {
        let drawn = try Self.people([(1, "Mara"), (2, "🌸")])
        #expect(drawn.map(\.id) == [Self.id(1), Self.id(2)])
        #expect(try Self.people([(1, "Mara"), (2, "🌸")], undrawn: [2]).map(\.id) == [Self.id(1)])
        let band = try #require(PebbleBand.of(drawn, width: 393, textScale: 1))
        let marks = try Self.cloth(band).marks
        #expect(marks.count == 2)
        #expect(band.names.map(\.centre) == marks.prefix(1).map(\.x))
    }

    /// The object already takes U+200B for a blank name, drawing or not.
    @Test("a name that is sewn with no width needs a drawing to be on the band", arguments: [
        ("\u{2060}", [1, 2]), ("\u{200B}", [1])
    ])
    func noWidth(name: String, drawn: [Int]) throws {
        let souls = [(1, "Mara"), (2, name)]
        #expect(try Self.people(souls, undrawn: [2]).map(\.id) == [Self.id(1)])
        #expect(try Self.people(souls).map(\.id) == drawn.map(Self.id))
    }

    @Test("a moment without a pebble has nobody")
    func noPebble() {
        #expect(PebbleBand.people(HeldCardFixtures.f4, glyphs: [:], order: []).isEmpty)
    }

    // MARK: - Where

    private static func persons(_ names: [String]) -> [PebbleBand.Person] {
        names.enumerated().map { .init(id: id($0.offset), name: $0.element, strokes: drawing) }
    }

    private static func band(
        _ names: [String], width: Double = 393, textScale: Double = 1, size: PebbleBand.Size = .approved
    ) throws -> PebbleBand {
        try #require(PebbleBand.of(persons(names), width: width, textScale: textScale, size: size))
    }

    private static func cloth(_ band: PebbleBand) throws -> ClothBand {
        guard case .band(let cloth) = band.piece else {
            Issue.record("not a band")
            throw ClothError.unavailable
        }
        return cloth
    }

    /// Each person's place: their name's measured width, or their drawing and 14 points.
    private static func places(_ band: PebbleBand) throws -> [ClosedRange<Double>] {
        try cloth(band).marks.map { mark in
            let name = band.names.first { $0.centre == mark.x }
            let room = max(mark.side + 14, name.map { ClothLetters.width($0.text, size: $0.size) } ?? 0)
            return (mark.x - room / 2)...(mark.x + room / 2)
        }
    }

    @Test("nobody, or no width yet, is no band")
    func nothing() {
        #expect(PebbleBand.of([], width: 393, textScale: 1) == nil)
        #expect(PebbleBand.of(Self.persons(["Mara"]), width: 0, textScale: 1) == nil)
    }

    @Test("a few people are centred on a band as wide as the screen", arguments: [1, 2, 3])
    func few(count: Int) throws {
        let band = try Self.band((0..<count).map { "P\($0)" })
        let places = try Self.places(band)
        #expect(places.count == count)
        #expect(try Self.cloth(band).width == 393)
        #expect(!band.scrolls)
        let first = try #require(places.first), last = try #require(places.last)
        #expect(abs(first.lowerBound - (393 - last.upperBound)) < 0.001)
    }

    @Test("many people make a band wider than the screen, from its start")
    func many() throws {
        let band = try Self.band((0..<12).map { "P\($0)" })
        #expect(try Self.cloth(band).width > 393)
        #expect(band.scrolls)
        #expect(abs(try #require(Self.places(band).first).lowerBound - 26) < 0.001)
        for (one, next) in zip(try Self.places(band), try Self.places(band).dropFirst()) {
            #expect(next.lowerBound - one.upperBound >= 26 - 0.001)
        }
    }

    @Test("the band's measures", arguments: [
        (PebbleBand.Size.approved, 146.0, 54.0, 76.0, 108.0),
        (PebbleBand.Size.smaller, 118.0, 44.0, 64.0, 86.0)
    ])
    func measures(size: PebbleBand.Size, height: Double, side: Double, centre: Double, strip: Double) throws {
        let band = try Self.band(["Mara", "Elio"], size: size)
        let cloth = try Self.cloth(band)
        #expect(!cloth.ends)
        #expect(cloth.height == height && band.height == height)
        #expect(cloth.centre == centre)
        #expect(cloth.marks.map(\.side) == [side, side])
        #expect(cloth.names == ClothBand.Strip(top: strip, height: 26))
        #expect(band.names.map(\.size) == [16, 16])
        #expect(band.names.map(\.centre) == cloth.marks.map(\.x))
    }

    @Test("a very long name is cut, and more of it shows with larger text")
    func longName() throws {
        let name = "Bartholomé-Maximilien de la Tour"
        for (textScale, size, widest) in [(1.0, 16.0, 120.0), (1.5, 24.0, 180.0)] {
            let sewn = try #require(Self.band([name], textScale: textScale).names.first)
            #expect(sewn.text.hasSuffix("…"))
            let width = ClothLetters.width(sewn.text, size: size)
            #expect(width <= widest && width > widest - 20)
        }
    }

    @Test("larger text grows the names and the band, up to one and a half; smaller changes nothing")
    func textSizes() throws {
        let names = ["Mara", "Elio"]
        let usual = try Self.band(names), large = try Self.band(names, textScale: 1.5)
        #expect(large.names.map(\.size) == [24, 24])
        #expect(try Self.cloth(large).names == ClothBand.Strip(top: 108, height: 39))
        #expect(large.height == 159)
        #expect(try Self.cloth(large).height == 159)
        #expect(try Self.band(names, textScale: 3) == large)
        #expect(try Self.band(names, textScale: 0.8) == usual)
    }

    @Test("past the longest cloth, the last place counts everyone left out", arguments: [1.0, 1.5])
    func longest(textScale: Double) throws {
        let band = try Self.band((0..<60).map { "Person \($0)" }, textScale: textScale)
        let cloth = try Self.cloth(band)
        // Filled: one more person would not have fitted.
        #expect(cloth.width <= 2800 && cloth.width > 2500)
        try #require(cloth.marks.count > 1)
        let shown = cloth.marks.count - 1
        #expect(band.names.count == cloth.marks.count)
        #expect(band.names.last?.text == "+\(60 - shown)")
        #expect(band.names.last?.centre == cloth.marks.last?.x)
        #expect(cloth.marks.map(\.strokes) == Array(repeating: Self.drawing, count: shown) + [nil])
        #expect(band.seen.count == cloth.marks.count)
    }

    @Test("a crowd of a thousand stands as sixty do, and everyone left out is counted")
    func thousand() throws {
        let names = (0..<1000).map { "Person \($0)" }
        let band = try Self.band(names), sixty = try Self.band(Array(names.prefix(60)))
        #expect(try Self.cloth(band) == Self.cloth(sixty))
        #expect(band.seen == sixty.seen)
        #expect(band.names.dropLast() == sixty.names.dropLast())
        let shown = band.names.count - 1
        #expect(band.names.last?.text == "+\(1000 - shown)")
    }

    @Test("what is seen of a person is their name or their drawing, the wider, around their middle")
    func seen() throws {
        let band = try Self.band(["Al", "Maximilienne", "🌸"])
        let marks = try Self.cloth(band).marks
        let long = ClothLetters.width("Maximilienne", size: 16)
        #expect(long > 68)
        let widths = [54, long, 54]
        #expect(band.seen.count == 3)
        for (range, (mark, width)) in zip(band.seen, zip(marks, widths)) {
            #expect(abs(range.lowerBound - (mark.x - width / 2)) < 0.001)
            #expect(abs(range.upperBound - (mark.x + width / 2)) < 0.001)
        }
    }
}
