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

    @Test("before the palettes, an emotion's family is not known, which is not the same as none")
    func notLoadedYet() {
        let palettes = EmotionPaletteService(client: SupabaseService().client)
        #expect(palettes.families(of: summary(joy, calm)) == [StoneInputs.unloadedFamily])
        #expect(palettes.families(ids: [joy.id]) == [StoneInputs.unloadedFamily])
        #expect(palettes.families(of: summary(nil, nil)) == [])
    }

    @Test("a summary pebble gives its id, valence, sign and shown size")
    func fromSummary() {
        let pebble = summary(joy, calm)
        let inputs = StoneInputs(pebble: pebble, families: ["joy", "peace"],
                                 size: CGSize(width: 55.5, height: 45))
        #expect(inputs.pebbleId == pebble.id)
        #expect(inputs.positiveness == -1 && inputs.intensity == 3)
        #expect(inputs.families == ["joy", "peace"])
        #expect(inputs.strokes == glyph.strokes)
        #expect(inputs.displayed == 56)
    }

    @Test("a detail pebble without a sign has no strokes")
    func fromDetail() {
        let pebble = detail(joy, nil)
        let inputs = StoneInputs(pebble: pebble, families: ["joy"], size: CGSize(width: 34, height: 40.4))
        #expect(inputs.pebbleId == pebble.id)
        #expect(inputs.positiveness == 1 && inputs.intensity == 1)
        #expect(inputs.strokes == nil)
        #expect(inputs.displayed == 40)
    }

    @Test("displayed is the longest side of the size shown, in whole points", arguments: [
        (CGSize(width: 34, height: 27.2), 34), (CGSize(width: 54, height: 64.5), 65), (CGSize(width: 55.4, height: 9),
                                                                                       55)
    ])
    func displayed(size: CGSize, points: Int) {
        #expect(StoneInputs.displayed(in: size) == points)
    }

    @Test("a valence gives the same stone as the pebble it came from")
    func fromValence() {
        let pebble = summary(joy, calm)
        let size = CGSize(width: 44, height: 40)
        #expect(StoneInputs(pebbleId: pebble.id, valence: pebble.valence, glyph: pebble.glyph, families: ["joy"],
                            size: size)
            == StoneInputs(pebble: pebble, families: ["joy"], size: size))
    }

    @Test("the hosts' families are the main emotion's then the second's")
    func hostLookups() throws {
        let palettes = try palettes()
        let pebble = summary(calm, joy)
        let moment = MomentSummary(id: UUID(), name: "m", happenedAt: .now, createdAt: .now, firstSnapPath: nil,
                                   pebble: pebble)
        let bare = MomentSummary(id: UUID(), name: "b", happenedAt: .now, createdAt: .now, firstSnapPath: nil,
                                 pebble: nil)
        let lookups = HomeLookups.make(palettes: palettes, refs: ReferenceDataService(client: SupabaseService().client))
        #expect(lookups.families(moment) == ["peace", "joy"])
        #expect(lookups.families(bare) == [])
    }

    @Test("the fixture week's context carries families to the Spine")
    func fixtureFamilies() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let context = SpineFixtureWeek.context(model, page: page)
        let pebbles = SpineFixtureWeek.moments.filter { $0.pebble?.emotion != nil }
        #expect(!pebbles.isEmpty)
        for moment in pebbles { #expect(context.families(moment).count >= 1) }
    }

    @Test("a list row shows its stone at 56 points")
    func rowSize() {
        #expect(PebbleRow.stoneSize == CGSize(width: 56, height: 56))
        #expect(StoneInputs.displayed(in: PebbleRow.stoneSize) == 56)
    }
}
