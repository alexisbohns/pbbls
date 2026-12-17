import CoreGraphics
import Testing
@testable import Pebbles

/// How a model that brings its own ground is sized (#1751): its photo ratio
/// clamped, its Path width by intensity under the Path's height cap.
@Suite("Object sizes")
struct ObjectSizesTests {

    @Test("a ratio is clamped to 0.5…2; nil or unusable holds the pending square")
    func clampedRatio() {
        #expect(ObjectSizes.clampedRatio(nil) == 1)
        #expect(ObjectSizes.clampedRatio(4) == 2)
        #expect(ObjectSizes.clampedRatio(0.2) == 0.5)
        #expect(ObjectSizes.clampedRatio(.nan) == 1)
        #expect(ObjectSizes.clampedRatio(.infinity) == 1)
        #expect(ObjectSizes.clampedRatio(0) == 1)
        #expect(ObjectSizes.clampedRatio(-2) == 1)
        #expect(ObjectSizes.clampedRatio(1.5) == 1.5)
    }

    private static let aspects: [CGFloat] = [0.5, 0.75, 1, 1.3, 1.5, 2, 3]

    @Test("the Path width never exceeds the column")
    func pathWidthNeverExceedsColumn() {
        for aspect in Self.aspects {
            for intensity in 1...3 {
                #expect(ObjectSizes.pathWidth(aspect: aspect, intensity: intensity, column: 361) <= 361)
            }
        }
    }

    @Test("the Path height never passes the intensity's cap")
    func pathHeightIsCapped() {
        for intensity in 1...3 {
            let width = ObjectSizes.pathWidth(aspect: 0.5, intensity: intensity, column: 361)
            #expect(width / 0.5 <= CardSizes.cap(intensity) + 0.001, "intensity \(intensity)")
        }
    }

    @Test("a stronger pebble draws a wider object")
    func pathWidthGrowsWithIntensity() {
        let widths = (1...3).map { ObjectSizes.pathWidth(aspect: 1.3, intensity: $0, column: 361) }
        #expect(widths[0] < widths[1])
        #expect(widths[1] <= widths[2])
    }

    @Test("the opened width is the held card's")
    func openedWidth() {
        for available in [320, 393, 440, 1024] as [CGFloat] {
            #expect(ObjectSizes.openedWidth(available: available) == CardLayout.cardWidth(available: available))
        }
    }

    @Test("an unusable aspect draws the pending square", arguments: [0, -1, CGFloat.nan, .infinity, -.infinity])
    func unusableAspect(_ aspect: CGFloat) {
        for intensity in 1...3 {
            let width = ObjectSizes.pathWidth(aspect: aspect, intensity: intensity, column: 361)
            #expect(width.isFinite && width > 0)
            #expect(width == ObjectSizes.pathWidth(aspect: CardSizes.pendingRatio, intensity: intensity, column: 361))
        }
    }

    @Test("a very tall object is never narrower than 120 pt, unless the column is")
    func tallObjectKeepsAWidth() {
        for intensity in 1...3 {
            for aspect in [0.01, 0.1, 0.3] as [CGFloat] {
                let width = ObjectSizes.pathWidth(aspect: aspect, intensity: intensity, column: 361)
                #expect(width >= ObjectSizes.minPathWidth, "intensity \(intensity), aspect \(aspect)")
                #expect(width / max(aspect, ObjectSizes.minPathWidth / CardSizes.cap(intensity))
                        <= CardSizes.cap(intensity) + 0.001)
            }
            #expect(ObjectSizes.pathWidth(aspect: 0.1, intensity: intensity, column: 100) <= 100)
        }
    }
}
