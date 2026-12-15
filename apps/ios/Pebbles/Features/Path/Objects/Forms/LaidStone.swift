import SwiftUI

/// The real stone laid on an object (#1751, board l5 "pierre sur kraft"): the
/// lit stone (`PebbleStoneView`) with its own painted contact and cast
/// shadows, and nothing else. Never `SpineStone`, which owns the rings and the
/// halo: the rings are not part of the stone. Never pinned, clipped or stuck.
///
/// Framed by `PebbleMarkGeometry.frame`; the shadow falls past the frame, so
/// a parent must not clip it. Cost: the stone is `LitStoneCache`'s image,
/// painted once per (stone, size, scale) and reused; no timer, no animation,
/// no rings. Hidden from VoiceOver as `PebbleStoneView` already is for a pebble.
/// Always laid left to right: a physical picture never mirrors, and the lit
/// stone sits at its leading edge with asymmetric shadow margins, so a
/// right-to-left layout would shift it.
struct LaidStone: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    let palette: EmotionPalette?
    let seed: UInt32
    let width: CGFloat

    init(valence: Valence, glyph: PebbleGlyph?, palette: EmotionPalette?, seed: UInt32, width: CGFloat) {
        self.valence = valence
        self.glyph = glyph
        self.palette = palette
        self.seed = seed
        self.width = width
    }

    var body: some View {
        let size = PebbleMarkGeometry.frame(width: width, valence: valence)
        PebbleStoneView(valence: valence, glyph: glyph, palette: palette, seed: seed)
            .frame(width: size.width, height: size.height)
            .environment(\.layoutDirection, .leftToRight)
            .allowsHitTesting(false)
    }
}
