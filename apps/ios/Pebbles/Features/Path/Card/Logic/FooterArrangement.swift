import CoreGraphics

/// The turn row's two arrangements (#1146 §Footer, now the page's date row):
/// the turn beside the date, or, once it would take more than half the width
/// (large type), under it, trailing-aligned, rather than squeezing the date to
/// a column.
enum FooterArrangement {
    static func stacked(turnWidth: CGFloat, available: CGFloat) -> Bool {
        turnWidth > available / 2
    }

    /// The opened page's date row: stacked as above, and always at an
    /// accessibility type size, so the date never wraps to a column beside the turn.
    static func stacked(turnWidth: CGFloat, available: CGFloat, accessibilitySize: Bool) -> Bool {
        accessibilitySize || stacked(turnWidth: turnWidth, available: available)
    }
}
