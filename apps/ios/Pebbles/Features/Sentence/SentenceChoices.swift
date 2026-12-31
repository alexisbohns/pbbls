import Foundation

/// What the sentence's last two questions offer (spec F18 to F20): ten emotions, ten domains, and the
/// full lists behind "All". By slug, the tables of the web and Android. An emotion or a domain unknown
/// to this build is in the full lists only, by name.
enum SentenceChoices {

    // MARK: Emotions

    /// Each family's emotions in the order the grid uses (spec appendix), not by translated name.
    static let emotionFamilies: [String: [String]] = [
        "joy": ["joyful", "happy", "amused", "amazed", "excited", "passionate"],
        "pride": ["proud", "confident", "brave"],
        "peace": ["grateful", "calm", "peaceful", "surprised", "hopeful", "relieved", "satisfied", "content"],
        "fear": ["worried", "scared", "stressed", "anxious", "overwhelmed"],
        "anger": ["angry", "frustrated", "annoyed", "irritated", "jealous", "disgusted"],
        "shame": ["ashamed", "guilty", "embarrassed", "indifferent"],
        "sadness": ["sad", "lonely", "disappointed", "discouraged", "drained", "hopeless"]
    ]

    /// How many of each of the four nearest families.
    private static let quotas = [4, 3, 2, 1]

    /// The cells a small family leaves empty come last, filled from the same four in order.
    static func tenEmotions(intensity: Int, positiveness: Int) -> [String] {
        let valence = Valence.from(positiveness: positiveness, intensity: intensity)
        let families = zip(EmotionCategoryOrdering.order(for: valence), quotas).map { family, quota in
            (slugs: emotionFamilies[family] ?? [], quota: quota)
        }
        let first = families.flatMap { $0.slugs.prefix($0.quota) }
        let spare = families.flatMap { $0.slugs.dropFirst($0.quota) }
        return Array((first + spare).prefix(10))
    }

    struct EmotionSection: Identifiable {
        let family: String
        /// Never empty.
        let rows: [EmotionWithPalette]
        var id: String { family }
    }

    /// The full list: families in the order for these answers, emotions in the appendix's.
    /// An unknown emotion ends its family, an unknown family the list.
    static func emotionSections(_ rows: [EmotionWithPalette], valence: Valence?,
                                name: (EmotionWithPalette) -> String) -> [EmotionSection] {
        let order = EmotionCategoryOrdering.order(for: valence)
        let byFamily = Dictionary(grouping: rows, by: \.categorySlug)
        let unknown = byFamily.keys.filter { !order.contains($0) }.sorted()
        return (order + unknown).compactMap { family in
            guard let members = byFamily[family] else { return nil }
            let slugs = emotionFamilies[family] ?? []
            let ranked = members.map { (row: $0, rank: slugs.firstIndex(of: $0.slug) ?? slugs.count, name: name($0)) }
            return EmotionSection(family: family, rows: ranked.sorted {
                $0.rank == $1.rank ? $0.name.localizedStandardCompare($1.name) == .orderedAscending : $0.rank < $1.rank
            }.map(\.row))
        }
    }

    /// The list's search, on the names shown, ignoring case and accents. Nothing asked finds nothing.
    static func search(_ rows: [EmotionWithPalette], for query: String,
                       name: (EmotionWithPalette) -> String) -> [EmotionWithPalette] {
        let wanted = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !wanted.isEmpty else { return [] }
        return rows.filter { name($0).range(of: wanted, options: [.caseInsensitive, .diacriticInsensitive]) != nil }
    }

    // MARK: Domains

    static func tenDomains(withPeople: Bool) -> [String] {
        withPeople
            ? ["friends", "family", "partner", "dating", "community", "hobbies", "travel", "work", "health", "selfcare"]
            : ["work", "hobbies", "health", "selfcare", "fitness", "travel", "tasks", "identity", "friends", "family"]
    }

    enum DomainGroupKind { case people, own, days, world }

    struct DomainGroup: Equatable {
        let kind: DomainGroupKind
        let slugs: [String]
    }

    private static let people = DomainGroup(
        kind: .people, slugs: ["friends", "family", "partner", "dating", "community"])
    private static let others = [
        DomainGroup(kind: .own, slugs: ["health", "selfcare", "fitness", "identity", "spirituality"]),
        DomainGroup(kind: .days, slugs: ["work", "hobbies", "education", "tasks", "money"]),
        DomainGroup(kind: .world, slugs: ["travel", "weather", "currentevents"])
    ]

    /// "My people" first when someone is noted, last otherwise.
    static func domainGroups(withPeople: Bool) -> [DomainGroup] {
        withPeople ? [people] + others : others + [people]
    }

    /// The domains no group holds: the list's last group.
    static func otherDomains(_ rows: [Domain], name: (Domain) -> String) -> [Domain] {
        let grouped = Set(domainGroups(withPeople: true).flatMap(\.slugs))
        return rows.filter { !grouped.contains($0.slug) }
            .sorted { name($0).localizedStandardCompare(name($1)) == .orderedAscending }
    }

    // MARK: Cells

    /// The ten as shown: a pick that is not among them takes one of the last unpicked cells.
    static func cells(_ ten: [String], picked: [String]) -> [String] {
        var cells = ten
        let outsiders = picked.filter { !ten.contains($0) }
        let free = cells.indices.filter { !picked.contains(cells[$0]) }
        for (cell, slug) in zip(free.suffix(outsiders.count), outsiders) { cells[cell] = slug }
        return cells
    }

    /// The cells on screen: they stay where they are, one just cleared included, until the ten
    /// they started from change.
    struct ShownCells: Equatable {
        private var ten: [String]
        private(set) var cells: [String]

        init(_ ten: [String], picked: [String]) {
            self.ten = ten
            cells = SentenceChoices.cells(ten, picked: picked)
        }

        mutating func update(_ ten: [String], picked: [String]) {
            cells = SentenceChoices.cells(self.ten == ten ? cells : ten, picked: picked)
            self.ten = ten
        }
    }
}
