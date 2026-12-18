import Testing
@testable import Pebbles

/// The Path's layout value (part 2 stack 4, part A): its stored values are a
/// device setting, so they never change, and every existing caller stays on the rail.
@Suite("PathLayout")
@MainActor
struct PathLayoutTests {
    @Test("the stored values and key are stable")
    func storedValuesAreStable() {
        #expect(PathLayout.rail.rawValue == "rail")
        #expect(PathLayout.open.rawValue == "open")
        #expect(PathLayout.storageKey == "path.layout")
        #expect(PathLayout.fallback == .rail)
    }

    @Test("a feed context defaults to the rail")
    func contextDefaultsToRail() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        #expect(SpineFixtureWeek.context(model, page: page).layout == .rail)
        #expect(SpineFixtureWeek.context(model, page: page, layout: .open).layout == .open)
    }
}
