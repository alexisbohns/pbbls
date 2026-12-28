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
    /// `displayed` is the longest side the stone is shown at, in points.
    init(pebble: MomentSummary.PebbleSummary, families: [String], displayed: CGFloat) {
        self.init(pebbleId: pebble.id, positiveness: pebble.positiveness, intensity: pebble.intensity,
                  glyph: pebble.glyph, families: families, displayed: displayed)
    }

    /// `displayed` is the longest side the stone is shown at, in points.
    init(pebble: MomentDetail.Pebble, families: [String], displayed: CGFloat) {
        self.init(pebbleId: pebble.id, positiveness: pebble.positiveness, intensity: pebble.intensity,
                  glyph: pebble.glyph, families: families, displayed: displayed)
    }

    private init(pebbleId: UUID, positiveness: Int, intensity: Int, glyph: PebbleGlyph?, families: [String],
                 displayed: CGFloat) {
        self.init(positiveness: positiveness, intensity: intensity, families: families, strokes: glyph?.strokes,
                  pebbleId: pebbleId, displayed: Int(displayed.rounded()))
    }
}
