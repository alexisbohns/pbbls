import CoreGraphics
import Foundation

extension EmotionPaletteService {
    /// The families a stone wears, the main emotion's first. An emotion without
    /// a palette is left out, as the web does: with none left the stone is grey.
    func families(main: EmotionRef?, second: EmotionRef?) -> [String] {
        [main, second].compactMap { emotion in emotion.flatMap { family(for: $0.id) } }
    }

    func families(of pebble: MomentSummary.PebbleSummary) -> [String] {
        families(main: pebble.emotion, second: pebble.secondaryEmotion)
    }

    func families(of pebble: MomentDetail.Pebble) -> [String] {
        families(main: pebble.emotion, second: pebble.secondaryEmotion)
    }
}

extension StoneInputs {
    /// What `displayed` says of a stone shown at `size`: its longest side, in whole points.
    static func displayed(in size: CGSize) -> Int { Int(max(size.width, size.height).rounded()) }

    /// `size` is the size the stone is really shown at.
    init(pebble: MomentSummary.PebbleSummary, families: [String], size: CGSize) {
        self.init(pebbleId: pebble.id, positiveness: pebble.positiveness, intensity: pebble.intensity,
                  glyph: pebble.glyph, families: families, size: size)
    }

    /// `size` is the size the stone is really shown at.
    init(pebble: MomentDetail.Pebble, families: [String], size: CGSize) {
        self.init(pebbleId: pebble.id, positiveness: pebble.positiveness, intensity: pebble.intensity,
                  glyph: pebble.glyph, families: families, size: size)
    }

    /// For the views that carry a valence in place of the pebble.
    init(pebbleId: UUID, valence: Valence, glyph: PebbleGlyph?, families: [String], size: CGSize) {
        self.init(pebbleId: pebbleId, positiveness: valence.positiveness, intensity: valence.intensity,
                  glyph: glyph, families: families, size: size)
    }

    private init(pebbleId: UUID, positiveness: Int, intensity: Int, glyph: PebbleGlyph?, families: [String],
                 size: CGSize) {
        self.init(positiveness: positiveness, intensity: intensity, families: families, strokes: glyph?.strokes,
                  pebbleId: pebbleId, displayed: Self.displayed(in: size))
    }
}
