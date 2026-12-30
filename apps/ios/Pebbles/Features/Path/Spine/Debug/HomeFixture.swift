#if DEBUG
import Foundation

/// The lab's and the references' Home (#1255): the harness's verbatim
/// `home-wraps.json` (embedded here; a test keeps it equal to the harness's
/// file), a catalog for the first five and the blue pebble, three guides, and
/// the fixture October's lookups giving the cover's ids faces. Three states:
/// a new user, a returning one, and one with the five done and the claim open.
@MainActor
enum HomeFixture {
    enum State: String, CaseIterable, Identifiable {
        case newUser = "new user", returning, claim
        var id: String { rawValue }
    }

    /// A Saturday evening in Paris, the greeting's clock (the c3 mock's, #1382).
    nonisolated static let clock: Date = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f.date(from: "2026-10-31T19:30:00+01:00") ?? .distantPast
    }()
    static let zone = TimeZone(identifier: "Europe/Paris")!
    static let liveMonth = CalendarMonth(year: 2026, month: 10)

    /// The live month the week columns draw: the harness's October.
    static var month: MonthWrap? { SpineFixtureMonth.october }

    /// The harness's months as `home_wraps` returned them (minified).
    static var wraps: HomeWraps? {
        try? WrapDecoding.decode(HomeWrapsPayload.self, from: Data(wrapsJSON.utf8)).model
    }

    /// The fixture October's faces for the cover's ids; blank when it fails to decode.
    static let lookups: WrapLookups =
        SpineFixtureMonth.october.map { SpineFixtureMonth.lookups($0) } ?? WrapLookups()

    private static let slugs = HomeChecklist.Task.allCases.map(\.slug) + [HomeChecklist.blueSlug]

    /// The first five and the blue pebble, with stable ids.
    static let catalog: [AchievementRecord] = slugs.enumerated().map { index, slug in
        AchievementRecord(
            id: UUID(uuidString: String(format: "00000000-0000-0000-0000-0000000000%02d", index + 1)) ?? UUID(),
            slug: slug,
            family: slug == HomeChecklist.blueSlug ? "first_five" : slug.replacingOccurrences(of: "-", with: "_"),
            threshold: nil, emotionId: nil, domainId: nil, sortOrder: index, glyphId: nil,
            karmaReward: 0, isActive: true,
            titleEn: nil, titleFr: nil, descriptionEn: nil, descriptionFr: nil
        )
    }

    /// Unlocks for `slugs`, each a day before the clock.
    static func unlocks(_ slugs: Set<String>) -> [AchievementUnlockRecord] {
        catalog.filter { slugs.contains($0.slug) }.map {
            AchievementUnlockRecord(achievementId: $0.id, unlockedAt: clock.addingTimeInterval(-86_400))
        }
    }

    static let guides: [Guide] = [
        Guide(id: UUID(uuidString: "00000000-0000-0000-0001-000000000001")!, slug: "stones", sortOrder: 1,
              illustration: .stones,
              titleEn: "Stones", titleFr: "Les pierres",
              summaryEn: "Nine shapes, by weight and light.", summaryFr: "Neuf formes, par poids et lumière.",
              bodyMdEn: "A pebble is a stone you set down for a moment that mattered.\n\n"
                  + "Its shape follows the moment's weight, its light follows how it felt.",
              bodyMdFr: "Un pebble est une pierre posée pour un moment qui a compté.\n\n"
                  + "Sa forme suit le poids du moment, sa lumière suit ce qu'il a fait ressentir."),
        Guide(id: UUID(uuidString: "00000000-0000-0000-0001-000000000002")!, slug: "emotions", sortOrder: 2,
              illustration: .emotions,
              titleEn: "Emotions", titleFr: "Les émotions",
              summaryEn: "Seven families, each with a colour.", summaryFr: "Sept familles, chacune sa couleur.",
              bodyMdEn: "Every pebble carries one emotion, from seven families.\n\n"
                  + "The family gives it its colour; the fine emotion gives it its name.",
              bodyMdFr: "Chaque pebble porte une émotion, parmi sept familles.\n\n"
                  + "La famille lui donne sa couleur ; l'émotion fine lui donne son nom."),
        Guide(id: UUID(uuidString: "00000000-0000-0000-0001-000000000003")!, slug: "souls", sortOrder: 3,
              illustration: .souls,
              titleEn: "Souls", titleFr: "Les âmes",
              summaryEn: "The people in your moments.", summaryFr: "Les personnes de tes moments.",
              bodyMdEn: "A soul is someone who was there.\n\n"
                  + "Name them once, and every moment you share lands on their page too.",
              bodyMdFr: "Une âme est quelqu'un qui était là.\n\n"
                  + "Nomme-la une fois, et chaque moment partagé se pose aussi sur sa page.")
    ]

    /// A loaded model for `state`, on the fixture's clock and zone.
    static func model(_ state: State) async -> HomeModel {
        let model = HomeModel()
        model.zone = zone
        let months: HomeWraps
        let unlocked: Set<String>
        switch state {
        case .newUser:
            months = HomeWraps(months: [])
            unlocked = []
        case .returning:
            months = wraps ?? HomeWraps(months: [])
            unlocked = Set(slugs)
        case .claim:
            months = wraps ?? HomeWraps(months: [])
            unlocked = Set(HomeChecklist.Task.allCases.map(\.slug))
        }
        model.service = HomeFixtureService(name: "Alexis", wraps: months, guides: guides, month: month)
        model.achievements = HomeFixtureAchievements(catalog: catalog, unlocks: unlocks(unlocked))
        await model.load()
        await model.loadMonth(liveMonth)
        return model
    }

    // swiftlint:disable line_length
    static let wrapsJSON = ##"""
{"months":[{"count":6,"cover":{"days":[{"day":0,"pebbles":[{"polarity":1,"intensity":2,"moment_id":"5c721749-a3f8-4f9c-9f2b-216cc13c8947","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":1,"pebbles":[{"polarity":1,"intensity":2,"moment_id":"f82a3bd0-241d-4a63-aa9d-6b652664e1b0","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":2,"pebbles":[{"polarity":1,"intensity":2,"moment_id":"4258cea8-bce8-47c8-aaa4-99df9ca561a8","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":3,"pebbles":[{"polarity":-1,"intensity":2,"moment_id":"89c5a35e-69a1-42a2-92ba-68c25e50fd9a","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":4,"pebbles":[{"polarity":0,"intensity":2,"moment_id":"77256f3b-9092-412e-a111-9c6e5880f0d9","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":5,"pebbles":[{"polarity":1,"intensity":2,"moment_id":"8b8b1240-b87f-46ac-860f-a89ff619cce1","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]}],"inks":["joy"],"papers":["bb427d8c-3597-4e94-b18b-acc3fea8d723","4f0f40fc-d7e6-372f-070b-44900032a23f","01e6e592-fed6-c8f3-c3ee-42e39d89d3a7"],"souls_in_order":["1b702358-115d-4093-9b75-394ea7fa6d11"],"souls_by_presence":["1b702358-115d-4093-9b75-394ea7fa6d11"]},"month":"2026-10-01","revealed_at":null},{"count":4,"cover":{"days":[{"day":2,"pebbles":[{"polarity":1,"intensity":2,"moment_id":"1c7d1cb8-2992-440d-8c80-7016bc05a05e","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":11,"pebbles":[{"polarity":0,"intensity":2,"moment_id":"afa2496f-36d9-4139-bb9b-3499e9550e67","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":19,"pebbles":[{"polarity":-1,"intensity":2,"moment_id":"5f551ffd-277a-49c9-b94f-3a1f4ffd3a05","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]},{"day":27,"pebbles":[{"polarity":1,"intensity":2,"moment_id":"c935356b-188c-4550-a0e8-6a97564a3595","emotion_id":"50a68890-f6bb-e67a-6655-e84ff0b71f49"}]}],"inks":["joy"],"papers":["bb427d8c-3597-4e94-b18b-acc3fea8d723","01e6e592-fed6-c8f3-c3ee-42e39d89d3a7"],"souls_in_order":["1b702358-115d-4093-9b75-394ea7fa6d11"],"souls_by_presence":["1b702358-115d-4093-9b75-394ea7fa6d11"]},"month":"2026-09-01","revealed_at":null}]}
"""##
    // swiftlint:enable line_length
}

/// Fixed answers for the Lab and the references; nothing reaches the server.
struct HomeFixtureService: HomeServicing {
    let name: String
    let wraps: HomeWraps
    let guides: [Guide]
    var month: MonthWrap?

    struct NoMonth: Error {}

    func displayName() async throws -> String? { name }
    func month(_ month: CalendarMonth, zone: TimeZone) async throws -> MonthWrap {
        guard let wrap = self.month else { throw NoMonth() }
        return wrap
    }
    func cachedMonth(_ month: CalendarMonth, zone: TimeZone) async -> MonthWrap? { self.month }
    func wraps(zone: TimeZone) async throws -> HomeWraps { wraps }
    func reveal(month: CalendarMonth, zone: TimeZone) async throws -> HomeReveal {
        HomeReveal(month: month, revealedAt: HomeFixture.clock)
    }
    func guides() async throws -> [Guide] { guides }
}

/// A fixed catalog and its unlocks; the claim grants nothing.
@MainActor
final class HomeFixtureAchievements: AchievementsProviding {
    let catalog: [AchievementRecord]
    let unlocks: [AchievementUnlockRecord]

    init(catalog: [AchievementRecord], unlocks: [AchievementUnlockRecord]) {
        self.catalog = catalog
        self.unlocks = unlocks
    }

    func checkIgnoringFailure() async {}
    func loadCatalog() async throws -> [AchievementRecord] { catalog }
    func loadUnlocks() async throws -> [AchievementUnlockRecord] { unlocks }
    func claimBluePebble() async throws -> [AchievementCheckResult] { [] }
}
#endif
