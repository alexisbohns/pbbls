import CoreGraphics
import Testing
@testable import Pebbles

/// #1751: the pebble's printed forms (ink stamp, postmark) take the stone's
/// own silhouette, by valence, and the seal's three recipes by polarity.
@Suite("Pebble mark geometry")
@MainActor
struct PebbleMarkGeometryTests {
    @Test("the recipe follows the polarity", arguments: [
        (ValencePolarity.highlight, PebbleMarkRecipe.relief),
        (.neutral, .line),
        (.lowlight, .engraving)
    ])
    func recipeFollowsPolarity(polarity: ValencePolarity, recipe: PebbleMarkRecipe) {
        #expect(PebbleMarkRecipe.of(polarity) == recipe)
    }

    @Test("the silhouette fills its frame", arguments: Valence.allCases)
    func silhouetteFit(valence: Valence) throws {
        let frame = PebbleMarkGeometry.frame(width: 60, valence: valence)
        let path = try #require(PebbleMarkGeometry.silhouette(valence, in: frame))
        let bounds = path.boundingRect
        #expect(bounds.minX >= -0.5 && bounds.minY >= -0.5)
        #expect(bounds.maxX <= frame.width + 0.5 && bounds.maxY <= frame.height + 0.5)
        #expect(bounds.width >= 0.85 * frame.width)
        #expect(bounds.height >= 0.85 * frame.height)
    }

    @Test("the frame keeps the outline's aspect", arguments: Valence.allCases)
    func frameKeepsOutlineAspect(valence: Valence) {
        let frame = PebbleMarkGeometry.frame(width: 60, valence: valence)
        #expect(frame.width == 60)
        let aspect = PebbleOutlineGeometry.aspectRatio(for: valence.sizeGroup)
        #expect(abs(Double(frame.width / frame.height) - aspect) < 0.001)
    }

    @Test("a glyph's strokes are parsed once and shared with the seal")
    func glyphParseIsMemoised() throws {
        let glyphs = SpineFixtureWeek.moments.compactMap { moment in moment.pebble?.glyph }
        let glyph = try #require(glyphs.first)
        let first = try #require(SealGlyphs.strokes(of: glyph))
        let second = try #require(SealGlyphs.strokes(of: glyph))
        #expect(first === second)
        let size = CGSize(width: 60, height: 50)
        #expect(PebbleMarkGeometry.glyph(glyph, in: size) == PebbleMarkGeometry.glyph(glyph, in: size))
        #expect(!PebbleMarkGeometry.glyph(glyph, in: size).isEmpty)
    }

    @Test("the carve is 4.5 % of the width, never under a point")
    func carveFloorsAtOnePoint() {
        #expect(PebbleMarkGeometry.carve(width: 10) == 1)
        #expect(PebbleMarkGeometry.carve(width: 60) == 2.7)
    }
}
