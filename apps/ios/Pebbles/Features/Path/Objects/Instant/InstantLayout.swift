import CoreGraphics
import Foundation

/// The instant print's measures (#1751, board l1 prise 1), in units of the
/// print's width (`u = width / 100`): the photo window 6u from the left, the
/// right and the top, 88u wide and `88u / r` tall, over a 27u bottom margin.
/// The print's height is therefore `33u + 88u / r`.
enum InstantLayout {
    /// The paper around the photo, left, right and top.
    static let border: CGFloat = 6
    static let window: CGFloat = 88
    static let margin: CGFloat = 27
    /// The text's first line, under the photo.
    static let textTop: CGFloat = 2.6
    /// The text column stops this far short of the trailing edge, for the stamp.
    static let textTrailing: CGFloat = 20
    static let stampWidth: CGFloat = 14
    /// The stamp's distance from the trailing and bottom edges.
    static let stampInset: CGFloat = 2

    static let title: CGFloat = 8.5
    static let date: CGFloat = 3.7
    static let names: CGFloat = 3.1
    static let namesTracking: CGFloat = 0.13
    static let mark: CGFloat = 5
    /// Every model names a fixed count, so the Path and the opened page agree.
    static let namedInFull = 4

    /// Width over height for a photo of ratio `ratio` (clamped to 0.5…2; nil is the pending square).
    static func aspect(ratio: CGFloat?) -> CGFloat {
        let r = ObjectSizes.clampedRatio(ratio)
        return 100 / (border + window / r + margin)
    }

    /// The photo window's height in units.
    static func windowHeight(ratio: CGFloat?) -> CGFloat {
        window / ObjectSizes.clampedRatio(ratio)
    }

    /// "sam. 12 juil. 2026 · 22:40", "Sun, Jul 12, 2026 · 10:40 PM": the date
    /// stamp's abbreviated weekday, day, month and year, then the time, on the
    /// locale's own patterns.
    static func dateLine(_ date: Date, calendar: Calendar, locale: Locale) -> String {
        SpineDates.stampDate(date, calendar: calendar, locale: locale) + " · "
            + SpineDates.time(date, calendar: calendar, locale: locale)
    }
}
