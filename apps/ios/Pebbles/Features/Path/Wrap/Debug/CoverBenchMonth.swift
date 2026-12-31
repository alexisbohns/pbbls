#if DEBUG
import Foundation

/// A month made up for the cover's bench: October 2026, its stones and its people.
struct CoverBenchMonth {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups

    /// The approved pictures' month of 24 (`packages/cloth/golden/ring.json`, "type"): day of the month, from 1,
    /// and intensity.
    private static let approved: [(Int, Int)] = [
        (1, 3), (5, 3), (5, 2), (6, 2), (6, 3), (7, 1), (7, 1), (8, 3), (9, 2), (10, 2), (11, 2), (11, 1), (13, 1),
        (15, 2), (18, 1), (19, 1), (21, 2), (21, 2), (24, 1), (26, 2), (27, 1), (29, 2), (30, 2), (31, 3)
    ]

    /// Who the month is shared with.
    enum Names: String, CaseIterable {
        case usual
        /// Five long names that leave no more than the least gap between two, on the cards of 351 and of 369.
        case full351, full369
        /// Names left to the font, among sewn ones.
        case scripts

        func list(_ people: Int) -> [String] {
            switch self {
            case .usual: CoverBenchMonth.usual[people] ?? []
            case .full351: ["Alexandre", "Maximilienne", "Charlotte", "Sébastien", "Mathilde"]
            case .full369: ["Alexandre", "Marguerite", "Sébastien", "Jean-Pierre", "Anne-Sophie"]
            case .scripts: ["Mara", "李娜", "Elio", "محمد", "Zoé"]
            }
        }
    }

    private static let usual = [
        1: ["Mara"], 3: ["Mara", "Elio", "Jules"], 5: ["Mara", "Elio", "Jules", "Inès", "Zoé"],
        9: ["Maximilienne", "Grand-Maman", "Jean-Baptiste", "Elio", "Jules", "Inès", "Béa", "Bruno", "Zoé"]
    ]

    /// The Spine fixture's drawings, for the stones and the people alike.
    private static let drawings = SpineFixtureMarks.strokes.sorted { $0.key < $1.key }.map(\.value)

    private static let families = ["joy", "peace", "pride", "sadness", "anger", "fear", "shame"]

    init(people: Int, pebbles: Int, loaded: Bool, named: Names = .usual) {
        // Days as the cover counts them, from 0.
        let shape: [(day: Int, intensity: Int)] = switch pebbles {
        case 1: [(day: 6, intensity: 3)]
        case 24: Self.approved.map { (day: $0.0 - 1, intensity: $0.1) }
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
            soulsInOrder: souls, soulsByPresence: souls)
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
        let names = named.list(people)
        let at = { (id: String) in souls.firstIndex(of: id) }
        lookups.soulName = { at($0).flatMap { names.indices.contains($0) ? names[$0] : nil } }
        lookups.soulGlyph = { at($0).map(Self.strokes) }
        self.lookups = lookups
    }

    private static func id(_ at: Int) -> String {
        "00000000-0000-4000-8000-" + String(format: "%012d", at)
    }

    private static func strokes(_ at: Int) -> [GlyphStroke] {
        drawings[at % drawings.count]
    }

    private static func moment(_ at: Int, _ cover: CoverPebble) -> MomentSummary {
        let momentId = UUID(uuidString: cover.momentId) ?? UUID()
        // An id of its own, as since moments and pebbles parted.
        let id = UUID(uuidString: "10000000" + cover.momentId.dropFirst(8)) ?? UUID()
        let positiveness = cover.polarity == .highlight ? 1 : cover.polarity == .lowlight ? -1 : 0
        let pebble = MomentSummary.PebbleSummary(
            id: id, intensity: cover.intensity, positiveness: positiveness, visibility: .private, emotion: nil,
            glyph: PebbleGlyph(id: id, name: nil, strokes: strokes(at), viewBox: "0 0 200 200",
                               source: nil),
            souls: [])
        return MomentSummary(
            id: momentId, name: nil, happenedAt: .distantPast, createdAt: .distantPast, firstSnapPath: nil,
            pebble: pebble)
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
