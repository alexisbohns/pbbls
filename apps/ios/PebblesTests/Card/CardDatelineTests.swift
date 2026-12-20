import Foundation
import Testing
@testable import Pebbles

/// The opened page's header date, the bare page's kicker and the short time,
/// in the device's zone.
@Suite("CardDateline")
struct CardDatelineTests {
    private func paris() throws -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "Europe/Paris"))
        return calendar
    }

    private let saturday = ISO8601Flexible.parse("2026-12-12T19:30:00Z")

    @Test("the header, in French: the short weekday capitalised, the day, the short month, the year, the time")
    func headerFrench() throws {
        #expect(CardDateline.header(try #require(saturday), calendar: try paris(), locale: Locale(identifier: "fr_FR"))
            == "Sam. 12 déc. 2026 · 20:30")
    }

    // The English string is what this ICU prints for these styles (2026-12-19), pinned.
    @Test("the header, in British English")
    func headerEnglish() throws {
        #expect(CardDateline.header(try #require(saturday), calendar: try paris(), locale: Locale(identifier: "en_GB"))
            == "Sat, 12 Dec 2026 · 20:30")
    }

    // What this ICU prints for these styles (2026-12-20), pinned.
    @Test("the spoken header, in British English: the full weekday and month, the year, the time")
    func spokenHeaderEnglish() throws {
        let spoken = CardDateline.spokenHeader(
            try #require(saturday), calendar: try paris(), locale: Locale(identifier: "en_GB"))
        #expect(spoken == "Saturday, 12 December 2026 at 20:30")
    }

    @Test("the spoken header, in French")
    func spokenHeaderFrench() throws {
        let spoken = CardDateline.spokenHeader(
            try #require(saturday), calendar: try paris(), locale: Locale(identifier: "fr_FR"))
        #expect(spoken == "samedi 12 décembre 2026 à 20:30")
    }

    private let dawn = ISO8601Flexible.parse("2026-11-12T03:30:00Z")

    @Test("the header's hour keeps two digits before ten, as the stamps do")
    func headerTwoDigitHour() throws {
        let date = try #require(dawn)
        #expect(CardDateline.header(date, calendar: try paris(), locale: Locale(identifier: "fr_FR"))
            == "Jeu. 12 nov. 2026 · 04:30")
        #expect(CardDateline.header(date, calendar: try paris(), locale: Locale(identifier: "en_GB"))
            == "Thu, 12 Nov 2026 · 04:30")
    }

    @Test("the Spine's ISO 8601 calendar keeps the locale's order (ICU has no patterns for it)")
    func headerIsoCalendar() throws {
        var iso = Calendar(identifier: .iso8601)
        iso.timeZone = try #require(TimeZone(identifier: "Europe/Paris"))
        #expect(CardDateline.header(try #require(saturday), calendar: iso, locale: Locale(identifier: "fr_FR"))
            == "Sam. 12 déc. 2026 · 20:30")
    }

    @Test("the zone decides the hour: the same instant in New York is the afternoon")
    func headerZone() throws {
        var newYork = Calendar(identifier: .gregorian)
        newYork.timeZone = try #require(TimeZone(identifier: "America/New_York"))
        #expect(CardDateline.header(try #require(saturday), calendar: newYork, locale: Locale(identifier: "fr_FR"))
            == "Sam. 12 déc. 2026 · 14:30")
    }
}
