import SwiftUI

/// The real stone laid on an object (#1751, board l5 "pierre sur kraft"): the
/// pebble's stone (`PebbleStoneView`), whose picture brings its own shadow, and
/// nothing else. Never `SpineStone`, which owns the rings and the halo: the rings
/// are not part of the stone. Never pinned, clipped or stuck.
///
/// Framed by `PebbleMarkGeometry.frame`; the shadow falls past the frame, so
/// a parent must not clip it. Cost: one kept picture per (stone, size, theme);
/// no timer, no animation, no rings. Hidden from VoiceOver.
/// Always laid left to right: a physical picture never mirrors, so a
/// right-to-left layout would shift it.
struct LaidStone: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    let families: [String]
    let pebbleId: UUID
    let width: CGFloat

    var body: some View {
        let size = PebbleMarkGeometry.frame(width: width, valence: valence)
        PebbleStoneView(inputs: StoneInputs(pebbleId: pebbleId, valence: valence, glyph: glyph, families: families,
                                            size: size), size: size)
            .environment(\.layoutDirection, .leftToRight)
            .allowsHitTesting(false)
    }
}
