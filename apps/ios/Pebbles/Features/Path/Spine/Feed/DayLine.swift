import SwiftUI

/// A day's start on the Path without the rail (#1796 D3, D10): a tag centred
/// in the column, in the material chosen in Settings (`DayTagStyle`): the
/// weekday and the day's numeral ("lundi 14"), and on a still day the still
/// word with it. No hairline: the objects under it carry the day. VoiceOver
/// reads it as `DaySeam` does, one heading ("Monday, October 5") with *still*
/// as its value; the tag itself is decoration. Its pad under it is the row's
/// (`SpineWeekRows.linePad`); it grows with Dynamic Type.
struct DayLine: View {
    let date: Date
    let isStill: Bool

    @AppStorage(DayTagStyle.storageKey) private var style = DayTagStyle.fallback

    private var calendar: Calendar { SpineCalendar.current }
    /// Copy reads the app's language; dates add the device's hour cycle and region.
    private var locale: Locale { SpineStrings.appLocale }
    private var dateLocale: Locale { SpineStrings.dateLocale }

    var body: some View {
        DayTag(style: style, date: date, still: isStill ? SpineCopy.still(locale: locale) : nil)
            .padding(.horizontal, SpineLayout.Open.margin)
            .frame(maxWidth: .infinity, alignment: .center)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: SpineDates.longDay(date, calendar: calendar, locale: dateLocale)))
            .accessibilityValue(isStill ? SpineCopy.still(locale: locale) : "")
            .accessibilityAddTraits(.isHeader)
    }
}
