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

    /// A large stone's width, as a share of its column.
    static let largeStoneShare: CGFloat = 0.55
    /// The stone's oval hollow: a share of the column wide, and its height as a share of its width.
    static let ovalShare: CGFloat = 0.88
    static let ovalAspect: CGFloat = 0.72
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

    /// The stone in its oval, bare (no rings): a large one `largeStoneShare` of the
    /// column wide, the others in `CardLayout.versoStoneSize`'s proportions. The
    /// large stone stops growing once it takes `stoneInOval` of the oval's height,
    /// so no stone ever runs out of its hollow.
    static func stoneSize(_ size: ValenceSizeGroup, column: CGFloat) -> CGSize {
        let large = CardLayout.versoStoneSize(.large)
        let tallest = stoneInOval * oval(column: column).height * large.width / large.height
        let width = min(largeStoneShare * column, tallest)
        let scale = width / large.width
        let verso = CardLayout.versoStoneSize(size)
        return CGSize(width: verso.width * scale, height: verso.height * scale)
    }
}
