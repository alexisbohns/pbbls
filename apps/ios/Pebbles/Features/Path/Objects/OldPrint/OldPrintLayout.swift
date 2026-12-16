import CoreGraphics
import Foundation

/// The old print's measures (#1751, board g6), in units of the print's width
/// (`u = width / 100`): a white border 3.2u round a black frame (1.5u on three
/// sides, 4.4u at its foot, where the film edge is printed), the photo 90.6u
/// wide inside it, and a 17u margin under the frame. The print's height is
/// therefore `26.1u + 90.6u / r`.
enum OldPrintLayout {
    /// The white paper round the frame, left, right and top.
    static let border: CGFloat = 3.2
    /// The black frame's sides and top.
    static let frame: CGFloat = 1.5
    /// The frame's foot, which carries the edge markings.
    static let foot: CGFloat = 4.4
    static let photo: CGFloat = 100 - 2 * (border + frame)
    static let margin: CGFloat = 17

    /// The paper's corners, the frame's and the photo's.
    static let paperCorner: CGFloat = 0.35
    static let frameCorner: CGFloat = 0.6
    static let photoCorner: CGFloat = 0.7

    /// The edge markings: their size, and their inset from the frame's sides.
    static let edge: CGFloat = 2.4
    static let edgeInset: CGFloat = 2.6

    /// The margin's text and stamp, centred in it: their inset at the sides, and the gap between them.
    static let textSide: CGFloat = 0.8
    static let stampGap: CGFloat = 3
    static let stampWidth: CGFloat = 13

    static let title: CGFloat = 3.6
    static let names: CGFloat = 2.8
    static let namesTracking: CGFloat = 0.13
    static let mark: CGFloat = 3.6
    static let emotion: CGFloat = 3
    /// Every model names a fixed count, so the Path and the opened page agree.
    static let namedInFull = 4

    /// Width over height for a photo of ratio `ratio` (clamped to 0.5…2; nil is the pending square).
    static func aspect(ratio: CGFloat?) -> CGFloat {
        100 / (border + frame + photo / ObjectSizes.clampedRatio(ratio) + foot + margin)
    }

    /// The film edge printed in the frame's foot: "▸ 3", then the date and the
    /// time on the date locale's own patterns ("03/08/2026 · 19:05",
    /// "08/03/2026 · 7:05 PM"), then "3A". The day of the month either side is
    /// film decoration, not a sentence.
    static func edge(date: Date, locale: Locale, calendar: Calendar) -> Edge {
        let day = calendar.component(.day, from: date)
        let centre = SpineDates.numericDate(date, calendar: calendar, locale: locale) + " · "
            + SpineDates.time(date, calendar: calendar, locale: locale)
        return Edge(leading: "▸ \(day)", centre: centre, trailing: "\(day)A")
    }

    /// The film edge's three runs, leading to trailing.
    struct Edge: Equatable {
        let leading: String
        let centre: String
        let trailing: String
    }
}
