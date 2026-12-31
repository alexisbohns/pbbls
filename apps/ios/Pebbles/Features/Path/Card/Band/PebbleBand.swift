import Foundation

/// The band of cotton under an opened pebble's object: who the object names, embroidered.
struct PebbleBand: Equatable {
    struct Person: Equatable {
        let id: String
        let name: String
        /// Nil until this phone has their drawing: their name is then sewn under bare cloth.
        let strokes: [GlyphStroke]?
    }

    struct Size: Equatable {
        let height: Double
        /// A drawing's width, and the height of its middle.
        let side, centre: Double
        /// Where the names' strip starts, from the band's top.
        let strip: Double

        static let approved = Size(height: 146, side: 54, centre: 76, strip: 108)
        /// A trial for the lab, to choose on the phone: it goes once the page takes a size.
        static let smaller = Size(height: 118, side: 44, centre: 64, strip: 86)
    }

    let piece: ClothPiece
    let names: [ClothName]
    /// Each person's name or drawing, the wider, from the band's left: where the scroll stops.
    let seen: [ClosedRange<Double>]
    let height: Double
    let scrolls: Bool

    /// How much of the band passes behind the object's foot.
    static let overlap = 34.0
    private static let gap = 26.0
    private static let end = 26.0
    /// The longest cloth that was measured in memory.
    private static let longest = 2800.0

    /// A name as it is sewn, how wide that is, and the drawing above it.
    private struct Place {
        let text: String
        let width: Double
        let strokes: [GlyphStroke]?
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
    static func height(textScale: Double, size: Size = .approved) -> Double {
        size.height + ClothLettering.strip * (ClothLetters.followed(textScale) - 1)
    }

    /// Nil when nobody is there, or the screen has no width yet. A cloth that would be too long keeps those
    /// who fit, and its last place counts the others.
    static func of(_ people: [Person], width: Double, textScale: Double, size: Size = .approved) -> PebbleBand? {
        guard !people.isEmpty, width > 0 else { return nil }
        let scale = ClothLetters.followed(textScale)
        let points = ClothLettering.size * scale
        func place(_ name: String, _ strokes: [GlyphStroke]?) -> Place {
            let text = ClothLetters.sewn(name, size: points, widest: ClothLettering.widest * scale)
            return Place(text: text, width: ClothLetters.width(text, size: points), strokes: strokes)
        }
        // A person takes their drawing's room at least: one more than could ever fit is all that is measured.
        let room = max(longest, width) - 2 * end + gap
        let most = Int(room / (size.side + ClothRow.besideDrawing + gap)) + 1
        let everyone = people.prefix(most).map { place($0.name, $0.strokes) }

        var kept = everyone.count
        var places = everyone
        var row: ClothRow
        while true {
            row = ClothRow.of(
                widths: places.map(\.width), side: size.side, gap: gap, end: end, viewport: width)
            guard row.width > max(longest, width), kept > 0 else { break }
            kept -= 1
            places = everyone.prefix(kept) + [place("+\(people.count - kept)", nil)]
        }

        let placed = Array(zip(places, row.centres))
        let strip = ClothLettering.strip * scale
        let height = height(textScale: textScale, size: size)
        let band = ClothBand(
            width: row.width, height: height, centre: size.centre, ends: false,
            marks: placed.map { place, centre in .init(x: centre, side: size.side, strokes: place.strokes) },
            names: .init(top: size.strip, height: strip))
        return PebbleBand(
            piece: .band(band),
            // None for a name with nothing that can be sewn.
            names: placed.compactMap { place, centre in
                place.text.isEmpty ? nil : ClothName(text: place.text, centre: centre, size: points)
            },
            seen: placed.map { place, centre in
                let half = max(place.width, size.side) / 2
                return (centre - half)...(centre + half)
            },
            height: height, scrolls: row.scrolls)
    }
}
