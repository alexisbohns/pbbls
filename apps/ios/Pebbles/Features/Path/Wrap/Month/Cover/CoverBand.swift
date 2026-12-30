import Foundation

/// The cover's band of cotton: the month's three most present people, embroidered.
struct CoverBand: Equatable {
    /// Soul ids, in the order they are sewn.
    let people: [String]
    let piece: ClothPiece
    /// None off the cloth, and none for a name with nothing that can be sewn.
    let names: [ClothName]
    let height: Double

    private static let most = 3
    /// The band runs this far past each side of the card.
    private static let overhang = 3.0
    /// What people keep clear of the card's edges.
    private static let inset = 16.0
    private static let gaps = (least: 14.0, most: 38.0)
    /// The room of a person, however short their name.
    private static let room = 66.0
    private static let glyph = (side: 52.0, centre: 43.0)
    private static let stripTop = 73.0
    /// With a strip of the usual height; a taller one makes the band as much taller.
    private static let usualHeight = 112.0
    /// How far the text size is followed.
    private static let textScales = 1.0...1.5

    /// Nil when the month has nobody this phone can show, or the card has no width yet. Without
    /// `namesOnCloth` the names are the page's to write, and the cloth holds the drawings alone.
    static func of(_ cover: MonthCover, lookups: WrapLookups, cardWidth: Double, textScale: Double,
                   namesOnCloth: Bool) -> CoverBand? {
        let present = cover.soulsByPresence
            .compactMap { id in lookups.soulName(id).map { (id: id, name: $0) } }
            // On the cloth, a name of emoji alone and no drawing would leave an empty place.
            .filter { person in
                !namesOnCloth || lookups.soulGlyph(person.id) != nil
                    || !ClothLetters.sewn(person.name, size: ClothLettering.size, widest: .infinity).isEmpty
            }
            .prefix(most)
        guard cardWidth > 0, !present.isEmpty else { return nil }

        let scale = min(max(textScale, textScales.lowerBound), textScales.upperBound)
        let size = ClothLettering.size * scale
        let count = Double(present.count)
        // Names share the card: none so wide that the gaps would fall under their least.
        let widest = min(ClothLettering.widest * scale,
                         (cardWidth - 2 * inset - gaps.least * (count - 1)) / count)
        let sewn = present.map { namesOnCloth ? ClothLetters.sewn($0.name, size: size, widest: widest) : "" }
        let slots = sewn.map { max(room, ClothLetters.width($0, size: size)) }
        let taken = slots.reduce(0, +)
        let gap = present.count > 1 ? min(gaps.most, (cardWidth - 2 * inset - taken) / (count - 1)) : 0

        let width = cardWidth + 2 * overhang
        var left = (width - taken - gap * (count - 1)) / 2
        var marks: [ClothBand.Mark] = []
        var names: [ClothName] = []
        for (index, person) in present.enumerated() {
            let middle = left + slots[index] / 2
            // A drawing not here yet leaves bare cloth.
            marks.append(.init(x: middle, side: glyph.side, strokes: lookups.soulGlyph(person.id)))
            if !sewn[index].isEmpty {
                names.append(ClothName(text: sewn[index], centre: middle, size: size))
            }
            left += slots[index] + gap
        }

        let strip = ClothLettering.strip * scale
        let height = usualHeight - ClothLettering.strip + (namesOnCloth ? strip : 0)
        let band = ClothBand(
            width: width, height: height, centre: glyph.centre, ends: true, marks: marks,
            names: namesOnCloth ? .init(top: stripTop, height: strip) : nil)
        return CoverBand(people: present.map(\.id), piece: .band(band), names: names, height: height)
    }
}
