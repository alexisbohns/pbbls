import Foundation

/// The finished stone the success step shows: the saved pebble's, at the hero's size and
/// at the size it lands. The same inputs Path builds, so both show one stone.
struct SuccessStone: Equatable {
    let size: ValenceSizeGroup
    let hero: StoneInputs
    let landing: StoneInputs
    /// The lift shadow's shape. It takes the outline only: any palette but none does.
    let shadow: LitStoneSpec

    init(pebbleId: UUID, valence: Valence, glyph: PebbleGlyph?, families: [String]) {
        size = valence.sizeGroup
        func inputs(_ box: CGSize) -> StoneInputs {
            StoneInputs(pebbleId: pebbleId, valence: valence, glyph: glyph, families: families, size: box)
        }
        hero = inputs(StoneCeremonyLayout.heroSize(valence.sizeGroup))
        landing = inputs(StoneCeremonyLayout.landingSize(valence.sizeGroup))
        shadow = LitStoneSpec(size: valence.sizeGroup, polarity: valence.polarity, palette: .brand,
                              glyph: nil, seed: StableHash.seed(pebbleId), night: false, flat: false)
    }

    /// The material to have ready while the flow goes on: nil until the valence and the
    /// emotion are chosen, and before the palettes can name the family.
    @MainActor
    static func material(valence: Valence?, emotionId: UUID?, secondId: UUID?,
                         palettes: EmotionPaletteService) -> StoneInputs? {
        guard let valence, let emotionId, palettes.hasLoaded else { return nil }
        return StoneInputs.kind(positiveness: valence.positiveness, intensity: valence.intensity,
                                families: palettes.families(ids: [emotionId, secondId]))
    }
}
