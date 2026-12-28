import CoreGraphics
import Testing
@testable import Pebbles

/// A milestone's stone is drawn at even points, so that its picture falls on whole pixels.
@MainActor
@Suite("Milestone stone")
struct MilestoneStoneTests {
    @Test("the shown longest side is the nearest even point")
    func evenPoints() {
        for valence in Valence.allCases {
            let stone = SpineLayout.stoneSize(valence.sizeGroup)
            let longest = max(stone.width, stone.height)
            for scale in [0.62, 0.7, 0.853, 1] as [CGFloat] {
                let side = longest * MilestoneStone.shownScale(scale, of: stone)
                #expect(abs(side - (side / 2).rounded() * 2) < 0.001)
                #expect(abs(side - longest * scale) <= 1.001)
            }
        }
        // 39.5 asked: 40, not 38.
        #expect(MilestoneStone.shownScale(0.79, of: CGSize(width: 50, height: 40)) * 50 == 40)
    }
}
