import SwiftUI

/// The verso's lit stone (#1146 §Verso), 150 pt wide when large, in its rings:
/// stack D's `SpineStone` layers at the verso's size, at rest. Drawn at its own
/// width: the vector stone is painted at the size it is shown, so a scale would blur it.
struct VersoStone: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    let palette: EmotionPalette?
    let seed: UInt32
    /// The stone's size; nil keeps the verso's (`CardLayout.versoStoneSize`).
    var size: CGSize?
    /// False draws the stone bare, without its rings (the pebble block's hollow).
    var rings = true

    private var sizeGroup: ValenceSizeGroup { valence.sizeGroup }

    var body: some View {
        let frame = StoneMotion.Frame()
        let stone = size ?? CardLayout.versoStoneSize(sizeGroup)
        // Fitted to the verso's size: the Spine's geometry is in its own points.
        let geometry = StoneRingGeometry.forStone(valence, in: stone)
        let reach = (StoneMotion.Wave.reach[sizeGroup] ?? 5.6) * stone.width / SpineLayout.stoneWidth(sizeGroup)
        return ZStack {
            if let geometry, rings {
                StoneRings(geometry: geometry, stone: stone, scale: frame.rings, still: frame.stillRings)
                if !frame.waves.isEmpty {
                    StoneRipple(geometry: geometry, stone: stone, waves: frame.waves, reach: reach)
                }
            }
            PebbleStoneView(valence: valence, glyph: glyph, palette: palette, seed: seed)
                .frame(width: stone.width, height: stone.height)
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
