import Testing
@testable import Pebbles

@Suite("Who is on the cover's band, and where")
struct CoverBandTests {
    private static let drawing = [GlyphStroke(d: "M10 10 L190 190", width: 6)]

    private static func cover(_ souls: [String]) -> MonthCover {
        MonthCover(days: [], soulsInOrder: souls.reversed(), soulsByPresence: souls)
    }

    /// People known by these names, in this order of presence. Each one's id is its place, "0" first.
    private static func band(
        _ names: [String], card: Double = 369, textScale: Double = 1, unknown: Set<String> = [],
        undrawn: Set<String> = []
    ) -> CoverBand? {
        let ids = names.indices.map(String.init)
        let lookups = WrapLookups(
            soulName: { id in unknown.contains(id) ? nil : Int(id).map { names[$0] } },
            soulGlyph: { undrawn.contains($0) ? nil : drawing })
        return CoverBand.of(cover(ids), lookups: lookups, cardWidth: card, textScale: textScale)
    }

    private static func cloth(_ band: CoverBand) throws -> ClothBand {
        guard case .band(let cloth) = band.piece else {
            Issue.record("not a band")
            throw ClothError.unavailable
        }
        return cloth
    }

    /// Each person's left and right edges: their name's measured width, or their 46 points.
    private static func edges(_ band: CoverBand) throws -> [(left: Double, right: Double)] {
        let marks = try cloth(band).marks
        return marks.map { mark in
            let name = band.names.first { $0.centre == mark.x }
            let room = max(46, name.map { ClothLetters.width($0.text, size: $0.size) } ?? 0)
            return (mark.x - room / 2, mark.x + room / 2)
        }
    }

    private static func gaps(_ band: CoverBand) throws -> [Double] {
        let edges = try edges(band)
        return zip(edges, edges.dropFirst()).map { $1.left - $0.right }
    }

    @Test("a month with nobody has no band")
    func nobody() {
        #expect(Self.band([]) == nil)
        #expect(Self.band(["Mara"], unknown: ["0"]) == nil)
    }

    @Test("a card without a width has no band")
    func noWidth() {
        #expect(Self.band(["Mara"], card: 0) == nil)
    }

    @Test("someone with nothing to sew and no drawing gives their place to the next")
    func nothingToShow() throws {
        let band = try #require(Self.band(["Mara", "🌸", "Jules", "Inès"], undrawn: ["1"]))
        #expect(band.people == ["0", "2", "3"])
    }

    @Test("someone without a name here gives their place to the next")
    func skipsTheUnnamed() throws {
        let band = try #require(Self.band(["Mara", "Elio", "Jules"], unknown: ["1"]))
        #expect(band.people == ["0", "2"])
        #expect(band.names.map(\.text) == ["Mara", "Jules"])
    }

    @Test("five people at most, the most present, centred on the card", arguments: [1, 2, 3, 5, 9])
    func fiveAtMost(count: Int) throws {
        let band = try #require(Self.band((0..<count).map { "P\($0)" }))
        let cloth = try Self.cloth(band)
        #expect(band.people == (0..<min(count, 5)).map(String.init))
        #expect(band.names.map(\.text) == (0..<min(count, 5)).map { "P\($0)" })
        let edges = try Self.edges(band)
        let first = try #require(edges.first), last = try #require(edges.last)
        // The band runs 3 points past each side of the card, so both have the same middle.
        #expect(abs(first.left - (cloth.width - last.right)) < 0.001)
    }

    @Test("a drawing is sewn with its name, and one not here yet leaves bare cloth")
    func drawings() throws {
        let band = try #require(Self.band(["Mara", "Elio"], undrawn: ["1"]))
        #expect(try Self.cloth(band).marks.map(\.strokes) == [Self.drawing, nil])
        #expect(band.names.map(\.text) == ["Mara", "Elio"])
    }

