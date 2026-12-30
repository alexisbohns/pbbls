import Foundation

/// What VoiceOver says of the month's cover, whose cloth and sand say nothing themselves.
extension WrapCopy {
    /// What VoiceOver says for the cover's ring: "October 2026. Twenty-four pebbles, six people."
    static func coverSpoken(_ wrap: MonthWrap, locale: Locale) -> String {
        let counts = line(pebbles: wrap.pebbles, people: wrap.people, live: false, hasMoments: true, locale: locale)
        return "\(monthName(wrap.month, locale: locale)) \(wrap.month.year). \(counts)"
    }

    /// And for its band: "With Mara, Alexandre and Grand-Maman", each name whole.
    static func withPeople(_ names: [String], locale: Locale) -> String {
        SpineStrings.format("path.month.withPeople", locale: locale, and(names, locale: locale))
    }
}
