import Foundation
@testable import Pebbles

/// Emotions and domains by slug, with ids that stay the same from one test to the next.
enum SentenceFixtures {
    static let emojis: [String: String] = [
        "joyful": "😄", "happy": "😊", "amused": "😆", "amazed": "🤩", "excited": "🎉", "passionate": "❤️‍🔥",
        "proud": "🥹", "confident": "😌", "brave": "🦁", "grateful": "🙏", "calm": "🌊", "peaceful": "🕊️",
        "surprised": "😮", "hopeful": "🌱", "relieved": "😮‍💨", "satisfied": "☺️", "content": "🙂",
        "worried": "😟", "scared": "😨", "stressed": "😣", "anxious": "😰", "overwhelmed": "😵",
        "angry": "😠", "frustrated": "😤", "annoyed": "😒", "irritated": "😑", "jealous": "😾", "disgusted": "🤢",
        "ashamed": "😳", "guilty": "😔", "embarrassed": "🫣", "indifferent": "😐", "sad": "😢", "lonely": "🥺",
        "disappointed": "😞", "discouraged": "😩", "drained": "🥱", "hopeless": "🖤"
    ]

    /// Primary, secondary, light, surface, dark, shaded: the seeded palettes' shape.
    private static let palettes: [String: [String]] = [
        "joy": ["#B8860BFF", "#E8B923FF", "#FFF4D6FF", "#E8B9231A", "#5C4306FF", "#8A6508FF"],
        "pride": ["#A6558CFF", "#D98BC0FF", "#FBE9F5FF", "#D98BC01A", "#532A46FF", "#7C4069FF"],
        "peace": ["#3E8E7EFF", "#7CC4B5FF", "#E2F4F0FF", "#7CC4B51A", "#1F473FFF", "#2E6A5EFF"],
        "fear": ["#6B5CA5FF", "#A79BD8FF", "#ECE8F8FF", "#A79BD81A", "#352E52FF", "#50457BFF"],
        "anger": ["#C0503AFF", "#E88D7AFF", "#FCE7E2FF", "#E88D7A1A", "#60281DFF", "#903C2BFF"],
        "shame": ["#77726AFF", "#B5AFA5FF", "#F0EDE8FF", "#B5AFA51A", "#3B3935FF", "#59554FFF"],
        "sadness": ["#3F72A6FF", "#84AED6FF", "#E3EEF8FF", "#84AED61A", "#1F3953FF", "#2F557CFF"]
    ]

    static func id(_ slug: String) -> UUID {
        let hash = slug.utf8.reduce(UInt64(14_695_981_039_346_656_037)) { ($0 ^ UInt64($1)) &* 1_099_511_628_211 }
        let hex = String(repeating: "0", count: 16) + String(hash, radix: 16)
        return UUID(uuidString: "00000000-0000-4000-8000-\(hex.suffix(12))") ?? UUID()
    }

    static func emotion(_ slug: String, family: String, name: String? = nil) -> EmotionWithPalette {
        let hex = palettes[family] ?? Array(repeating: "#777777FF", count: 6)
        let row: [String: String] = [
            "id": id(slug).uuidString, "slug": slug, "name": name ?? slug.capitalized, "emoji": emojis[slug] ?? "🙂",
            "category_id": id(family).uuidString, "category_slug": family, "category_name": family.capitalized,
            "primary_color": hex[0], "secondary_color": hex[1], "light_color": hex[2],
            "surface_color": hex[3], "dark_color": hex[4], "shaded_color": hex[5]
        ]
        do {
            return try JSONDecoder().decode(EmotionWithPalette.self, from: JSONEncoder().encode(row))
        } catch {
            preconditionFailure("the emotion fixture no longer decodes: \(error)")
        }
    }

    static var emotions: [EmotionWithPalette] {
        SentenceChoices.emotionFamilies.flatMap { family, slugs in slugs.map { emotion($0, family: family) } }
    }

    static func domain(_ slug: String) -> Domain {
        Domain(id: id(slug), slug: slug, name: slug.capitalized, label: "", strokes: nil, viewBox: nil)
    }

    static var domains: [Domain] { ReferenceSlugs.domains.map(domain) }
}
