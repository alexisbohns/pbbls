import CoreGraphics

/// Where the ring and the band go on the month's cover, from the card's top.
struct CoverLayout: Equatable {
    /// The sand's square.
    let side: CGFloat
    let ringTop: CGFloat
    /// Nil without people.
    let bandTop: CGFloat?

    private static let widestSide: CGFloat = 361
    /// The room under the band. Without one, the ring has as much above and below.
    private static let foot: CGFloat = 27

    /// The ring gives way on a small card, never the band. What room is left over is shared above the ring
    /// and between the two.
    static func fitting(_ card: CGSize, bandHeight: CGFloat?) -> CoverLayout {
        let room = card.height - (bandHeight.map { $0 + foot } ?? 2 * foot)
        let side = max(0, min(widestSide, card.width, room))
        guard let bandHeight else {
            return CoverLayout(side: side, ringTop: (card.height - side) / 2, bandTop: nil)
        }
        return CoverLayout(side: side, ringTop: max(0, room - side) / 2, bandTop: card.height - foot - bandHeight)
    }

    /// The height of a card that nothing else sizes: the plain page's.
    static func height(width: CGFloat, bandHeight: CGFloat?) -> CGFloat {
        min(widestSide, width) + (bandHeight.map { $0 + foot } ?? 2 * foot)
    }
}
