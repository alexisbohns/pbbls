import Testing
@testable import Pebbles

@Suite("Who is on the cover's band, and where")
struct CoverBandTests {
    private static let drawing = [GlyphStroke(d: "M10 10 L190 190", width: 6)]

    private static func cover(_ souls: [String]) -> MonthCover {
        MonthCover(days: [], soulsInOrder: souls.reversed(), soulsByPresence: souls, inks: [], papers: [])
    }

    /// People known by these names, in this order of presence. Each one's id is its place, "0" first.
    private static func band(
        _ names: [String], card: Double = 369, textScale: Double = 1, onCloth: Bool = true,
        unknown: Set<String> = [], undrawn: Set<String> = []
    ) -> CoverBand? {
        let ids = names.indices.map(String.init)
        let lookups = WrapLookups(
            soulName: { id in unknown.contains(id) ? nil : Int(id).map { names[$0] } },
            soulGlyph: { undrawn.contains($0) ? nil : drawing })
        return CoverBand.of(cover(ids), lookups: lookups, cardWidth: card, textScale: textScale,
                            namesOnCloth: onCloth)
    }

    private static func cloth(_ band: CoverBand) throws -> ClothBand {
        guard case .band(let cloth) = band.piece else {
            Issue.record("not a band")
            throw ClothError.unavailable
        }
        return cloth
    }

