import CoreGraphics
import Testing
@testable import Pebbles

/// A milestone's stone is drawn at even points, so that its picture falls on whole pixels.
@MainActor
@Suite("Milestone stone")
struct MilestoneStoneTests {
    @Test("the shown longest side is even and never larger than asked")
    func evenPoints() {
        for valence in Valence.allCases {
            let stone = SpineLayout.stoneSize(valence.sizeGroup)
            for scale in [0.62, 0.7, 0.853, 1] as [CGFloat] {
                let shown = MilestoneStone.shownScale(scale, of: stone)
                let side = max(stone.width, stone.height) * shown
                #expect(abs(side - (side / 2).rounded() * 2) < 0.001)
                #expect(shown <= scale + 0.001)
                #expect(side > max(stone.width, stone.height) * scale - 2)
            }
        }
    }
}
