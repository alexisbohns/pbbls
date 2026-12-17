import Foundation
import Testing
@testable import Pebbles

/// The models' names as the picker shows them (stack 3, Decision 14).
@Suite("Moment object names")
struct MomentObjectNamesTests {

    private static func english(_ resource: LocalizedStringResource) -> String {
        var resource = resource
        resource.locale = Locale(identifier: "en")
        return String(localized: resource)
    }

    /// The key's value in a language's `.lproj` inside the app bundle (the test host).
    private static func value(_ resource: LocalizedStringResource, language: String) -> String {
        guard let path = Bundle.main.path(forResource: language, ofType: "lproj"),
              let bundle = Bundle(path: path) else { return "__NO_BUNDLE__" }
        return bundle.localizedString(forKey: resource.key, value: "__MISSING__", table: nil)
    }

    @Test("every registered slug has a name")
    func everyRegisteredSlugHasAName() {
        for type in MomentObjects.all {
            let name = Self.english(MomentObjectNames.name(for: type.slug))
            #expect(!name.isEmpty, "\(type.slug)")
            if type.slug != CassetteObject.slug {
                #expect(name != type.slug, "\(type.slug)")
            }
        }
    }

    @Test("the names, in English and in French", arguments: [
        ("classic", "Classic", "Classique"), ("instant", "Instant", "Instantané"),
        ("old-print", "Old print", "Vieux tirage"), ("tag", "Tag", "Étiquette"),
        ("telegram", "Telegram", "Télégramme"), ("cassette", "Cassette", "Cassette")
    ])
    // swiftlint:disable:next large_tuple
    func names(_ row: (String, String, String)) {
        let name = MomentObjectNames.name(for: row.0)
        #expect(Self.value(name, language: "en") == row.1)
        #expect(Self.value(name, language: "fr") == row.2)
    }

    @Test("an unknown slug is named Classic")
    func unknownIsClassic() {
        #expect(MomentObjectNames.name(for: "future-model").key == "Classic")
    }
}