    /// Each person's left and right edges: their name's measured width, or their 66 points.
    private static func edges(_ band: CoverBand) throws -> [(left: Double, right: Double)] {
        let marks = try cloth(band).marks
        return marks.map { mark in
            let name = band.names.first { $0.centre == mark.x }
            let room = max(66, name.map { ClothLetters.width($0.text, size: $0.size) } ?? 0)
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

    @Test("someone with nothing to sew and no drawing gives their place to the next, on the cloth only")
    func nothingToShow() throws {
        let names = ["Mara", "🌸", "Jules", "Inès"]
        let sewn = try #require(Self.band(names, undrawn: ["1"]))
        #expect(sewn.people == ["0", "2", "3"])
        // Off the cloth their name is written below, emoji and all.
        let off = try #require(Self.band(names, onCloth: false, undrawn: ["1"]))
        #expect(off.people == ["0", "1", "2"])
    }

    @Test("under the band a hyphenated name does not break")
    func hyphen() {
        #expect(MonthCoverCard.unbroken("Grand-Maman") == "Grand\u{2011}Maman")
    }

    @Test("three people at most, the most present, centred on the card", arguments: [1, 2, 3, 9])
    func threeAtMost(count: Int) throws {
        let band = try #require(Self.band((0..<count).map { "P\($0)" }))
        let cloth = try Self.cloth(band)
        #expect(band.people == Array(["0", "1", "2"].prefix(count)))
        #expect(cloth.marks.count == min(count, 3))
        #expect(band.names.map(\.text) == Array(["P0", "P1", "P2"].prefix(count)))
        let edges = try Self.edges(band)
        let first = try #require(edges.first), last = try #require(edges.last)
        // The band runs 3 points past each side of the card, so both have the same middle.
        #expect(abs(first.left - (cloth.width - last.right)) < 0.001)
    }

    @Test("someone without a name here gives their place to the next")
    func skipsTheUnnamed() throws {
        let band = try #require(Self.band(["Mara", "Elio", "Jules", "Inès"], unknown: ["1"]))
        #expect(band.people == ["0", "2", "3"])
        #expect(band.names.map(\.text) == ["Mara", "Jules", "Inès"])
    }

    @Test("a drawing is sewn with its name, and one not here yet leaves bare cloth")
    func drawings() throws {
        let band = try #require(Self.band(["Mara", "Elio"], undrawn: ["1"]))
        let marks = try Self.cloth(band).marks
        #expect(marks.map(\.strokes) == [Self.drawing, nil])
        #expect(band.names.map(\.text) == ["Mara", "Elio"])
    }

    @Test("the cover's band")
    func measures() throws {
        let band = try #require(Self.band(["Mara", "Elio", "Jules"]))
        let cloth = try Self.cloth(band)
        #expect(cloth.width == 375)
        #expect(cloth.height == 112 && band.height == 112)
        #expect(cloth.centre == 43)
        #expect(cloth.ends)
        #expect(cloth.marks.map(\.side) == [52, 52, 52])
        #expect(cloth.names == ClothBand.Strip(top: 73, height: 26))
        #expect(band.names.map(\.centre) == cloth.marks.map(\.x))
        #expect(band.names.map(\.size) == [16, 16, 16])
    }

    @Test("short names stand 38 apart")
    func wideGaps() throws {
        let band = try #require(Self.band(["Mara", "Elio", "Jules"]))
        for gap in try Self.gaps(band) { #expect(abs(gap - 38) < 0.001) }
    }

    @Test("longer names close the gaps, never under 14")
    func closingGaps() throws {
        let names = ["Maximilienne", "Grand-Maman", "Jean-Baptiste"]
        let band = try #require(Self.band(names))
        #expect(band.names.map(\.text) == names)
        for gap in try Self.gaps(band) { #expect(gap < 38 && gap >= 14 - 0.001) }
        let edges = try Self.edges(band)
        let first = try #require(edges.first), last = try #require(edges.last)
        // 16 inside the card, which starts 3 inside the band.
        #expect(abs(first.left - 19) < 0.001)
        #expect(abs(last.right - (375 - 19)) < 0.001)
    }

    @Test("three ordinary names are whole, and still have their 38")
    func ordinaryNames() throws {
        let names = ["Alexandre", "Bartholomé", "Grand-Maman"]
        let band = try #require(Self.band(names))
        #expect(band.names.map(\.text) == names)
        for gap in try Self.gaps(band) { #expect(abs(gap - 38) < 0.001) }
    }

    @Test("very long names are shortened and stay on the cloth", arguments: [
        ["Marie-Antoinette de la Bartholomé", "Maximilienne de la Grand-Fontaine",
         "Jean-Baptiste de la Rochefoucauld"],
        ["👨‍👩‍👧 Ana", "محمد", "Marie-Antoinette de la Bartholomé"],
        ["👨‍👩‍👧 Ana Marie-Antoinette Bartholomé", "محمد عبد الرحمن بن عبد العزيز آل سعود", "Grand-Maman Joséphine 🌸"]
    ], [369.0, 351.0])
    func longNames(names: [String], card: Double) throws {
        for textScale in [1.0, 1.5] {
            let band = try #require(Self.band(names, card: card, textScale: textScale))
            let cloth = try Self.cloth(band)
            #expect(band.names.count == 3)
            #expect(band.names.allSatisfy { !$0.text.isEmpty && !$0.text.contains("👨") && !$0.text.contains("🌸") })
            for gap in try Self.gaps(band) { #expect(gap >= 14 - 0.001) }
            let edges = try Self.edges(band)
            let first = try #require(edges.first), last = try #require(edges.last)
            // 16 inside the card, which starts 3 inside the band.
            #expect(first.left >= 3 + 16 - 0.001)
            #expect(last.right <= cloth.width - 3 - 16 + 0.001)
        }
    }

    @Test("a name of 200 points is cut")
    func cutsALongName() throws {
        let name = "Marie-Antoinette de la Bartholomé"
        #expect(ClothLetters.width(name, size: 16) >= 200)
        let band = try #require(Self.band([name, name, name]))
        #expect(band.names.allSatisfy { $0.text.hasSuffix("…") })
    }

    @Test("one person's name is 120 wide at most, more with larger text")
    func widestAlone() throws {
        let name = "Marie-Antoinette de la Bartholomé"
        let plain = try #require(Self.band([name])?.names.first)
        let large = try #require(Self.band([name], textScale: 1.5)?.names.first)
        #expect(plain.text == ClothLetters.sewn(name, size: 16, widest: 120))
        #expect(large.text == ClothLetters.sewn(name, size: 24, widest: 180))
    }

    @Test("a name of emoji alone is not written, and its person keeps their place")
    func emojiAlone() throws {
        let band = try #require(Self.band(["Mara", "🌸", "Jules"]))
        let marks = try Self.cloth(band).marks
        #expect(band.people == ["0", "1", "2"])
        #expect(marks.count == 3)
        #expect(band.names.map(\.text) == ["Mara", "Jules"])
        #expect(band.names.map(\.centre) == [marks[0].x, marks[2].x])
        for gap in try Self.gaps(band) { #expect(abs(gap - 38) < 0.001) }
    }

    @Test("larger text grows the names, the strip and the band, up to one and a half", arguments: [1.5, 3.0])
    func largerText(textScale: Double) throws {
        let band = try #require(Self.band(["Mara", "Elio", "Jules"], textScale: textScale))
        #expect(band.names.map(\.size) == [24, 24, 24])
        #expect(try Self.cloth(band).names == ClothBand.Strip(top: 73, height: 39))
        #expect(try Self.cloth(band).height == 125 && band.height == 125)
    }

    @Test("smaller text is sewn at the usual size")
    func smallerText() throws {
        let band = try #require(Self.band(["Mara"], textScale: 0.8))
        #expect(band.names.map(\.size) == [16])
        #expect(band.height == 112)
    }

    @Test("names kept off the cloth leave no strip")
    func offCloth() throws {
        let band = try #require(Self.band(["Alexandre", "Bartholomé", "Grand-Maman"], onCloth: false))
        #expect(band.names.isEmpty)
        #expect(try Self.cloth(band).names == nil)
        #expect(try Self.cloth(band).height == 86 && band.height == 86)
        for gap in try Self.gaps(band) { #expect(abs(gap - 38) < 0.001) }
    }
}
