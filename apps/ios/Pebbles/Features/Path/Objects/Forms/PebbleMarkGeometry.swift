import SwiftUI

/// How a printed pebble shows its dark or luminous side (#1751): the seal's
/// three recipes (`StoneSeal`), so the side reads on an object as it does in
/// every other stone print. A relief is a solid spot with the glyph knocked
/// out, a line a pale tint with the rim and the glyph in the spot, an
/// engraving a faint wash under a hatch with the glyph in the deep ink.
enum PebbleMarkRecipe {
    case relief, line, engraving

    static func of(_ polarity: ValencePolarity) -> Self {
        switch polarity {
        case .highlight: .relief
        case .neutral: .line
        case .lowlight: .engraving
        }
    }
}

/// The geometry the pebble's printed forms share (#1751): the stone's own soft
/// silhouette by valence (the outline `StoneSeal` and `StoneRingGeometry`
/// draw; its shape carries the side: rough, soft, faceted), its frame in the
/// outline's aspect, the glyph's strokes in the middle of it, and the carve.
enum PebbleMarkGeometry {
    /// The mark's frame at `width`: the outline's own aspect for the valence's size.
    static func frame(width: CGFloat, valence: Valence) -> CGSize {
        CGSize(width: width, height: width / CGFloat(PebbleOutlineGeometry.aspectRatio(for: valence.sizeGroup)))
    }

    /// The silhouette fitted into `size` (origin at zero); nil when the outline asset is missing (logged by
    /// `WobbleRenderer`).
    @MainActor
    static func silhouette(_ valence: Valence, in size: CGSize) -> Path? {
        guard let art = WobbleRenderer.softBackdropArt(size: valence.sizeGroup, polarity: valence.polarity)
        else { return nil }
        return WobbledBackdropShape(art: art).path(in: CGRect(origin: .zero, size: size))
    }

    /// The glyph's and the rim's stroke: 4.5 % of the mark's width, never under a point.
    static func carve(width: CGFloat) -> CGFloat {
        max(1, width * 45 / 1000)
    }

    /// The glyph's share of the mark's shorter side, as the seal carves it.
    static let glyphShare: CGFloat = 0.56

    /// The glyph's strokes (drawn in their own view box) centred in `size`, at
    /// `glyphShare` of its shorter side; empty for a glyph with no usable stroke.
    /// Built in a body, never inside a `Canvas` closure. The strokes are parsed
    /// once per glyph (`SealGlyphs.strokes(of:)`, the seal's memo), so a row
    /// coming back into view only scales them.
    static func glyph(_ glyph: PebbleGlyph, in size: CGSize) -> Path {
        guard let strokes = SealGlyphs.strokes(of: glyph) else { return Path() }
        let side = glyphShare * min(size.width, size.height)
        let scale = side / CGFloat(glyph.viewBoxSide)
        let transform = CGAffineTransform(translationX: (size.width - side) / 2, y: (size.height - side) / 2)
            .scaledBy(x: scale, y: scale)
        return Path(strokes).applying(transform)
    }

    /// A hatch falling left to right, `step` apart along the edge (the seal's), over `size`.
    static func hatch(in size: CGSize, step: CGFloat) -> Path {
        var path = Path()
        guard step > 0 else { return path }
        for x in stride(from: -size.height, through: size.width, by: step) {
            path.move(to: CGPoint(x: x, y: 0))
            path.addLine(to: CGPoint(x: x + size.height, y: size.height))
        }
        return path
    }

    // MARK: - Ink

    /// The inks a printed pebble takes from its palette. Paper's (`SpineColors`
    /// read for the light scheme) in either scheme: the ink lies on a material,
    /// which stays paper at night (only dimmed), so a night ink (the palette's
    /// pale `secondary`) would vanish into it. Inks are unchanged at night.
    struct Inks {
        let spot: Color
        let deep: Color

        init(_ palette: StonePalette) {
            spot = SpineColors.spot(palette, scheme: .light)
            deep = SpineColors.deep(palette, scheme: .light)
        }
    }

    // MARK: - Texture

    /// The ink's texture reuses `PostmarkNoiseImage` under a few fixed seeds, so
    /// a Path of many moments holds at most four 64 KiB images, never one per moment.
    static let noiseSeeds: [UInt64] = [0x5354_414D_5001, 0x5354_414D_5002, 0x5354_414D_5003, 0x5354_414D_5004]

    /// The noise seed for a moment's `seed`, from the fixed four.
    static func noiseSeed(_ seed: UInt32) -> UInt64 {
        noiseSeeds[Int(seed % UInt32(noiseSeeds.count))]
    }

    /// How the wear lies on one mark, from the moment's other bits, so two
    /// moments sharing a noise seed still wear differently.
    struct Wear: Equatable {
        /// Quarter turns and a mirror of the noise.
        let quarterTurns: Int
        let mirrored: Bool
        /// Which quarter of the noise, drawn at twice the mark's size, lies on it: the blotches.
        let quadrant: Int
        /// The side the stamp was pressed less on, as an angle in radians: the ink thins toward it.
        let light: Double

        init(_ seed: UInt32) {
            quarterTurns = Int((seed >> 2) % 4)
            mirrored = (seed >> 4) & 1 == 1
            quadrant = Int((seed >> 5) % 4)
            light = Double((seed >> 8) % 360) * .pi / 180
        }
    }

    /// How much ink the light side loses (the far end of the pressure gradient).
    static let pressureLoss: Double = 0.25
}
