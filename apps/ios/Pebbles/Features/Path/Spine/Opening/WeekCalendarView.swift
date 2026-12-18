import SwiftUI

/// The week calendar (#1796 D5–D10): under the week's line on the Path without
/// the rail, a band of seven cells, Monday first, each a fixed seventh. A day
/// with moments shows its top stone (and a count badge from 2), a still day a
/// dashed circle, a day after today the same circle at 40 % and no button. The
/// reading day carries the contents list's dot under its number. A tap on a
/// drawn day asks the page to scroll to that day's row (`onGo(index)`).
///
/// Weight: the seals are `CalendarStone`s compared by value, so a reading-day
/// change while scrolling redraws the dot and never the seven stones.
struct WeekCalendarView: View {
    let cells: [WeekCalendarCell]
    let palette: (MomentSummary) -> EmotionPalette?
    let onGo: (Int) -> Void

    private typealias Band = SpineLayout.Calendar

    private var locale: Locale { SpineStrings.appLocale }
    private var calendar: Calendar { SpineCalendar.current }

    var body: some View {
        HStack(spacing: 0) {
            ForEach(cells) { cell in
                cellView(cell)
                    .frame(maxWidth: .infinity)
            }
        }
        // A cell's width is fixed (D10): past the first accessibility size its
        // text stops growing, the large content viewer carrying the rest.
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .padding(.vertical, Band.padY)
        .padding(.horizontal, Band.padX)
        .background(Color.pebbles.surfaceContainerLow, in: RoundedRectangle(cornerRadius: Band.corner))
        .padding(.horizontal, Band.inset)
        .padding(.top, Band.top)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text(verbatim: SpineCopy.calendarA11y(locale: locale)))
    }

    @ViewBuilder
    private func cellView(_ cell: WeekCalendarCell) -> some View {
        let label = accessibilityLabel(cell)
        if cell.target == nil {
            face(cell)
                .opacity(Band.futureOpacity)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text(verbatim: label))
                .accessibilityShowsLargeContentViewer { Text(verbatim: label) }
        } else {
            Button { onGo(cell.index) } label: {
                face(cell).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: label))
            .accessibilityHint(Text(verbatim: SpineCopy.calendarHint(locale: locale)))
            .accessibilityShowsLargeContentViewer { Text(verbatim: label) }
        }
    }

    private func face(_ cell: WeekCalendarCell) -> some View {
        VStack(spacing: 0) {
            stoneBox(cell)
            Text(verbatim: SpineDates.narrowWeekday(cell.date, calendar: calendar, locale: locale)
                .lowercased(with: locale))
                .spineType(.dayLetter)
                .foregroundStyle(Color.pebbles.outline)
                .padding(.top, Band.initialGap)
            Text(verbatim: "\(calendar.component(.day, from: cell.date))")
                .spineType(.contentsTime)
                .foregroundStyle(Color.pebbles.onSurface)
                .padding(.top, Band.numberGap)
            // Every cell keeps the dot's room, so the band's cells share one height.
            Circle()
                .fill(cell.isReading ? Color.pebbles.onSurface : Color.clear)
                .frame(width: SpineLayout.readingDot, height: SpineLayout.readingDot)
                .padding(.top, Band.dotGap)
        }
        .frame(maxWidth: .infinity)
    }

    private func stoneBox(_ cell: WeekCalendarCell) -> some View {
        ZStack {
            switch cell.state {
            case let .marked(top, _):
                CalendarStone(moment: top,
                              palette: SpineColors.palette(palette(top), isBlank: top.pebble == nil))
                    .equatable()
            case .still, .future:
                Circle()
                    .strokeBorder(Color.pebbles.outlineVariant,
                                  style: StrokeStyle(lineWidth: 1, dash: Band.emptyDash))
                    .frame(width: Band.empty, height: Band.empty)
            }
        }
        .frame(width: Band.box, height: Band.box)
        .overlay(alignment: .topTrailing) {
            if let badge = cell.badge {
                Text(verbatim: badge)
                    .spineType(.contentsTime)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .padding(.horizontal, 4)
                    .background(Color.pebbles.surface, in: Capsule())
                    .scaleEffect(Band.badgeScale)
                    .fixedSize()
                    // Outward from the box's trailing corner; SwiftUI mirrors the offset in right-to-left.
                    .offset(Band.badgeOffset)
            }
        }
    }

    private func accessibilityLabel(_ cell: WeekCalendarCell) -> String {
        var emotion: String?
        if case let .marked(top, _) = cell.state {
            emotion = top.pebble?.emotion?.localizedName.lowercased(with: locale)
        }
        return SpineCopy.calendarDay(cell, emotion: emotion, calendar: calendar, locale: locale,
                                     dateLocale: SpineStrings.dateLocale)
    }
}

/// A cell's seal, compared by value so SwiftUI redraws it only when its stone changes.
private struct CalendarStone: View, Equatable {
    let moment: MomentSummary
    let palette: StonePalette

    var body: some View {
        StoneSeal(moment: moment, palette: palette, size: .contents)
    }
}
