import Foundation

/// The held card's dates (#1146 §Recto), formatted with an explicit calendar
/// and locale so tests pin them; views pass `SpineCalendar.current` and
/// `SpineStrings.dateLocale` (the app language with the device's hour cycle
/// and region, as the Spine's seams and cards do). iOS's `MomentDetail` has no zone of its own, so
/// "the moment's zone" is the device's, as on the Spine.
enum CardDateline {
    /// The opened page's header: "Sam. 12 déc. 2026 · 20:30". The weekday and
    /// month abbreviated, the day and year, " · ", then the short time, the
    /// first letter capitalised in `locale` (French abbreviates in lowercase).
    static func header(_ date: Date, calendar: Calendar, locale: Locale) -> String {
        var day = Date.FormatStyle.dateTime.weekday(.abbreviated).day().month(.abbreviated).year()
        day.calendar = gregorian(in: calendar)
        day.timeZone = calendar.timeZone
        day.locale = locale
        let line = date.formatted(day) + " · " + headerTime(date, calendar: calendar, locale: locale)
        return line.prefix(1).capitalized(with: locale) + line.dropFirst()
    }

    /// What VoiceOver reads for the header's date: the full weekday, the day, the
    /// full month and the year the screen shows, then the time, joined as the
    /// locale joins them ("Saturday, 12 December 2026 at 20:30").
    static func spokenHeader(_ date: Date, calendar: Calendar, locale: Locale) -> String {
        var style = Date.FormatStyle(date: .complete, time: .shortened)
        style.calendar = gregorian(in: calendar)
        style.timeZone = calendar.timeZone
        style.locale = locale
        return date.formatted(style)
    }

    /// The full weekday, the day and the month ("Sunday 11 October",
    /// "dimanche 11 octobre") and the short time, as two parts. No screen reads
    /// it any more: the date moved into the header, which prints `header` and
    /// speaks `spokenHeader`.
    static func kicker(_ date: Date, calendar: Calendar, locale: Locale) -> (day: String, time: String) {
        var day = Date.FormatStyle.dateTime.weekday(.wide).day().month(.wide)
        day.calendar = gregorian(in: calendar)
        day.timeZone = calendar.timeZone
        day.locale = locale
        return (date.formatted(day), time(date, calendar: calendar, locale: locale))
    }

    /// The header's time: the locale's clock, its hour always two digits ("04:30",
    /// as the objects' stamps print it, never "4:30").
    static func headerTime(_ date: Date, calendar: Calendar, locale: Locale) -> String {
        var style = Date.FormatStyle().hour(.twoDigits(amPM: .abbreviated)).minute(.twoDigits)
        style.calendar = gregorian(in: calendar)
        style.timeZone = calendar.timeZone
        style.locale = locale
        return date.formatted(style)
    }

    /// The locale's short time.
    static func time(_ date: Date, calendar: Calendar, locale: Locale) -> String {
        var style = Date.FormatStyle(date: .omitted, time: .shortened)
        style.calendar = gregorian(in: calendar)
        style.timeZone = calendar.timeZone
        style.locale = locale
        return date.formatted(style)
    }

    /// The Spine's calendar is ISO 8601 (Monday-first weeks), and ICU has no
    /// locale patterns for that calendar: a full date formatted on it falls back
    /// to root's "y MMMM d, EEEE" in every language. The same days and times in
    /// the same zone on the Gregorian calendar take the locale's own order.
    private static func gregorian(in calendar: Calendar) -> Calendar {
        var gregorian = Calendar(identifier: .gregorian)
        gregorian.timeZone = calendar.timeZone
        return gregorian
    }
}
