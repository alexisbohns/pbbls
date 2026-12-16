import SwiftUI
import Foundation

/// The cassette's measures (#1751, board i5: the 300 px shell is 100u) and
/// the few pure choices it makes: the label's date line and the band's ink.
/// Every measure is in units of the shell's width; the label's parts are in
/// the label's own frame, from its top-left corner.
enum CassetteLayout {
    /// The shell's width over its height: a compact cassette, 100 × 63.3u.
    static let aspect: CGFloat = 1.58
    /// Every model names a fixed count, so the Path and the opened page agree.
    static let namedInFull = 3

    // MARK: - Shell

    static let corner: CGFloat = 3
    /// The moulded step that runs round the shell, in from its edge.
    static let rimInset: CGFloat = 1.7
    static let rimCorner: CGFloat = 2
    /// The four screws: their side, and their centres in from each edge.
    static let screw: CGFloat = 2.4
    static let screwInset: CGFloat = 4.2
    static let footBase: CGFloat = 60
    static let footTop: CGFloat = 46
    static let footHeight: CGFloat = 13
    /// The foot's holes from the shell's centre line and its lower edge (board i5).
    static let capstan: CGFloat = 3.3
    static let capstanX: CGFloat = 17.3
    static let capstanUp: CGFloat = 6.6
    static let guideHole: CGFloat = 1.7
    static let guideX: CGFloat = 10
    static let guideUp: CGFloat = 4
    static let headSlot = CGSize(width: 8, height: 4)
    static let headSlotUp: CGFloat = 7.3
    /// The fifth screw, at the foot's top centre.
    static let footScrewUp: CGFloat = 10.6

    // MARK: - Label

    static let labelSide: CGFloat = 6
    static let labelTop: CGFloat = 4
    static let labelHeight: CGFloat = 44
    static let labelCorner: CGFloat = 0.8
    /// The writing's room: from the label's leading edge, and short of its trailing edge.
    static let writingLeading: CGFloat = 4
    static let writingTrailing: CGFloat = 6
    static let writingTop: CGFloat = 3.2
    static let side: CGFloat = 6
    static let title: CGFloat = 7.5
    static let date: CGFloat = 3.2
    static let rule: CGFloat = 0.2
    static let sideGap: CGFloat = 2.4

    /// The band across the label's foot.
    static let band: CGFloat = 9
    static let mark: CGFloat = 3
    static let names: CGFloat = 2.6
    static let namesTracking: CGFloat = 0.13

    /// The stamp and the emotion under it, centred on this distance from the label's leading edge.
    static let stamp: CGFloat = 12
    static let stampCentre: CGFloat = 11
    static let emotion: CGFloat = 2.4
    static let emotionTracking: CGFloat = 0.18

    // MARK: - Window

    /// The cut in the label that shows the shell, centred on the shell.
    static let window = CGSize(width: 44, height: 15)
    static let windowTop: CGFloat = 17.2
    static let windowCorner: CGFloat = 2
    /// The smoked glass inside the cut.
    static let glassInset: CGFloat = 1.3
    static let glassCorner: CGFloat = 1.3
    /// The reels' centres either side of the window's centre, their hubs and the wound tape.
    static let reelOffset: CGFloat = 12.3
    static let hub: CGFloat = 9
    static let hubCentre: CGFloat = 5.4
    static let supplyPack: CGFloat = 17.4
    static let takeUpPack: CGFloat = 11.4

    // MARK: - Pure choices

    /// The date printed on the label: "SUN 11/22/2026 · 4:05 PM", "DIM 22/11/2026 · 16:05",
    /// in the date locale's order and hour cycle.
    static func dateLine(_ date: Date, calendar: Calendar, locale: Locale) -> String {
        let day = SpineDates.shortWeekday(date, calendar: calendar, locale: locale).uppercased(with: locale)
        let numeric = SpineDates.numericDate(date, calendar: calendar, locale: locale)
        let time = SpineDates.time(date, calendar: calendar, locale: locale).uppercased(with: locale)
        return "\(day) \(numeric) · \(time)"
    }

    /// WCAG relative luminance of an sRGB colour (gamma-encoded components, 0…1).
    static func luminance(red: Double, green: Double, blue: Double) -> Double {
        func linear(_ c: Double) -> Double { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
    }

    /// WCAG relative luminance of `color` as the day's scheme resolves it.
    static func luminance(of color: Color) -> Double {
        var environment = EnvironmentValues()
        environment.colorScheme = .light
        let resolved = color.resolve(in: environment)
        return luminance(red: Double(resolved.red), green: Double(resolved.green), blue: Double(resolved.blue))
    }

    /// The band's two inks, read once from the day's roles (the band is
    /// printed: its inks are the day's whatever the scheme): `onSurface`, the
    /// dark one, and `onPrimary`, the light one.
    static let darkInkLuminance = luminance(of: Color.pebbles.onSurface)
    static let lightInkLuminance = luminance(of: Color.pebbles.onPrimary)

    /// The WCAG contrast ratio between two relative luminances.
    static func contrast(_ a: Double, _ b: Double) -> Double {
        (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    /// Whether the band's people print in the dark ink: when it contrasts
    /// more with the band than the light ink does.
    static func bandTakesDarkInk(luminance: Double) -> Bool {
        contrast(luminance, darkInkLuminance) > contrast(luminance, lightInkLuminance)
    }
}
