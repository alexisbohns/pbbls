import SwiftUI
import Testing
@testable import Pebbles

@Suite("Wax seal") @MainActor struct WaxSealTests {
    @Test func seededEdge() {
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5) == WaxSealGeometry.radii(seed: 7, radius: 16.5))
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5) != WaxSealGeometry.radii(seed: 8, radius: 16.5))
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5).allSatisfy { $0 >= 0.9 * 16.5 && $0 <= 16.5 })
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5).count == WaxSealGeometry.lobes)
    }

    @Test func outlineStaysInItsRect() {
        let rect = CGRect(x: 0, y: 0, width: 33, height: 33)
        let outline = WaxSealGeometry.outline(seed: 7, in: rect)
        #expect(!outline.isEmpty)
        #expect(rect.insetBy(dx: -0.01, dy: -0.01).contains(outline.boundingRect))
    }

    @Test func rendersOncePerDomainAndSize() {
        let before = WaxSealImage.renders
        _ = WaxSealImage.image(domain: HeldCardFixtures.work, strokes: nil, side: 33, scale: 3)
        _ = WaxSealImage.image(domain: HeldCardFixtures.work, strokes: nil, side: 33, scale: 3)
        #expect(WaxSealImage.renders == before + 1)
        _ = WaxSealImage.image(domain: HeldCardFixtures.friends, strokes: nil, side: 33, scale: 3)
        #expect(WaxSealImage.renders == before + 2)
    }

    @Test func glyphArrivingLaterRendersAfresh() {
        let strokes = [GlyphStroke(d: "M 40,160 L 100,40 L 160,160 Z", width: 6)]
        let before = WaxSealImage.renders
        _ = WaxSealImage.image(domain: HeldCardFixtures.growth, strokes: nil, side: 33, scale: 2)
        _ = WaxSealImage.image(domain: HeldCardFixtures.growth, strokes: strokes, side: 33, scale: 2)
        #expect(WaxSealImage.renders == before + 2)
        _ = WaxSealImage.image(domain: HeldCardFixtures.growth, strokes: strokes, side: 33, scale: 2)
        #expect(WaxSealImage.renders == before + 2)
    }
}
