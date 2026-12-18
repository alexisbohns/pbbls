import Foundation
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
    }

    @Test("a feed context defaults to the rail")
    func contextDefaultsToRail() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        #expect(SpineFixtureWeek.context(model, page: page).layout == .rail)
        #expect(SpineFixtureWeek.context(model, page: page, layout: .open).layout == .open)
    }

    /// Part D (Decision 11): a device with no stored value reads the open layout.
    @Test("the default is the open layout")
    func defaultIsOpen() {
        #expect(PathLayout.fallback == .open)
    }

    /// A value this build does not know (a passe-partout from a later build) reads as open.
    @Test("an unknown stored value falls back to open")
    func unknownStoredValueFallsBack() {
        #expect((PathLayout(rawValue: "frames") ?? .fallback) == .open)
    }

    @Test("the titles are localised in en and fr")
    func titlesLocalised() {
        let english = Locale(identifier: "en")
        let french = Locale(identifier: "fr")
        #expect(resolve(PathLayout.rail.title, locale: english) == "With the rail")
        #expect(resolve(PathLayout.open.title, locale: english) == "Without the rail")
        #expect(resolve(PathLayout.rail.title, locale: french) == "Avec le rail")
        #expect(resolve(PathLayout.open.title, locale: french) == "Sans rail")
    }

    private func resolve(_ resource: LocalizedStringResource, locale: Locale) -> String {
        var copy = resource
        copy.locale = locale
        return String(localized: copy)
    }
}
