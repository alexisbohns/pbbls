#if DEBUG
import Foundation

/// A month made up for the cover's bench: October 2026, its stones and its people.
struct CoverBenchMonth {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups

    /// The approved pictures' month of 24 (`packages/cloth/golden/inputs.json`, `type`): day and intensity.
    private static let approved: [(Int, Int)] = [
        (1, 2), (3, 1), (5, 3), (5, 1), (5, 2), (6, 3), (7, 2), (9, 1), (9, 1), (12, 2), (13, 2), (13, 1), (15, 3),
        (17, 1), (19, 2), (20, 1), (20, 1), (22, 1), (22, 2), (24, 2), (25, 1), (27, 1), (31, 2), (31, 3)
    ]

    private static let names = [
        1: ["Mara"], 2: ["Mara", "Elio"], 3: ["Mara", "Elio", "Jules"],
        9: ["Maximilienne", "Grand-Maman", "Jean-Baptiste", "Elio", "Jules", "Inès", "Béa", "Bruno", "Zoé"]
    ]

    private static let drawings = [
        "M40 150 C60 40 140 40 160 150 M70 110 L130 110",
        "M30 160 L100 40 L170 160 M65 115 L135 115",
        "M100 30 C30 60 30 140 100 170 C170 140 170 60 100 30 M100 60 L100 140",
        "M40 60 C90 20 110 100 160 60 M40 130 C90 90 110 170 160 130"
    ]

    private static let families = ["joy", "peace", "pride", "sadness", "anger", "fear", "shame"]

    init(people: Int, pebbles: Int, loaded: Bool) {
        let shape: [(day: Int, intensity: Int)] = switch pebbles {
        case 1: [(day: 6, intensity: 3)]
        case 24: Self.approved.map { (day: $0.0, intensity: $0.1) }
        default: (0..<pebbles).map { (day: $0 * 31 / pebbles, intensity: [1, 2, 1, 3, 2][$0 % 5]) }
        }
        let made = shape.enumerated().map { at, pebble in
            (day: pebble.day, pebble: CoverPebble(
                momentId: Self.id(at), emotionId: "emotion-\(at % Self.families.count)", intensity: pebble.intensity,
                polarity: [.highlight, .highlight, .neutral, .lowlight][at % 4]))
        }
        let souls = (0..<people).map { "soul-\($0)" }
        cover = MonthCover(
            days: Set(made.map(\.day)).sorted().map { day in
                CoverDay(day: day, pebbles: made.filter { $0.day == day }.map(\.pebble))
            },
            soulsInOrder: souls, soulsByPresence: souls, inks: [], papers: [])
        wrap = MonthWrap(
            month: CalendarMonth(year: 2026, month: 10), daysInMonth: 31, firstWeekday: 3, pebbles: pebbles,
            people: people, sections: [], cover: cover, weeks: nil, milestones: nil, persons: nil,
            previousMonth: nil, gem: nil, fineEmotions: nil, domains: nil, tone: nil, hours: nil)

        let moments = Dictionary(uniqueKeysWithValues: made.enumerated().map { at, entry in
            (entry.pebble.momentId, Self.moment(at, entry.pebble))
        })
        let emotions = Dictionary(uniqueKeysWithValues: Self.families.enumerated().compactMap { at, family in
            Self.emotion(family).map { ("emotion-\(at)", $0) }
        })
        var lookups = WrapLookups()
        lookups.emotion = { emotions[$0] }
        if loaded {
            lookups.moment = { moments[$0] }
            lookups.families = { moment in
                [Self.families[(Int(moment.id.uuidString.suffix(4)) ?? 0) % Self.families.count]]
            }
        }
        let names = Self.names[people] ?? []
        let at = { (id: String) in souls.firstIndex(of: id) }
        lookups.soulName = { at($0).flatMap { names.indices.contains($0) ? names[$0] : nil } }
        lookups.soulGlyph = { at($0).map { Self.strokes($0, width: 8) } }
        self.lookups = lookups
    }

    private static func id(_ at: Int) -> String {
        "00000000-0000-4000-8000-" + String(format: "%012d", at)
    }

    private static func strokes(_ at: Int, width: Double) -> [GlyphStroke] {
        [GlyphStroke(d: drawings[at % drawings.count], width: width)]
    }

    private static func moment(_ at: Int, _ cover: CoverPebble) -> MomentSummary {
        let id = UUID(uuidString: cover.momentId) ?? UUID()
        let positiveness = cover.polarity == .highlight ? 1 : cover.polarity == .lowlight ? -1 : 0
        let pebble = MomentSummary.PebbleSummary(
            id: id, intensity: cover.intensity, positiveness: positiveness, visibility: .private, emotion: nil,
            glyph: PebbleGlyph(id: id, name: nil, strokes: strokes(at, width: 6), viewBox: "0 0 200 200",
                               source: nil),
            souls: [])
        return MomentSummary(
            id: id, name: nil, happenedAt: .distantPast, createdAt: .distantPast, firstSnapPath: nil, pebble: pebble)
    }

    /// Only the family is read, to colour a stone whose moment is not loaded.
    private static func emotion(_ family: String) -> EmotionWithPalette? {
        let id = "00000000-0000-4000-8000-000000000000"
        let colours = ["primary", "secondary", "light", "surface", "dark", "shaded"]
            .map { "\"\($0)_color\":\"#888888\"" }.joined(separator: ",")
        let json = """
        {"id":"\(id)","slug":"\(family)","name":"\(family)","emoji":"","category_id":"\(id)",
        "category_slug":"\(family)","category_name":"\(family)",\(colours)}
        """
        return try? JSONDecoder().decode(EmotionWithPalette.self, from: Data(json.utf8))
    }
}
#endif
