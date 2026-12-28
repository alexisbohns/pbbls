import Foundation
import Testing
@testable import Pebbles

@Suite("Success stone")
@MainActor
struct SuccessStoneTests {

    private let joy = EmotionRef(id: UUID(), slug: "joy", name: "Joy")
    private let calm = EmotionRef(id: UUID(), slug: "calm", name: "Calm")
    private let glyph = PebbleGlyph(id: UUID(), name: nil,
                                    strokes: [GlyphStroke(d: "M 40 100 L 160 100", width: 6)],
                                    viewBox: "0 0 200 200", source: nil)

    private func palettes() throws -> EmotionPaletteService {
        let rows = try [(joy, "joy_family"), (calm, "calm_family")].map { emotion, family in
            try JSONDecoder().decode(EmotionWithPalette.self, from: Data("""
                {"id":"\(emotion.id.uuidString)","slug":"\(emotion.slug)","name":"\(emotion.name)",
                 "emoji":"x","category_id":"\(UUID().uuidString)","category_slug":"\(family)",
                 "category_name":"c","primary_color":"#111111","secondary_color":"#222222",
                 "light_color":"#333333","surface_color":"#444444","dark_color":"#555555",
                 "shaded_color":"#666666"}
                """.utf8))
        }
        let service = EmotionPaletteService(client: SupabaseService().client)
        service.replace(rows: rows)
        return service
    }

    @Test("the success stone is made of what Path makes the same pebble of")
    func sameInputsAsPath() throws {
        let palettes = try palettes()
        let pebble = MomentSummary.PebbleSummary(
            id: UUID(), intensity: 3, positiveness: 1, visibility: .secret, emotion: joy, glyph: glyph,
            souls: [], secondaryEmotion: calm)
        let stone = SuccessStone(pebbleId: pebble.id, valence: pebble.valence, glyph: glyph,
                                 families: palettes.families(ids: [joy.id, calm.id]))
        let hero = StoneCeremonyLayout.heroSize(pebble.valence.sizeGroup)
        let landing = StoneCeremonyLayout.landingSize(pebble.valence.sizeGroup)

        #expect(stone.hero == StoneInputs(pebble: pebble, families: palettes.families(of: pebble), size: hero))
        #expect(stone.landing == StoneInputs(pebble: pebble, families: palettes.families(of: pebble),
                                             size: landing))
    }

    @Test("the second emotion is kept unless it becomes the main one, as the server does")
    func secondEmotionRule() {
        let content = CompletingContent(description: nil, photoPath: nil, hasVoice: false, secondEmotion: calm)

        #expect(content.keptSecond(main: joy.id) == calm)
        #expect(content.keptSecond(main: calm.id) == nil)
        #expect(CompletingContent(description: nil, photoPath: nil, hasVoice: false).keptSecond(main: joy.id) == nil)
    }

    @Test("the flow's row carries the second emotion it kept")
    func snapshotCarriesTheSecond() {
        let content = CompletingContent(description: nil, photoPath: nil, hasVoice: false, secondEmotion: calm)
        var draft = CompleteDraft()
        draft.emotionId = joy.id
        let row = { (draft: CompleteDraft) in
            MomentSummary(completing: content, id: UUID(), name: nil, happenedAt: .now, draft: draft,
                          result: nil, emotion: nil, souls: [], skin: nil)
        }

        #expect(row(draft).pebble?.secondaryEmotion == calm)
        draft.emotionId = calm.id
        #expect(row(draft).pebble?.secondaryEmotion == nil)
    }

    @Test("the material is named once the valence and the emotion are both chosen")
    func materialWaitsForTheChoices() throws {
        let palettes = try palettes()
        let material = { (valence: Valence?, emotion: UUID?) in
            SuccessStone.material(valence: valence, emotionId: emotion, secondId: self.calm.id, palettes: palettes)
        }

        #expect(material(nil, joy.id) == nil)
        #expect(material(.highlightMedium, nil) == nil)
        #expect(material(.highlightMedium, joy.id) == StoneInputs.kind(
            positiveness: Valence.highlightMedium.positiveness, intensity: Valence.highlightMedium.intensity,
            families: ["joy_family", "calm_family"]))
    }
}
