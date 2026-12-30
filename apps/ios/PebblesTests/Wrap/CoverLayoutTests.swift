import CoreGraphics
import Testing
@testable import Pebbles

@Suite("The cover card's measures")
struct CoverLayoutTests {
    private static func fit(_ width: CGFloat, _ height: CGFloat, band: CGFloat? = 112) -> CoverLayout {
        CoverLayout.fitting(CGSize(width: width, height: height), bandHeight: band)
    }

    @Test("a tall card shares its spare room above and below the ring")
    func sharesSpareRoom() {
        let layout = Self.fit(369, 640)
        #expect(layout.side == 361)
        #expect(layout.ringTop == 70)
        // The band is 112 high and 27 from the foot.
        #expect(640 - 27 - 112 - (layout.ringTop + layout.side) == 70)
    }

    @Test("a card with just enough room shares none")
    func noRoomToShare() {
        #expect(Self.fit(369, 500) == CoverLayout(side: 361, ringTop: 0))
    }

    @Test("on a short card the ring gives way, not the band")
    func ringGivesWay() {
        #expect(Self.fit(351, 440) == CoverLayout(side: 301, ringTop: 0))
    }

    @Test("a narrow card limits the ring too")
    func widthLimitsTheRing() {
        #expect(Self.fit(351, 640).side == 351)
    }

    @Test("without people the ring is in the middle")
    func centredWithoutABand() {
        #expect(Self.fit(369, 640, band: nil) == CoverLayout(side: 361, ringTop: 139.5))
    }

    @Test("the ring's side is a whole number of points, so that a third of one asks for no other picture")
    func wholeSide() {
        #expect(Self.fit(369, 440).side == 301)
        #expect(Self.fit(369, 440 + 1.0 / 3).side == 301)
        // A rounding's breadth under a whole point is that point.
        #expect(Self.fit(369, 440 - 0.001).side == 301)
    }

    @Test("the plain page's card is as tall as what it holds", arguments: [
        (CGFloat(369), CGFloat?.some(112), CGFloat(500)),
        (351, 112, 490),
        (369, 125, 513),
        (369, nil, 415),
        (351, nil, 405)
    ])
    func plainHeight(width: CGFloat, band: CGFloat?, height: CGFloat) {
        #expect(CoverLayout.height(width: width, bandHeight: band) == height)
        // Fitted in that card, the ring keeps the side the height was counted with.
        #expect(Self.fit(width, height, band: band).side == min(width, 361))
    }
}
