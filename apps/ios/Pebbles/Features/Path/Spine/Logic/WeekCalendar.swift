import Foundation

/// One day of the week calendar (#1796 D6): the band of seven stones under the
/// week's line on the Path without the rail. `id` is `index`, 0 Monday.
struct WeekCalendarCell: Identifiable, Equatable {
    enum State: Equatable {
        /// A day after today that the week skips: drawn as an outline, not a button.
        case future
        /// A past or current day with no moment.
        case still
        /// A day with moments: its top stone and how many moments it holds.
        case marked(top: MomentSummary, count: Int)
    }

    let index: Int
    let date: Date
    let state: State
    /// Completed moments only.
    let pebbles: Int
    let isReading: Bool

    var id: Int { index }

    /// The day row a tap scrolls to (D8), the same id in both layouts.
    var target: String? {
        if case .future = state { return nil }
        return "seam-\(index)"
    }

    /// The count badge: none under 2, the count to 9, then "9+".
    var badge: String? {
        guard case let .marked(_, count) = state, count >= 2 else { return nil }
        return count > 9 ? "9+" : "\(count)"
    }
}

/// The week calendar's cells, pure (#1796 D6, D7). A day's top stone is its
/// most intense pebble, ties kept in reading order; a bare moment never beats
/// a pebble, and a day of bare moments shows its first.
enum WeekCalendar {
    static func cells(
        weekStart: Date, days: [SpineDay<MomentSummary>], readingDay: Int?, calendar: Calendar
    ) -> [WeekCalendarCell] {
        let reading = readingDay ?? days.first?.index
        let byIndex = Dictionary(days.map { ($0.index, $0) }, uniquingKeysWith: { first, _ in first })
        return (0..<7).map { index in
            guard let day = byIndex[index] else {
                return WeekCalendarCell(index: index, date: LocalDays.adding(index, to: weekStart, calendar: calendar),
                                        state: .future, pebbles: 0, isReading: index == reading)
            }
            let state: WeekCalendarCell.State
            if let top = top(of: day.moments) {
                state = .marked(top: top, count: day.moments.count)
            } else {
                state = .still
            }
            return WeekCalendarCell(index: index, date: day.date, state: state,
                                    pebbles: day.moments.filter(\.isCompleted).count, isReading: index == reading)
        }
    }

    /// The first pebble of highest intensity, else the first moment.
    private static func top(of moments: [MomentSummary]) -> MomentSummary? {
        var best: MomentSummary?
        for moment in moments {
            guard let intensity = moment.pebble?.intensity else { continue }
            if let current = best?.pebble?.intensity, current >= intensity { continue }
            best = moment
        }
        return best ?? moments.first
    }
}
