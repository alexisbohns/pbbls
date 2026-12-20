import Foundation

/// Which figure of a cell gets ink: the chosen one, and only it. The polarity
/// curves stack positive on top, the intensity row reads day, week, month.
enum BlockFigures {
    static let polarityStack: [ValencePolarity] = [.highlight, .neutral, .lowlight]
    static let intensityRow: [ValenceSizeGroup] = [.small, .medium, .large]

    /// True when `figure` is the chosen one; nothing inks when nothing is chosen.
    static func inks<T: Equatable>(_ figure: T, chosen: T?) -> Bool {
        figure == chosen
    }
}
