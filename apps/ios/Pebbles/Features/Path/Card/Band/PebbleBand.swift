import Foundation

/// The band of cotton under an opened pebble's object: who the object names, embroidered.
struct PebbleBand: Equatable {
    struct Person: Equatable {
        let id: String
        let name: String
        /// Nil until this phone has their drawing: their name is then sewn under bare cloth.
        let strokes: [GlyphStroke]?
        /// How their drawing is sewn: everyone starts in back stitch.
        var stitch: ClothBand.Stitch = .back
    }

    let piece: ClothPiece
    let names: [ClothName]
    /// Each person's name or drawing, the wider, from the band's left: where the scroll stops.
    let seen: [ClosedRange<Double>]
    let height: Double
    let scrolls: Bool

    /// How much of the band passes behind the object's foot.
    static let overlap = 24.0
    /// The band at the usual text size.
    private static let usual = 150.0
    /// A drawing's width, and the height of its middle: 36 points of bare cloth lie between it and the object.
    private static let side = 48.0
    private static let centre = 84.0
    /// Where the names' strip starts, from the band's top: their line is then 132 down.
    private static let strip = 114.0
    private static let gap = 26.0
    private static let end = 26.0
    /// The longest cloth that was measured in memory.
    private static let longest = 2800.0

    /// A name as it is sewn, how wide that is, and the drawing above it.
    private struct Place {
        let text: String
        let width: Double
        let strokes: [GlyphStroke]?
        let stitch: ClothBand.Stitch
    }

    /// The people the pebble's object names, in its order, without those there is nothing to show of.
    static func people(_ detail: MomentDetail, glyphs: [String: [GlyphStroke]], order: [String]) -> [Person] {
        let snapshot = MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil)
        let (line, names) = ObjectPeople.line(
            for: snapshot, soulNames: [:], order: order, locale: SpineStrings.appLocale, namedInFull: .max)
        return line.named.compactMap { id in
            let person = Person(id: id, name: names[id] ?? "", strokes: glyphs[id])
            // A name of emoji alone, or of signs with no width, and no drawing would leave an empty place.
            let shows = person.strokes != nil || ClothLetters.width(
                ClothLetters.sewn(person.name, size: ClothLettering.size), size: ClothLettering.size) > 0
            return shows ? person : nil
        }
    }

    /// The band's height at a text size, known before there is a width to work the rest out. Only the names'
    /// strip grows with the text, and the band with it.
    static func height(textScale: Double) -> Double {
        usual + ClothLettering.strip * (ClothLetters.followed(textScale) - 1)
    }

    /// Nil when nobody is there, or the screen has no width yet. A cloth that would be too long keeps those
    /// who fit, and its last place counts the others.
    static func of(_ people: [Person], width: Double, textScale: Double) -> PebbleBand? {
        guard !people.isEmpty, width > 0 else { return nil }
        let scale = ClothLetters.followed(textScale)
        let points = ClothLettering.size * scale
        func place(_ name: String, _ strokes: [GlyphStroke]?, _ stitch: ClothBand.Stitch = .back) -> Place {
            let text = ClothLetters.sewn(name, size: points, widest: ClothLettering.widest * scale)
            return Place(text: text, width: ClothLetters.width(text, size: points), strokes: strokes, stitch: stitch)
        }
        // A person takes their drawing's room at least: one more than could ever fit is all that is measured.
        let room = max(longest, width) - 2 * end + gap
        let most = Int(room / (side + ClothRow.besideDrawing + gap)) + 1
        let everyone = people.prefix(most).map { place($0.name, $0.strokes, $0.stitch) }

        var kept = everyone.count
        var places = everyone
        var row: ClothRow
        while true {
            row = ClothRow.of(
                widths: places.map(\.width), side: side, gap: gap, end: end, viewport: width)
            guard row.width > max(longest, width), kept > 0 else { break }
            kept -= 1
            places = everyone.prefix(kept) + [place("+\(people.count - kept)", nil)]
        }

        let placed = Array(zip(places, row.centres))
        let height = height(textScale: textScale)
        let band = ClothBand(
            width: row.width, height: height, centre: centre, ends: false,
            marks: placed.map { place, middle in
                .init(x: middle, side: side, stitch: place.stitch, strokes: place.strokes)
            },
            names: .init(top: strip, height: ClothLettering.strip * scale))
        return PebbleBand(
            piece: .band(band),
            // None for a name with nothing that can be sewn.
            names: placed.compactMap { place, centre in
                place.text.isEmpty ? nil : ClothName(text: place.text, centre: centre, size: points)
            },
            seen: placed.map { place, centre in
                let half = max(place.width, side) / 2
                return (centre - half)...(centre + half)
            },
            height: height, scrolls: row.scrolls)
    }
}
