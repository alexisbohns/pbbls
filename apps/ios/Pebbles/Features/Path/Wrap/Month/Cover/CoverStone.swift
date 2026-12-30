import CoreGraphics
import Foundation

/// One of the cover's stones: what it is drawn from, and where it lies in the sand's square.
struct CoverStone: Identifiable, Equatable {
    /// As the cover counts, from 0.
    let day: Int
    /// Its place in its day.
    let index: Int
    let inputs: StoneInputs
    let centre: CGPoint
    let size: CGSize
    /// Its moment is here. Until then it is a flat shape: what a picture would be drawn from would change.
    let isLoaded: Bool

    /// What its picture is drawn from. None before its moment is loaded.
    var picture: StoneInputs? { isLoaded ? inputs : nil }

    var id: String { "\(day).\(index)" }

    /// For an id that is not one.
    private static let noId = UUID(uuid: (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))

    /// What the sand is raked for. The stones take the seats in this same order.
    static func pebbles(_ cover: MonthCover) -> [ClothSand.Pebble] {
        cover.days.flatMap { day in
            // The cover counts days from 0, the ring days of the month from 1.
            day.pebbles.map { .init(day: day.day + 1, intensity: size(of: $0)) }
        }
    }

    /// The script knows three sizes, and gives nothing for a month that holds another.
    private static func size(of pebble: CoverPebble) -> Int {
        min(max(pebble.intensity, 1), 3)
    }

    /// The lowest on the sand last, so that it is drawn over its neighbours. None without a seat for each.
    static func of(_ cover: MonthCover, seats: [ClothSeat], lookups: WrapLookups, side: CGFloat) -> [CoverStone] {
        let month = cover.days.flatMap { day in
            day.pebbles.enumerated().map { (day: day.day, index: $0.offset, pebble: $0.element) }
        }
        guard month.count == seats.count else { return [] }
        let scale = side / ClothSand.monthSide
        return zip(month, seats).map { entry, seat in
            // From the cover's intensity, not the moment's: a stone keeps its size when its moment loads.
            let group = ValenceSizeGroup(intensity: size(of: entry.pebble))
            let size = size(longest: seat.width * scale, aspect: PebbleOutlineGeometry.aspectRatio(for: group))
            let moment = lookups.moment(entry.pebble.momentId)
            return CoverStone(
                day: entry.day, index: entry.index,
                inputs: inputs(entry.pebble, moment: moment, lookups: lookups, size: size),
                centre: CGPoint(x: seat.x * scale, y: seat.y * scale), size: size, isLoaded: moment?.pebble != nil)
        }
        .sorted { $0.centre.y < $1.centre.y }
    }

    private static func size(longest: CGFloat, aspect: Double) -> CGSize {
        aspect >= 1
            ? CGSize(width: longest, height: longest / aspect)
            : CGSize(width: longest * aspect, height: longest)
    }

    /// The pebble's own once its moment is loaded; until then what the cover says of it, without a sign.
    private static func inputs(
        _ cover: CoverPebble, moment: MomentSummary?, lookups: WrapLookups, size: CGSize
    ) -> StoneInputs {
        if let moment, let pebble = moment.pebble {
            return StoneInputs(pebble: pebble, families: lookups.families(moment), size: size)
        }
        let positiveness = switch cover.polarity {
        case .lowlight: -1
        case .neutral: 0
        case .highlight: 1
        }
        let valence = Valence.resolved(positiveness: positiveness, intensity: self.size(of: cover))
        // An emotion this phone does not know yet is not the same as none.
        let families = cover.emotionId.map { [lookups.emotion($0)?.categorySlug ?? StoneInputs.unloadedFamily] }
        return StoneInputs(
            pebbleId: UUID(uuidString: cover.momentId) ?? noId, valence: valence, glyph: nil,
            families: families ?? [], size: size)
    }
}
