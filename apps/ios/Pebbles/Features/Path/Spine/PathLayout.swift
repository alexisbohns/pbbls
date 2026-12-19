import Foundation

/// How the Path lays a week out: along today's rail, or open (no rail, the
/// week calendar above, each day's objects centred in the full column).
///
/// A per-device setting stored under `storageKey`; the raw values are stored,
/// so they are never renamed. It rides on `SpineFeedContext`, and only the row
/// builder, the row view and the week's chrome read it.
enum PathLayout: String, CaseIterable, Identifiable {
    case rail
    case open

    static let storageKey = "path.layout"
    /// The layout a device with no stored value, or one this build does not
    /// know, reads (Decision 11: open by default from part D).
    static let fallback: PathLayout = .open

    var id: String { rawValue }

    /// The value's name in Settings' Path picker.
    var title: LocalizedStringResource {
        switch self {
        case .rail: "With the rail"
        case .open: "Without the rail"
        }
    }
}