    @Test("the cover's band is low, so that the ring leads")
    func measures() throws {
        let band = try #require(Self.band(["Mara", "Elio", "Jules"]))
        let cloth = try Self.cloth(band)
        #expect(cloth.width == 375)
        #expect(cloth.height == band.height && (80...82).contains(band.height))
        #expect(cloth.ends)
        #expect(cloth.marks.map(\.side) == [36, 36, 36])
        #expect(band.names.map(\.centre) == cloth.marks.map(\.x))
        #expect(band.names.map(\.size) == [13, 13, 13])
        #expect(cloth.marks.map(\.stitch) == [.back, .back, .back])
        // As low as it was before names were sewn: its strip and its foot have not moved.
        #expect(cloth.height == 81.125 && cloth.names == ClothBand.Strip(top: 51, height: 21.125))
        for gap in try Self.gaps(band) { #expect(abs(gap - 38) < 0.001) }
    }

    @Test("long names leave fewer people, whole, rather than five cut")
    func fewerWhenLong() throws {
        let names = ["Maximilienne", "Grand-Maman", "Jean-Baptiste", "Bartholomé", "Alexandre"]
        let band = try #require(Self.band(names))
        #expect(band.people.count == 4)
        #expect(band.names.map(\.text) == Array(names.prefix(4)))
        #expect(try #require(Self.band(["Mara", "Elio", "Jules", "Inès", "Zoé"])).people.count == 5)
    }

    /// A sewn name is wider than the font's was: the row closes up rather than lose its last person.
    @Test("five everyday names all keep their place on a card of 361")
    func fiveEverydayNames() throws {
        let names = ["Grand-Maman", "Alexandre", "Camille", "Benjamin", "Clémentine"]
        let band = try #require(Self.band(names, card: 361))
        #expect(band.names.map(\.text) == names)
        for gap in try Self.gaps(band) { #expect(gap >= 6 - 0.001) }
    }

    @Test("whatever the names and the text, people keep apart and inside the card", arguments: [
        ["Marie-Antoinette de la Bartholomé", "Maximilienne de la Grand-Fontaine",
         "Jean-Baptiste de la Rochefoucauld"],
        ["👨‍👩‍👧 Ana", "محمد", "Marie-Antoinette de la Bartholomé", "Mara", "Elio"],
        ["👨‍👩‍👧 Ana Marie-Antoinette Bartholomé", "محمد عبد الرحمن بن عبد العزيز آل سعود", "Joséphine 🌸"]
    ], [369.0, 351.0, 288.0])
    func longNames(names: [String], card: Double) throws {
        for textScale in [1.0, 1.5] {
            let band = try #require(Self.band(names, card: card, textScale: textScale))
            let cloth = try Self.cloth(band)
            #expect(band.names.count == band.people.count)
            for gap in try Self.gaps(band) { #expect(gap >= 6 - 0.001) }
            let edges = try Self.edges(band)
            let first = try #require(edges.first), last = try #require(edges.last)
            // 16 inside the card, which starts 3 inside the band.
            #expect(first.left >= 3 + 16 - 0.001)
            #expect(last.right <= cloth.width - 3 - 16 + 0.001)
        }
    }

    @Test("only a very long name is cut, and more of it shows with larger text")
    func cutsAVeryLongName() throws {
        let name = "Marie-Antoinette de la Bartholomé"
        let plain = try #require(Self.band([name])?.names.first)
        let large = try #require(Self.band([name], textScale: 1.5)?.names.first)
        #expect(plain.text.hasSuffix("…"))
        #expect(ClothLetters.width(plain.text, size: 13) <= 97.5)
        #expect(ClothLetters.width(large.text, size: 19.5) <= 146.25)
    }

    @Test("a name of emoji alone is not written, and its person keeps their place")
    func emojiAlone() throws {
        let band = try #require(Self.band(["Mara", "🌸", "Jules"]))
        let marks = try Self.cloth(band).marks
        #expect(band.people == ["0", "1", "2"])
        #expect(marks.count == 3)
        #expect(band.names.map(\.centre) == [marks[0].x, marks[2].x])
    }

    @Test("larger text grows the names and the band, up to one and a half; smaller changes nothing")
    func textSizes() throws {
        let names = ["Mara", "Elio", "Jules"]
        let usual = try #require(Self.band(names)), large = try #require(Self.band(names, textScale: 1.5))
        #expect(large.names.map(\.size) == [19.5, 19.5, 19.5])
        #expect(large.height > usual.height && large.height < 95)
        #expect(Self.band(names, textScale: 3) == large)
        #expect(Self.band(names, textScale: 0.8) == usual)
    }
}
