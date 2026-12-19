import SwiftUI

/// A day's start on the Path without the rail (#1796 D3, D10): the weekday then
/// the day's numeral on one baseline at the page's leading margin, and on a
/// still day the still word after " · " ("mar. 8 · calme"). No hairline, no tab:
/// the objects under it carry the day. VoiceOver reads it as `DaySeam` does, one
/// heading ("Monday, October 5") with *still* as its value. Its pad under it is
/// the row's (`SpineWeekRows.linePad`); it grows with Dynamic Type and wraps.
struct DayLine: View {
    let date: Date
    let isStill: Bool

    private var calendar: Calendar { SpineCalendar.current }
    /// Copy reads the app's language; dates add the device's hour cycle and region.
    private var locale: Locale { SpineStrings.appLocale }
    private var dateLocale: Locale { SpineStrings.dateLocale }

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.legibilityWeight) private var legibilityWeight

    var body: some View {
        // One concatenated text, so a large size wraps the line as one paragraph.
        label
            .lineSpacing(SpineType.resolve(.dayNumeral, dynamicTypeSize: dynamicTypeSize,
                                           legibilityWeight: legibilityWeight).lineSpacing)
            .padding(.horizontal, SpineLayout.Open.margin)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: SpineDates.longDay(date, calendar: calendar, locale: dateLocale)))
            .accessibilityValue(isStill ? SpineCopy.still(locale: locale) : "")
            .accessibilityAddTraits(.isHeader)
    }

    private var label: Text {
        let weekday = Text(verbatim: SpineDates.shortWeekday(date, calendar: calendar, locale: dateLocale) + " ")
            .spineSpan(.dayWeekday, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
        let numeral = Text(verbatim: "\(calendar.component(.day, from: date))")
            .spineSpan(.dayNumeral, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
            .foregroundStyle(Color.pebbles.onSurface)
        guard isStill else { return weekday + numeral }
        let still = Text(verbatim: " · " + SpineCopy.still(locale: locale))
            .spineSpan(.still, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
            .foregroundStyle(Color.pebbles.outline)
        return weekday + numeral + still
    }
}
