import CoreGraphics
import SwiftUI

/// One of the cover's stones: what it is drawn from, and where it lies in the sand's square.
struct CoverStone: Identifiable, Equatable {
    /// As the cover counts, from 0.
    let day: Int
    /// Its place in its day.
    let index: Int
    /// Its place in the month, as `pebbles` lists it.
    let rank: Int
    let inputs: StoneInputs
    let centre: CGPoint
    let size: CGSize

    var id: String { "\(day).\(index)" }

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

    /// The lowest on the sand last, so that it is drawn over its neighbours. A stone comes with its moment:
    /// until then its furrows are empty. None without a seat for each.
    static func of(_ cover: MonthCover, seats: [ClothSeat], lookups: WrapLookups, side: CGFloat) -> [CoverStone] {
        let month = cover.days.flatMap { day in
            day.pebbles.enumerated().map { (day: day.day, index: $0.offset, pebble: $0.element) }
        }
        guard month.count == seats.count else { return [] }
        let scale = side / ClothSand.monthSide
        return zip(month, seats).enumerated().compactMap { rank, pair in
            let (entry, seat) = pair
            guard let moment = lookups.stoneMoment(entry.pebble.momentId),
                  let pebble = moment.pebble else { return nil }
            // From the cover's intensity, not the moment's: the furrows are raked for it.
            let group = ValenceSizeGroup(intensity: size(of: entry.pebble))
            let size = size(longest: seat.width * scale, aspect: PebbleOutlineGeometry.aspectRatio(for: group))
            return CoverStone(
                day: entry.day, index: entry.index, rank: rank,
                inputs: StoneInputs(pebble: pebble, families: lookups.families(moment), size: size),
                centre: CGPoint(x: seat.x * scale, y: seat.y * scale), size: size)
        }
        .sorted { $0.centre.y < $1.centre.y }
    }

    /// What the cover's intro needs of every stone of the month, in `pebbles`' order.
    static func beats(_ cover: MonthCover, seats: [ClothSeat], lookups: WrapLookups) -> [IntroCoverStone] {
        let month = cover.days.flatMap { day in day.pebbles.map { (day: day.day + 1, pebble: $0) } }
        guard month.count == seats.count else { return [] }
        return zip(month, seats).map { entry, seat in
            IntroCoverStone(turn: CoverSweep.turn(day: entry.day, seat: seat), intensity: size(of: entry.pebble),
                            isSeen: lookups.stoneMoment(entry.pebble.momentId)?.pebble != nil)
        }
    }

    /// Where each stone of the month sits on the ring's turn, in `pebbles`' order.
    static func turns(_ cover: MonthCover, seats: [ClothSeat]) -> [Double] {
        zip(pebbles(cover), seats).map { CoverSweep.turn(day: $0.day, seat: $1) }
    }

    /// By day, then by place in the day: the order they are drawn in.
    static func jobs(_ stones: [CoverStone], displayScale: CGFloat, colorScheme: ColorScheme) -> [StoneJob] {
        stones.sorted { $0.rank < $1.rank }
            .map { StoneJob(inputs: $0.inputs, displayScale: displayScale, colorScheme: colorScheme) }
    }

    private static func size(longest: CGFloat, aspect: Double) -> CGSize {
        aspect >= 1
            ? CGSize(width: longest, height: longest / aspect)
            : CGSize(width: longest * aspect, height: longest)
    }
}
