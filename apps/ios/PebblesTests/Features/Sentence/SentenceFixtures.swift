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

    /// Primary, secondary, light, surface, dark, shaded: the web's `CATEGORY_PALETTES`.
    private static let palettes: [String: [String]] = [
        "fear": ["#7B5E99FF", "#AE91CCFF", "#F2EFF5FF", "#7B5E991A", "#19131FFF", "#56426BFF"],
        "sadness": ["#59658AFF", "#8C98BDFF", "#EEF0F3FF", "#59658A1A", "#12141CFF", "#3E4761FF"],
        "pride": ["#A9478AFF", "#EA91CEFF", "#F6EDF3FF", "#A9478A1A", "#220E1CFF", "#763261FF"],
        "joy": ["#A15C08FF", "#CF8C39FF", "#FAF6EAFF", "#A15C081A", "#201202FF", "#714006FF"],
        "peace": ["#487C5AFF", "#80BF96FF", "#EDF2EEFF", "#487C5A1A", "#0E1912FF", "#32573FFF"],
        "anger": ["#8E4242FF", "#C17575FF", "#F4ECECFF", "#8E42421A", "#1C0D0DFF", "#632E2EFF"],
        "shame": ["#868686FF", "#B9B9B9FF", "#F3F3F3FF", "#8686861A", "#1B1B1BFF", "#5E5E5EFF"]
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
