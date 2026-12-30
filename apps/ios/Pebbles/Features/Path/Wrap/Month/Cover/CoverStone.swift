import CoreGraphics
import Foundation

/// One of the cover's stones: what it is drawn from, and where it lies in the sand's square.
struct CoverStone: Identifiable, Equatable {
    let day: Int
    /// Its place in its day.
    let index: Int
    let inputs: StoneInputs
    let centre: CGPoint
    let size: CGSize

    var id: String { "\(day).\(index)" }

    /// The sand's square in the script's seats.
    private static let seatSquare: CGFloat = 361
    /// For an id that is not one: the same at every look, so that its picture is not drawn again and again.
    private static let noId = UUID(uuid: (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))

    /// What the sand is raked for. The stones take the seats in this same order.
    static func pebbles(_ cover: MonthCover) -> [ClothSand.Pebble] {
        cover.days.flatMap { day in
            // The cover counts days from 0, the ring days of the month from 1.
            day.pebbles.map { .init(day: day.day + 1, intensity: $0.intensity) }
        }
    }

    /// The lowest on the sand last, so that it is drawn over its neighbours. None without a seat for each.
    static func of(_ cover: MonthCover, seats: [ClothSeat], lookups: WrapLookups, side: CGFloat) -> [CoverStone] {
        let month = cover.days.flatMap { day in
            day.pebbles.enumerated().map { (day: day.day, index: $0.offset, pebble: $0.element) }
        }
        guard month.count == seats.count else { return [] }
        let scale = side / seatSquare
        return zip(month, seats).map { entry, seat in
            // From the cover's intensity, not the moment's: a stone keeps its size when its moment loads.
            let group = ValenceSizeGroup(intensity: entry.pebble.intensity)
            let size = size(longest: seat.width * scale, aspect: PebbleOutlineGeometry.aspectRatio(for: group))
            return CoverStone(
                day: entry.day, index: entry.index, inputs: inputs(entry.pebble, lookups: lookups, size: size),
                centre: CGPoint(x: seat.x * scale, y: seat.y * scale), size: size)
        }
        .sorted { $0.centre.y < $1.centre.y }
    }

    private static func size(longest: CGFloat, aspect: Double) -> CGSize {
        aspect >= 1
            ? CGSize(width: longest, height: longest / aspect)
            : CGSize(width: longest * aspect, height: longest)
    }

    /// The pebble's own once its moment is loaded; until then what the cover says of it, without a sign.
    private static func inputs(_ cover: CoverPebble, lookups: WrapLookups, size: CGSize) -> StoneInputs {
        if let moment = lookups.moment(cover.momentId), let pebble = moment.pebble {
            return StoneInputs(pebble: pebble, families: lookups.families(moment), size: size)
        }
        let positiveness = switch cover.polarity {
        case .lowlight: -1
        case .neutral: 0
        case .highlight: 1
        }
        let valence = Valence.resolved(positiveness: positiveness, intensity: cover.intensity)
        // An emotion this phone does not know yet is not the same as none.
        let families = cover.emotionId.map { [lookups.emotion($0)?.categorySlug ?? StoneInputs.unloadedFamily] }
        return StoneInputs(
            pebbleId: UUID(uuidString: cover.momentId) ?? noId, valence: valence, glyph: nil,
            families: families ?? [], size: size)
    }
}
