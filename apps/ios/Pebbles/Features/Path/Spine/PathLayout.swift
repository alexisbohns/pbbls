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
    /// The layout a device with no stored value reads.
    static let fallback: PathLayout = .rail

    var id: String { rawValue }
}
