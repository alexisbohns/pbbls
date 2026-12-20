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
    /// A cell's corner, and the box's: concentric-looking at the mock's 12 and 16.
    static let hollowRadius: CGFloat = 12
    static let boxRadius: CGFloat = 16
    static let sealHollow: CGFloat = 37
    static let seal: CGFloat = 33
    static let curve = CGSize(width: 30, height: 19)
    static let curvePitch: CGFloat = 13
    static let figureBox = CGSize(width: 22, height: 22)
    static let figureGap: CGFloat = 6

    /// The widest a stone may be, as a share of its column.
    static let largeStoneShare: CGFloat = 0.8
    /// Each size's share of the largest fit in the oval: the shape says the size,
    /// so even a small stone fills most of its hollow.
    static func sizeShare(_ size: ValenceSizeGroup) -> CGFloat {
        switch size {
        case .small: 0.58
        case .medium: 0.72
        case .large: 1
        }
    }
    /// The stone's oval hollow: a share of the column wide, and its height as a share of its width.
    static let ovalShare: CGFloat = 0.92
    static let ovalAspect: CGFloat = 0.84
    /// The most of the oval's height a stone may take: it rests in it, bare, never past its rim.
    static let stoneInOval: CGFloat = 0.95

    /// The box's soft drop shadow, static: radius, fall, and its black's opacity by scheme.
    static let shadowRadius: CGFloat = 6
    static let shadowY: CGFloat = 3
    static let shadowOpacityLight: Double = 0.14
    static let shadowOpacityDark: Double = 0.45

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

    /// The stone's oval hollow, centred in its cell: wider than tall.
    static func oval(column: CGFloat) -> CGSize {
        let width = ovalShare * column
        return CGSize(width: width, height: ovalAspect * width)
    }

    /// The stone in its oval, bare (no rings): each shape fitted to the oval's rest
    /// box (`stoneInOval` of its height, `largeStoneShare` of the column wide), then
    /// taken down to its size's `sizeShare`, so no stone ever runs out of its hollow.
    static func stoneSize(_ size: ValenceSizeGroup, column: CGFloat) -> CGSize {
        let shape = CardLayout.versoStoneSize(size)
        let rest = CGSize(width: largeStoneShare * column, height: stoneInOval * oval(column: column).height)
        let fit = min(rest.width / shape.width, rest.height / shape.height) * sizeShare(size)
        return CGSize(width: shape.width * fit, height: shape.height * fit)
    }
}
