import SwiftUI

/// The held card's fixed strengths with a pebble's emotion palette. The palette is
/// runtime data, so blends are computed where they are drawn, never colorsets; the
/// scheme-only tones are `Color.pebbles.*`.
enum CardColors {
    /// The photo-less slip's foot line: the spot at 22 %.
    static let slipFootAlpha = 0.22
}
