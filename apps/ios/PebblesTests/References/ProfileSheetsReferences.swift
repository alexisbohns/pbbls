import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The Profile sheets that edit a soul, a collection or the account, each
    /// opened on fixture data. Captured from a real window (`renderHostedAndSave`).
    @Suite("Profile sheets references") @MainActor
    struct ProfileSheetsReferences {
        private static let autumnGlyph = """
            {"id": "55555555-5555-4555-8555-555555555501", "name": "Autumn",
             "strokes": [{"d": "M 20,100 Q 100,20 180,100", "width": 6}],
             "view_box": "0 0 200 200", "user_id": null}
            """

        private static let collection: Collection = {
            let json = """
                {"id": "55555555-5555-4555-8555-555555555502", "name": "Autumn evenings", "mode": "stack",
                 "glyph_id": "55555555-5555-4555-8555-555555555501", "glyph": \(autumnGlyph),
                 "pebble_count": [{"count": 7}]}
                """
            do {
                return try JSONDecoder().decode(Collection.self, from: Data(json.utf8))
            } catch {
                preconditionFailure("collection fixture does not decode: \(error)")
            }
        }()

        @Test(arguments: ReferenceScheme.allCases)
        func createSoul(scheme: ReferenceScheme) {
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(CreateSoulSheet(onCreated: { _ in })),
                                               named: "createSoul", config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func editSoul(scheme: ReferenceScheme) {
            let view = EditSoulSheet(original: SoulFixtures.soul("Théo", 33, 2), onSaved: {})
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(view), named: "editSoul",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func createCollection(scheme: ReferenceScheme) {
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(CreateCollectionSheet(onCreated: {})),
                                               named: "createCollection", config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func editCollection(scheme: ReferenceScheme) {
            let view = EditCollectionSheet(collection: Self.collection, onSaved: {})
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(view), named: "editCollection",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func settings(scheme: ReferenceScheme) {
            let view = SettingsSheet(initialDisplayName: "Mara", initialGlyphId: SoulFixtures.glyph.id,
                                     initialGlyphStrokes: SoulFixtures.glyph.strokes,
                                     email: "mara@example.com", onSaved: { _, _, _, _ in })
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(view), named: "settings",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func settingsPublicProfile(scheme: ReferenceScheme) {
            let view = SettingsSheet(initialDisplayName: "Mara", initialGlyphId: SoulFixtures.glyph.id,
                                     initialGlyphStrokes: SoulFixtures.glyph.strokes, initialHandle: "mara",
                                     initialPublicProfile: true, email: "mara@example.com",
                                     onSaved: { _, _, _, _ in })
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(view), named: "settingsPublicProfile",
                                               config: ReferenceConfig(scheme: scheme))
        }
    }
}
