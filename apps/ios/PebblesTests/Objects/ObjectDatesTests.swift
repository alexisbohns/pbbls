import Foundation
import Testing
@testable import Pebbles

/// #1751: every moment object prints its dates from one source, the app's
/// date locale in the environment's zone, made once in `init`.
@Suite("Object dates")
struct ObjectDatesTests {
    private static let date = Date(timeIntervalSince1970: 1_783_802_400)

    @Test("the app's own locale and zone keep the date printed in init")
    func appKeepsThePrintedValue() {
        var made = 0
        let printed = ObjectDates.reprinted("printed", pinned: nil, timeZone: .current) { _, _ in
            made += 1
            return "again"
        }
        #expect(printed == "printed")
        #expect(made == 0)
    }

    @Test("a pinned locale or another zone prints the date again, in them")
    func pinPrintsAgain() throws {
        let american = SpineStrings.dateLocale(app: Locale(identifier: "en"), device: Locale(identifier: "en_US"))
        let tokyo = try #require(TimeZone(identifier: "Asia/Tokyo"))
        let zone = TimeZone.current.identifier == tokyo.identifier ? try #require(TimeZone(identifier: "UTC")) : tokyo
        let pinned = ObjectDates.reprinted("printed", pinned: american, timeZone: .current) { calendar, locale in
            SpineDates.time(Self.date, calendar: calendar, locale: locale)
        }
        #expect(pinned.contains("AM") || pinned.contains("PM"))
        let zoned = ObjectDates.reprinted(("printed", ""), pinned: nil, timeZone: zone) { calendar, locale in
            ("again", calendar.timeZone.identifier + "|" + locale.identifier)
        }
        #expect(zoned.0 == "again")
        #expect(zoned.1 == zone.identifier + "|" + ObjectDates.locale.identifier)
    }
}
