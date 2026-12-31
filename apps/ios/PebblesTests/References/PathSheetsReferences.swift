import SwiftUI
import Testing
@testable import Pebbles

private struct EmotionCategoryFixture {
    let slug: String, hex: String, light: String, dark: String
}

extension References {
    /// The Path's edit sheets, opened on the held card's fixtures: the emotion
    /// picker, Edit pebble, and Edit moment. Captured from a real window
    /// (`renderHostedAndSave`).
    @Suite("Path sheets references") @MainActor
    struct PathSheetsReferences {
        private static let categories = [
            EmotionCategoryFixture(slug: "peace", hex: "#4F9D8CFF", light: "#D9EFEAFF", dark: "#1D4A41FF"),
            EmotionCategoryFixture(slug: "fear", hex: "#7B5E99FF", light: "#EAE1F2FF", dark: "#3B2A52FF"),
            EmotionCategoryFixture(slug: "joy", hex: "#E8A23AFF", light: "#FBE7C2FF", dark: "#5C3A0EFF"),
            EmotionCategoryFixture(slug: "anger", hex: "#C4572AFF", light: "#F5D9CCFF", dark: "#5A2410FF"),
            EmotionCategoryFixture(slug: "pride", hex: "#4A78B8FF", light: "#DCE7F5FF", dark: "#1B2F4DFF"),
            EmotionCategoryFixture(slug: "shame", hex: "#A8587AFF", light: "#F2D9E3FF", dark: "#52203AFF"),
            EmotionCategoryFixture(slug: "sadness", hex: "#5B6E8CFF", light: "#DDE2EBFF", dark: "#232C3DFF")
        ]

        private static let names: [String: [String]] = [
            "peace": ["calm", "peaceful", "content"], "fear": ["scared", "anxious", "worried"],
            "joy": ["happy", "joyful", "grateful", "excited"], "anger": ["angry", "annoyed"],
            "pride": ["proud", "confident"], "shame": ["ashamed", "embarrassed"],
            "sadness": ["sad", "lonely", "disappointed"]
        ]

        /// Decoded from the view's wire shape, `v_emotions_with_palette`, as the app does.
        static let emotions: [EmotionWithPalette] = {
            var rows: [String] = []
            var next = 100
            for (index, category) in categories.enumerated() {
                for slug in names[category.slug] ?? [] {
                    next += 1
                    // The held card's pebble feels "joy", by this id.
                    let id = slug == "joyful" ? "22222222-2222-4222-8222-222222222222" : "\(ScreenHost.uuid(next))"
                    rows.append("""
                        {"id": "\(id)", "slug": "\(slug)", "name": "\(slug.capitalized)",
                         "emoji": "🙂", "category_id": "\(ScreenHost.uuid(index + 1))",
                         "category_slug": "\(category.slug)", "category_name": "\(category.slug.capitalized)",
                         "primary_color": "\(category.hex)", "secondary_color": "\(category.hex)",
                         "light_color": "\(category.light)", "surface_color": "\(category.hex)",
                         "dark_color": "\(category.dark)", "shaded_color": "\(category.dark)"}
                        """)
                }
            }
            do {
                let json = "[\(rows.joined(separator: ","))]"
                return try JSONDecoder().decode([EmotionWithPalette].self, from: Data(json.utf8))
            } catch {
                preconditionFailure("emotion fixture does not decode: \(error)")
            }
        }()

        @Test(arguments: ReferenceScheme.allCases)
        func editMoment(scheme: ReferenceScheme) {
            let view = EditMomentSheet(detail: HeldCardFixtures.f3, onSaved: {}, onUnsure: {})
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(view), named: "editMoment",
                                               config: ReferenceConfig(scheme: scheme))
        }
    }
}
