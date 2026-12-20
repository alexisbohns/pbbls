import SwiftUI
import Testing
@testable import Pebbles

/// The seven seeded categories' `shaded` / `secondary` hexes, copied from
/// `20260912120000_seed_emotion_reference_data.sql` (the ink starts from them).
enum BlockSeed {
    struct Category: Sendable, CustomTestStringConvertible {
        let slug: String
        let secondary: String
        let shaded: String
        var testDescription: String { slug }

        var palette: EmotionPalette? {
            EmotionPalette(
                primaryHex: "#808080FF", secondaryHex: secondary, lightHex: "#F0F0F0FF",
                surfaceHex: "#8080801A", darkHex: "#101010FF", shadedHex: shaded)
        }
    }

    static let categories: [Category] = [
        .init(slug: "anger", secondary: "#C17575FF", shaded: "#632E2EFF"),
        .init(slug: "fear", secondary: "#AE91CCFF", shaded: "#56426BFF"),
        .init(slug: "joy", secondary: "#CF8C39FF", shaded: "#714006FF"),
        .init(slug: "peace", secondary: "#80BF96FF", shaded: "#32573FFF"),
        .init(slug: "pride", secondary: "#EA91CEFF", shaded: "#763261FF"),
        .init(slug: "sadness", secondary: "#8C98BDFF", shaded: "#3E4761FF"),
        .init(slug: "shame", secondary: "#B9B9B9FF", shaded: "#5E5E5EFF")
    ]

    static let anger = categories[0]
    static let joy = categories[2]
    static let shame = categories[6]

    /// `EmotionPalette.init?` rejects what `Color(hex:)` cannot read, but
    /// `UInt32(_, radix: 16)` accepts a sign: "+1234F" gets through the model
    /// and is not a colour. The ink must still fall back to plain.
    static let broken = EmotionPalette(
        primaryHex: "#808080FF", secondaryHex: "#+1234F", lightHex: "#F0F0F0FF",
        surfaceHex: "#8080801A", darkHex: "#101010FF", shadedHex: "#+1234F")
}

@Suite("Block ink") struct BlockInkTests {
    @Test(arguments: BlockSeed.categories, [ColorScheme.light, .dark])
    func everyEmotionReads(category: BlockSeed.Category, scheme: ColorScheme) {
        let pulp = PulpPalette.of(scheme)
        #expect(BlockInk.contrast(BlockInk.emotion(category.palette, scheme: scheme), on: pulp) >= 4.5)
    }

    @Test func joyKeepsItsShade() {
        #expect(BlockInk.emotion(BlockSeed.joy.palette, scheme: .light) == BlockRGB(0x714006))
    }

    @Test func shameIsDarkened() {           // shaded #5E5E5E is 4.0:1 on the hollow
        #expect(BlockInk.emotion(BlockSeed.shame.palette, scheme: .light) != BlockRGB(0x5E5E5E))
    }

    @Test func angerIsLightenedAtNight() {
        #expect(BlockInk.emotion(BlockSeed.anger.palette, scheme: .dark) != BlockRGB(0xC17575))
    }

    @Test func nilPaletteInksPlain() {
        #expect(BlockInk.emotion(nil, scheme: .light) == BlockRGB(PulpPalette.light.ink))
    }

    @Test func malformedHexInksPlain() {
        #expect(BlockSeed.broken != nil)
        #expect(BlockRGB(hex: "#XYZ") == nil)
        #expect(BlockRGB(hex: "#+1234F") == nil)
        #expect(BlockInk.emotion(BlockSeed.broken, scheme: .dark) == BlockRGB(PulpPalette.dark.ink))
        #expect(BlockInk.emotion(BlockSeed.broken, scheme: .light) == BlockRGB(PulpPalette.light.ink))
    }

    @Test(arguments: [ColorScheme.light, .dark])
    func plainAndMutedInkRead(scheme: ColorScheme) {
        let pulp = PulpPalette.of(scheme)
        #expect(BlockInk.contrast(BlockRGB(pulp.ink), on: pulp) >= 4.5)
        #expect(BlockInk.contrast(BlockRGB(pulp.muted), on: pulp) >= 4.5)  // the empty block's questions are values too
    }

    @Test func eightDigitHex() {
        #expect(BlockRGB(hex: "#714006FF") == BlockRGB(0x714006))
    }

    @Test func mixingMovesTowardTheOtherColour() {
        let black = BlockRGB(0x000000)
        let white = BlockRGB(0xFFFFFF)
        #expect(white.mixed(toward: black, 0) == white)
        #expect(white.mixed(toward: black, 1) == black)
        #expect(white.mixed(toward: black, 0.5).luminance < white.luminance)
    }

    @Test func groundsAreFaceAndHollow() {
        #expect(PulpPalette.light.grounds == [BlockRGB(PulpPalette.light.face), BlockRGB(PulpPalette.light.hollow)])
    }

    @Test func colourRoundTripsItsBytes() {
        #expect(BlockRGB(0x714006).color == ObjectMaterials.hex(0x714006))
    }
}
