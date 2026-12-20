import Foundation
import Testing
@testable import Pebbles

@Suite("Polarity words")
struct PolarityWordsTests {
    private func fr(_ resource: LocalizedStringResource) -> String {
        var copy = resource
        copy.locale = Locale(identifier: "fr")
        return String(localized: copy)
    }

    private func en(_ resource: LocalizedStringResource) -> String {
        var copy = resource
        copy.locale = Locale(identifier: "en")
        return String(localized: copy)
    }

    @Test func axisLabels() {
        #expect(ValencePolarity.allCases.map { en($0.axisLabel) } == ["Negative", "Neutral", "Positive"])
        #expect(ValencePolarity.allCases.map { fr($0.axisLabel) } == ["Négatif", "Neutre", "Positif"])
    }

    @Test func headlineWord() {
        #expect(fr(Valence.highlightLarge.headline.word) == "Positif")
        #expect(fr(Valence.lowlightSmall.headline.word) == "Négatif")
    }

    @Test func optionLabels() {
        #expect(fr(Valence.lowlightMedium.label) == "Négatif · moyen")
        #expect(fr(Valence.highlightSmall.label) == "Positif · petit")
        #expect(en(Valence.highlightLarge.label) == "Positive — large")
        #expect(en(Valence.lowlightSmall.label) == "Negative — small")
    }

    @Test func noOldWordLeft() throws {
        // Every value of every catalog entry, both languages, minus the photo filter's "Highlights".
        let words = ["Temps fort", "Creux", "Highlight", "Lowlight", "temps fort", "creux", "highlight", "lowlight"]
        let values = try CatalogValues.all(excludingKeys: ["Highlights"])
        #expect(!values.isEmpty)
        for value in values {
            #expect(!words.contains { value.contains($0) }, "an old polarity word survives in: \(value)")
        }
    }
}

/// Every `en` and `fr` value in `Localizable.xcstrings`, plural and device variations included.
/// Read from the source file, as `SpineStringsTests` does.
enum CatalogValues {
    static func all(excludingKeys excluded: Set<String>) throws -> [String] {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("Pebbles/Resources/Localizable.xcstrings")
        let root = try #require(try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let strings = try #require(root["strings"] as? [String: Any])
        var found: [String] = []
        for (key, entry) in strings where !excluded.contains(key) {
            let localizations = (entry as? [String: Any])?["localizations"] as? [String: Any] ?? [:]
            for locale in ["en", "fr"] {
                if let localization = localizations[locale] { collect(localization, into: &found) }
            }
        }
        return found
    }

    private static func collect(_ node: Any, into found: inout [String]) {
        if let dictionary = node as? [String: Any] {
            if let value = dictionary["value"] as? String { found.append(value) }
            for child in dictionary.values { collect(child, into: &found) }
        } else if let array = node as? [Any] {
            for child in array { collect(child, into: &found) }
        }
    }
}
