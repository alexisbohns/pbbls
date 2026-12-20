import Foundation
import SwiftUI

/// How a day is labelled on the Path without the rail: a tag centred above
/// the day's objects, in one of four materials, each a small object of the
/// Path's own family (the polaroid, the kraft, the telegram).
///
/// A per-device setting stored under `storageKey`, picked in Settings' Path
/// section and read by `DayLine` and `PathView` (its grains). The raw values
/// are stored, so they are never renamed.
enum DayTagStyle: String, CaseIterable, Identifiable {
    /// Embossed plastic tape: raised capitals whitened in black tape.
    case embossed
    /// A strip of paper fed through a typewriter, cut with scissors.
    case typed
    /// A handwritten card held on the page by four black photo corners.
    case corners
    /// A torn piece of masking tape, written on with a felt pen.
    case masking

    static let storageKey = "path.dayTag.style"
    /// What a device with no stored value, or one this build does not know, reads.
    static let fallback: DayTagStyle = .embossed

    var id: String { rawValue }

    /// The value's name in Settings' Path picker.
    var title: LocalizedStringResource {
        switch self {
        case .embossed: "Embossed tape"
        case .typed: "Typed strip"
        case .corners: "Photo corners"
        case .masking: "Masking tape"
        }
    }

    /// The shared grain tiles the tag draws, prewarmed with the objects' (`PathView`).
    var grains: Set<ObjectGrain> {
        switch self {
        case .embossed: [.plastic]
        case .typed, .corners: [.paper]
        case .masking: [.fibre]
        }
    }

    /// The tag's words for a day: the locale's weekday and day of the month
    /// ("lundi 14", "Monday 14"), set as the material writes it: capitals on
    /// the tape, a capital first letter on the typed strip and the card, as
    /// written on the masking tape.
    static func words(_ date: Date, style: DayTagStyle, calendar: Calendar, locale: Locale) -> String {
        let text = SpineDates.weekdayDay(date, calendar: calendar, locale: locale)
        switch style {
        case .embossed: return text.uppercased(with: locale)
        case .typed, .corners: return capitalizedFirst(text, locale: locale)
        case .masking: return text
        }
    }

    /// `text` with its first character in capitals and the rest as it is.
    static func capitalizedFirst(_ text: String, locale: Locale) -> String {
        guard let first = text.first else { return text }
        return String(first).uppercased(with: locale) + text.dropFirst()
    }
}
