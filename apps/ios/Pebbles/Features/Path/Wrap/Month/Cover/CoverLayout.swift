import CoreGraphics

/// Where the ring goes on the month's cover, from the card's top. The band has its place at the foot.
struct CoverLayout: Equatable {
    /// The sand's square, in whole points: it is part of the picture's key.
    let side: CGFloat
    let ringTop: CGFloat

    private static let widestSide: CGFloat = ClothSand.monthSide
    /// The room under the band. Without one, the ring has as much above and below.
    static let foot: CGFloat = 27

    /// The ring gives way on a small card, never the band. What room is left over is shared above the ring
    /// and between the two.
    static func fitting(_ card: CGSize, bandHeight: CGFloat?) -> CoverLayout {
        let room = card.height - (bandHeight.map { $0 + foot } ?? 2 * foot)
        // The hundredth: a whole number that sums left a hair short stays itself.
        let side = (max(0, min(widestSide, card.width, room)) + 0.01).rounded(.down)
        guard bandHeight != nil else { return CoverLayout(side: side, ringTop: (card.height - side) / 2) }
        return CoverLayout(side: side, ringTop: max(0, room - side) / 2)
    }

    /// The height of a card that nothing else sizes: the plain page's.
    static func height(width: CGFloat, bandHeight: CGFloat?) -> CGFloat {
        min(widestSide, width) + (bandHeight.map { $0 + foot } ?? 2 * foot)
    }
}
