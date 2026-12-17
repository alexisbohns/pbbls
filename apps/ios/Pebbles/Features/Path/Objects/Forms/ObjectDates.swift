import SwiftUI

/// Where every moment object's dates come from (#1751): one locale and one
/// zone for the printed dates (a film edge, a stamp, a postmark) and the
/// VoiceOver sentence alike.
///
/// - The locale is the app's date locale (`SpineStrings.dateLocale`: the
///   app's language with the device's region and hour cycle), unless the
///   environment pins another (`objectDateLocale`, references only).
/// - The zone is the environment's (`\.timeZone`), which in the app is the
///   device's, as `SpineCalendar.current` reads it; references pin it.
///
/// A model prints its dates once in `init`, from `locale` and `calendar`
/// (the app's), and asks `reprinted` in its body: the value made in `init`
/// comes back as is unless the environment pins another locale or zone, so
/// the app never formats a date twice.
enum ObjectDates {
    /// The locale a model prints its dates with in `init`.
    static var locale: Locale { SpineStrings.dateLocale }
    /// The calendar a model prints its dates with in `init`: the device's zone.
    static var calendar: Calendar { SpineCalendar.current }

    /// `printed`, made in `init` from `locale` and `calendar`, or made again by
    /// `make` when the environment pins another date locale or zone.
    static func reprinted<Value>(_ printed: Value, pinned: Locale?, timeZone: TimeZone,
                                 _ make: (_ calendar: Calendar, _ locale: Locale) -> Value) -> Value {
        guard pinned != nil || timeZone.identifier != TimeZone.current.identifier else { return printed }
        var calendar = SpineCalendar.current
        calendar.timeZone = timeZone
        return make(calendar, pinned ?? locale)
    }
}

/// The date locale moment objects print in when a reference pins one (the
/// `achievementsDateLocale` pattern); nil in the app, which prints in
/// `SpineStrings.dateLocale` (`ObjectDates`).
private struct ObjectDateLocaleKey: EnvironmentKey {
    static let defaultValue: Locale? = nil
}

extension EnvironmentValues {
    var objectDateLocale: Locale? {
        get { self[ObjectDateLocaleKey.self] }
        set { self[ObjectDateLocaleKey.self] = newValue }
    }
}
