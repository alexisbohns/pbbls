import CoreGraphics

/// The pebble block's geometry, in points (spec §The pebble block, from the
/// `boite2/` mock). The box takes the page column's width, so it lines up with
/// the object and the rows above it; the heights are fixed minimums and the
/// two columns follow the width.
enum PebbleBlockLayout {
    static let gap: CGFloat = 7
    static let rowHeight: CGFloat = 86
    static let bandHeight: CGFloat = 64
    static let cellPadding: CGFloat = 10
    static let hollowRadius: CGFloat = 6
    static let sealHollow: CGFloat = 37
    static let seal: CGFloat = 33
    static let curve = CGSize(width: 30, height: 19)
    static let curvePitch: CGFloat = 13
    static let figureBox = CGSize(width: 22, height: 22)
    static let figureGap: CGFloat = 6

    /// A large stone's width, as a share of its column.
    static let largeStoneShare: CGFloat = 0.55
    /// How far the stone's rings reach past it, above and below together, as
    /// a share of its width (the verso pads `0.3 × width` each side).
    static let ringReach: CGFloat = 0.6

    static func boxWidth(available: CGFloat) -> CGFloat {
        CardLayout.cardWidth(available: available)
    }

    /// Two equal columns between three gaps (the box's two sides and the middle).
    static func column(boxWidth: CGFloat) -> CGFloat {
        (boxWidth - 3 * gap) / 2
    }

    /// The stone's cell spans both top rows and the gap between them.
    static var stoneCellHeight: CGFloat {
        2 * rowHeight + gap
    }

    /// The stone in its hollow: a large one `largeStoneShare` of the column
    /// wide, the others in `CardLayout.versoStoneSize`'s proportions. On a column
    /// wider than the mock's, the large stone stops growing once it and its rings
    /// fill the cell's height, so no stone ever runs out of its hollow.
    static func stoneSize(_ size: ValenceSizeGroup, column: CGFloat) -> CGSize {
        let large = CardLayout.versoStoneSize(.large)
        let tallest = (stoneCellHeight - 2 * cellPadding) / (large.height / large.width + ringReach)
        let width = min(largeStoneShare * column, tallest)
        let scale = width / large.width
        let verso = CardLayout.versoStoneSize(size)
        return CGSize(width: verso.width * scale, height: verso.height * scale)
    }
}
