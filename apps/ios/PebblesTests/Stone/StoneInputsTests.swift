import Foundation
import Testing
@testable import Pebbles

/// What a pebble's stone is made from, as the web's `pebbleInputs`.
@Suite("Stone inputs from a pebble")
@MainActor
struct StoneInputsTests {
    private let joy = EmotionRef(id: UUID(), slug: "joyful", name: "Joy")
    private let calm = EmotionRef(id: UUID(), slug: "serene", name: "Serene")
    private let unknown = EmotionRef(id: UUID(), slug: "newer", name: "Newer")
    private let glyph = PebbleGlyph(id: UUID(), name: "Leaf",
                                    strokes: [GlyphStroke(d: "M0,0 L1,1", width: 6)],
                                    viewBox: "0 0 200 200", source: .domain)

    /// Joy and calm have a palette; `unknown` has none.
    private func palettes() throws -> EmotionPaletteService {
        let rows = try [(joy, "joy"), (calm, "peace")].map { emotion, category in
            try JSONDecoder().decode(EmotionWithPalette.self, from: Data("""
            {"id": "\(emotion.id.uuidString)", "slug": "\(emotion.slug)", "name": "\(emotion.name)", "emoji": "x",
             "category_id": "\(UUID().uuidString)", "category_slug": "\(category)", "category_name": "\(category)",
             "primary_color": "#7B5E99FF", "secondary_color": "#AE91CCFF", "light_color": "#F2EFF5FF",
             "surface_color": "#7B5E991A", "dark_color": "#3D2E4CFF", "shaded_color": "#5C4673FF"}
            """.utf8))
        }
        let service = EmotionPaletteService(client: SupabaseService().client)
        service.replace(rows: rows)
        return service
    }

    private func summary(_ emotion: EmotionRef?, _ second: EmotionRef?) -> MomentSummary.PebbleSummary {
        MomentSummary.PebbleSummary(id: UUID(), intensity: 3, positiveness: -1, visibility: .private,
                                    emotion: emotion, glyph: glyph, souls: [], secondaryEmotion: second)
    }

    private func detail(_ emotion: EmotionRef, _ second: EmotionRef?) -> MomentDetail.Pebble {
        MomentDetail.Pebble(id: UUID(), intensity: 1, positiveness: 1, visibility: .private, emotion: emotion,
                            glyph: nil, domains: [], souls: [], collections: [], secondaryEmotion: second)
    }

    @Test("a family is the category slug, nil for an emotion with no palette")
    func family() throws {
        let palettes = try palettes()
        #expect(palettes.family(for: joy.id) == "joy")
        #expect(palettes.family(for: unknown.id) == nil)
    }

    @Test("families are the main then the second, for both kinds of pebble")
    func order() throws {
        let palettes = try palettes()
        #expect(palettes.families(of: summary(joy, calm)) == ["joy", "peace"])
        #expect(palettes.families(of: summary(calm, joy)) == ["peace", "joy"])
        #expect(palettes.families(of: detail(joy, calm)) == ["joy", "peace"])
    }

    @Test("an unknown or missing emotion is left out")
    func leftOut() throws {
        let palettes = try palettes()
        #expect(palettes.families(of: summary(joy, unknown)) == ["joy"])
        #expect(palettes.families(of: summary(unknown, calm)) == ["peace"])
        #expect(palettes.families(of: summary(nil, nil)) == [])
        #expect(palettes.families(of: detail(unknown, nil)) == [])
        #expect(palettes.families(main: joy, second: nil) == ["joy"])
    }

    @Test("a summary pebble gives its id, valence, sign and shown size")
    func fromSummary() {
        let pebble = summary(joy, calm)
        let inputs = StoneInputs(pebble: pebble, families: ["joy", "peace"], displayed: 55.5)
        #expect(inputs.pebbleId == pebble.id)
        #expect(inputs.positiveness == -1 && inputs.intensity == 3)
        #expect(inputs.families == ["joy", "peace"])
        #expect(inputs.strokes == glyph.strokes)
        #expect(inputs.displayed == 56)
    }

    @Test("a detail pebble without a sign has no strokes")
    func fromDetail() {
        let pebble = detail(joy, nil)
        let inputs = StoneInputs(pebble: pebble, families: ["joy"], displayed: 40.4)
        #expect(inputs.pebbleId == pebble.id)
        #expect(inputs.positiveness == 1 && inputs.intensity == 1)
        #expect(inputs.strokes == nil)
        #expect(inputs.displayed == 40)
    }
}
