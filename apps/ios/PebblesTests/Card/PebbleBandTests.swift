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

    private static func band(_ names: [String], width: Double = 393, textScale: Double = 1) throws -> PebbleBand {
        try #require(PebbleBand.of(persons(names), width: width, textScale: textScale))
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

    @Test("the band's measures")
    func measures() throws {
        let band = try Self.band(["Mara", "Elio"])
        let cloth = try Self.cloth(band)
        #expect(!cloth.ends)
        #expect(cloth.height == 150 && band.height == 150)
        #expect(cloth.centre == 84)
        #expect(cloth.marks.map(\.side) == [48, 48])
        // The names' line is 132 from the band's top.
        #expect(cloth.names == ClothBand.Strip(top: 114, height: 26))
        #expect(band.names.map(\.size) == [17, 17])
        #expect(band.names.map(\.centre) == cloth.marks.map(\.x))
    }

    /// The object's foot covers the band's first 24 points, and no drawing comes near its shadow.
    @Test("a drawing stands 36 points clear under the object")
    func clearOfTheObject() throws {
        let cloth = try Self.cloth(try Self.band(["Mara"]))
        let mark = try #require(cloth.marks.first)
        #expect(PebbleBand.overlap == 24)
        #expect(cloth.centre - mark.side / 2 - PebbleBand.overlap == 36)
    }

    @Test("each person is sewn in their own stitch, back stitch when nothing says otherwise")
    func stitches() throws {
        var people = Self.persons(["Mara", "Elio", "Jules"])
        people[1].stitch = .stem
        people[2].stitch = .satin
        let band = try #require(PebbleBand.of(people, width: 393, textScale: 1))
        #expect(try Self.cloth(band).marks.map(\.stitch) == [.back, .stem, .satin])
    }

    @Test("a name is as wide as its thread, and an emoji never keeps it from being sewn")
    func threadWidths() throws {
        let band = try Self.band(["Maximilienne 🌸", "李娜 et Maximilienne"])
        #expect(band.names.first?.text == "Maximilienne")
        let sewn = try #require(ClothAlphabet.width("Maximilienne", size: 17))
        let seen = try #require(band.seen.first)
        #expect(abs(seen.upperBound - seen.lowerBound - sewn) < 0.001)
        // A name the alphabet lacks is measured with the font, and cut by the same widths.
        let other = try #require(band.names.last)
        #expect(ClothAlphabet.width(other.text, size: 17) == nil)
        #expect(ClothLetters.width(other.text, size: 17) <= 120)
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
        let long = ClothLetters.width("Maximilienne", size: 17)
        #expect(long > 62)
        let widths = [48, long, 48]
        #expect(band.seen.count == 3)
        for (range, (mark, width)) in zip(band.seen, zip(marks, widths)) {
            #expect(abs(range.lowerBound - (mark.x - width / 2)) < 0.001)
            #expect(abs(range.upperBound - (mark.x + width / 2)) < 0.001)
        }
    }
}
