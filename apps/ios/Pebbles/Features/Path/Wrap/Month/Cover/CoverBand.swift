import Foundation

/// The cover's band of cotton: the month's most present people, embroidered.
struct CoverBand: Equatable {
    /// Soul ids, in the order they are sewn.
    let people: [String]
    let piece: ClothPiece
    /// None for a name with nothing that can be sewn.
    let names: [ClothName]
    let height: Double

    private static let most = 5
    /// The band runs this far past each side of the card.
    private static let overhang = 3.0
    /// What people keep clear of the card's edges.
    private static let inset = 16.0
    private static let gaps = (least: 10.0, most: 38.0)
    /// The room of a person, however short their name.
    private static let room = 46.0
    private static let glyph = (side: 36.0, centre: 31.0)
    private static let stripTop = 51.0
    /// Under the names, down to the band's edge.
    private static let below = 9.0
    /// The names' size at the usual text size: smaller than on a pebble's own band, so that the ring leads.
    static let nameSize = 13.0
    /// The names' size the cover's strip and widest name were drawn against: a pebble's band has since grown
    /// its own, and the cover keeps its height.
    private static let drawnFor = 16.0

    /// Nil when the month has nobody this phone can show, or the card has no width yet. As many people as
    /// have room, the most present first: larger text or longer names leave fewer, rather than cut them.
    static func of(_ cover: MonthCover, lookups: WrapLookups, cardWidth: Double, textScale: Double) -> CoverBand? {
        let size = nameSize * ClothLetters.followed(textScale)
        let inUse = size / drawnFor
        let free = cardWidth - 2 * inset
        guard free > 0 else { return nil }
        let widest = min(ClothLettering.widest * inUse, free)
        let known = cover.soulsByPresence
            .compactMap { id in
                lookups.soulName(id).map { (id: id, name: ClothLetters.sewn($0, size: size, widest: widest)) }
            }
            // A name of emoji alone and no drawing would leave an empty place.
            .filter { !$0.name.isEmpty || lookups.soulGlyph($0.id) != nil }
            .prefix(most)
        var present: [(id: String, name: String)] = []
        var slots: [Double] = []
        for person in known {
            let slot = max(room, ClothLetters.width(person.name, size: size))
            guard slots.reduce(slot, +) + gaps.least * Double(slots.count) <= free + 0.001 else { break }
            present.append(person)
            slots.append(slot)
        }
        guard !present.isEmpty else { return nil }
        let count = Double(present.count)
        let taken = slots.reduce(0, +)
        let gap = present.count > 1 ? min(gaps.most, (free - taken) / (count - 1)) : 0

        let width = cardWidth + 2 * overhang
        var left = (width - taken - gap * (count - 1)) / 2
        var marks: [ClothBand.Mark] = []
        var names: [ClothName] = []
        for (index, person) in present.enumerated() {
            let middle = left + slots[index] / 2
            // A drawing not here yet leaves bare cloth.
            marks.append(.init(x: middle, side: glyph.side, strokes: lookups.soulGlyph(person.id)))
            if !person.name.isEmpty {
                names.append(ClothName(text: person.name, centre: middle, size: size))
            }
            left += slots[index] + gap
        }

        let strip = ClothLettering.strip * inUse
        let height = stripTop + strip + below
        let band = ClothBand(
            width: width, height: height, centre: glyph.centre, ends: true, marks: marks,
            names: .init(top: stripTop, height: strip))
        return CoverBand(people: present.map(\.id), piece: .band(band), names: names, height: height)
    }
}
