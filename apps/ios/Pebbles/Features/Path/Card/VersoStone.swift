import SwiftUI

/// The stone the pebble block rests in its hollow, bare: stack D's
/// `SpineStone` layers at rest, without the rings or the ripple. Drawn at its own
/// width: its picture is made at the size it is shown, so a scale would blur it.
struct VersoStone: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    let families: [String]
    let pebbleId: UUID
    /// The stone's size; nil keeps the pebble block's (`CardLayout.versoStoneSize`).
    var size: CGSize?

    private var sizeGroup: ValenceSizeGroup { valence.sizeGroup }

    var body: some View {
        let frame = StoneMotion.Frame()
        let stone = size ?? CardLayout.versoStoneSize(sizeGroup)
        // Fitted to the stone's size: the Spine's geometry is in its own points.
        let geometry = StoneRingGeometry.forStone(valence, in: stone)
        return ZStack {
            PebbleStoneView.opened(inputs: StoneInputs(pebbleId: pebbleId, valence: valence, glyph: glyph,
                                                       families: families, size: stone), size: stone)
                .scaleEffect(frame.dip)
            if let geometry {
                StoneGlint(outline: geometry.outline, stone: stone, frame: frame,
                           strength: StoneGlintInk.strength(valence.polarity))
                    .scaleEffect(frame.dip)
            }
        }
        .frame(width: stone.width, height: stone.height)
    }
}
