import Foundation
import Testing
@testable import Pebbles

/// #1751: the pebble's postmark strikes its date in the reader's date locale,
/// lays its ring out once per name and language, and rings an emotionless
/// pebble with separators only.
@Suite("Pebble postmark")
@MainActor
struct PebblePostmarkTests {
    private static let paris = TimeZone(identifier: "Europe/Paris") ?? .gmt
    /// Saturday 11 July 2026, 22:40 in Paris.
    private static let date: Date = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = paris
        return calendar.date(from: DateComponents(year: 2026, month: 7, day: 11, hour: 22, minute: 40))
            ?? .distantPast
    }()

    @Test("an American reader reads month first, on a twelve-hour clock")
    func americanStamp() {
        let locale = SpineStrings.dateLocale(app: Locale(identifier: "en"), device: Locale(identifier: "en_US"))
        let stamp = PebblePostmark.stamp(Self.date, timeZone: Self.paris, locale: locale)
        #expect(stamp.date == "07/11/26")
        #expect(stamp.time.hasPrefix("10:40"))
        #expect(stamp.time.contains("PM"))
    }

    @Test("a French reader reads day first, on a twenty-four-hour clock")
    func frenchStamp() {
        let locale = SpineStrings.dateLocale(app: Locale(identifier: "fr"), device: Locale(identifier: "fr_FR"))
        let stamp = PebblePostmark.stamp(Self.date, timeZone: Self.paris, locale: locale)
        #expect(stamp.date == "11/07/26")
        #expect(stamp.time == "22:40")
    }

    @Test("the ring is laid out once per name and language")
    func ringIsMemoised() {
        let en = Locale(identifier: "en")
        let first = PebblePostmark.ring("Joyful", locale: en)
        let held = PebblePostmark.ringMemoCount
        let second = PebblePostmark.ring("Joyful", locale: en)
        #expect(first.glyphs == second.glyphs)
        #expect(first.baseline == second.baseline)
        // The second call finds the first's layout: nothing is added.
        #expect(PebblePostmark.ringMemoCount == held)
        #expect(held >= 1)
        #expect(held <= 32)
    }

    @Test("a pebble with no emotion rings separators only")
    func emptyNameRingsSeparators() {
        let en = Locale(identifier: "en")
        let ring = PostmarkRing.layout(name: "", diameter: CardLayout.postmarkDiameter, locale: en)
        #expect(!ring.glyphs.contains { $0.character.isLetter })
        #expect(ring.glyphs.allSatisfy { RingFits.separator.contains($0.character) })
        #expect(PebblePostmark.ring("", locale: en).glyphs == ring.glyphs)
    }
}
