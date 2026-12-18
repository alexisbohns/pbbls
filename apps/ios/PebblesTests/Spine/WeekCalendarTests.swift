import Foundation
import Testing
@testable import Pebbles

/// The week calendar's cells (#1796, Decisions 6, 7, 9): seven, Monday first; a
/// day's top stone is its most intense pebble, a bare moment never beats a
/// pebble, the badge shows from 2 and caps at "9+", days the builder skips are
/// future, and each cell names itself for VoiceOver.
@Suite("Week calendar")
@MainActor
struct WeekCalendarTests {
    // swiftlint:disable:next type_name
    typealias V = Vectors

    /// Monday 2 to Sunday 8 November 2026 in Paris; Thursday is the 5th.
    static let weekStart = V.local(2026, 10, 2)
    static let farToday = V.local(2026, 11, 31)

    static func moment(day: Int, hour: Int, intensity: Int?, emotion: EmotionRef? = nil,
                       id: UUID = UUID()) -> MomentSummary {
        let at = V.local(2026, 10, 2 + day, hour)
        let pebble = intensity.map {
            MomentSummary.PebbleSummary(id: id, intensity: $0, positiveness: 1, visibility: .private,
                                        emotion: emotion, glyph: nil, souls: [])
        }
        return MomentSummary(id: id, name: nil, happenedAt: at, createdAt: at, firstSnapPath: nil, pebble: pebble)
    }

    static func cells(_ moments: [MomentSummary], today: Date = farToday, readingDay: Int? = nil)
        -> [WeekCalendarCell] {
        let week = SpineWeekBuilder.spineWeek(weekStart: weekStart, moments: moments, today: today,
                                              calendar: V.paris)
        return WeekCalendar.cells(weekStart: weekStart, days: week.days, readingDay: readingDay, calendar: V.paris)
    }

    static func top(_ cell: WeekCalendarCell) -> (MomentSummary, Int)? {
        if case let .marked(top, count) = cell.state { return (top, count) }
        return nil
    }

    @Test("the fixture week: seven cells, each day's count or still")
    func fixtureWeek() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let cells = WeekCalendar.cells(weekStart: page.weekStart, days: page.week.days, readingDay: nil,
                                       calendar: SpineFixtureWeek.calendar)
        #expect(cells.map(\.index) == Array(0...6))
        for day in page.week.days {
            let cell = cells[day.index]
            #expect(cell.date == day.date)
            if day.isStill {
                #expect(cell.state == .still)
            } else {
                #expect(Self.top(cell)?.1 == day.moments.count)
                #expect(cell.pebbles == day.moments.filter(\.isCompleted).count)
            }
        }
    }

    @Test("the most intense pebble is the day's top stone")
    func mostIntenseWins() {
        let three = Self.moment(day: 3, hour: 10, intensity: 3)
        let cells = Self.cells([Self.moment(day: 3, hour: 8, intensity: 1), three,
                                Self.moment(day: 3, hour: 12, intensity: 2)])
        #expect(Self.top(cells[3])?.0.id == three.id)
        #expect(Self.top(cells[3])?.1 == 3)
    }

    @Test("a tie keeps reading order: the earlier wins")
    func tieKeepsReadingOrder() {
        let early = Self.moment(day: 3, hour: 8, intensity: 3)
        let cells = Self.cells([Self.moment(day: 3, hour: 14, intensity: 3), early])
        #expect(Self.top(cells[3])?.0.id == early.id)
    }

    @Test("a bare moment never beats a pebble")
    func bareNeverBeatsPebble() {
        let pebble = Self.moment(day: 3, hour: 10, intensity: 1)
        let cells = Self.cells([Self.moment(day: 3, hour: 8, intensity: nil), pebble])
        #expect(Self.top(cells[3])?.0.id == pebble.id)
        #expect(Self.top(cells[3])?.1 == 2)
        #expect(cells[3].pebbles == 1)
    }

    @Test("a day of bare moments shows its first")
    func bareOnlyDay() {
        let first = Self.moment(day: 4, hour: 8, intensity: nil)
        let cells = Self.cells([first, Self.moment(day: 4, hour: 9, intensity: nil)])
        #expect(cells[4].state == .marked(top: first, count: 2))
        #expect(cells[4].pebbles == 0)
    }

    @Test("the badge: none for one, the count to nine, then 9+")
    func eightMoments() {
        let eight = Self.cells((0..<8).map { Self.moment(day: 3, hour: 8 + $0, intensity: 2) })
        #expect(Self.top(eight[3])?.1 == 8)
        #expect(eight[3].badge == "8")
        let twelve = Self.cells((0..<12).map { Self.moment(day: 3, hour: 8 + $0, intensity: 2) })
        #expect(twelve[3].badge == "9+")
        let one = Self.cells([Self.moment(day: 3, hour: 8, intensity: 2)])
        #expect(one[3].badge == nil)
        #expect(eight[0].badge == nil)
    }

    @Test("days after today are future and go nowhere; an empty today is still")
    func futureDays() {
        let cells = Self.cells([Self.moment(day: 0, hour: 9, intensity: 2)], today: V.local(2026, 10, 4, 12))
        for index in 3...6 {
            #expect(cells[index].state == .future)
            #expect(cells[index].target == nil)
            #expect(cells[index].date == V.local(2026, 10, 2 + index))
        }
        #expect(cells[2].state == .still)
        #expect(cells[2].target == "seam-2")
        #expect(cells[0].target == "seam-0")
    }

    @Test("with no reading day, the first day reads")
    func readingDefaultsToFirstDay() {
        let cells = Self.cells([Self.moment(day: 2, hour: 9, intensity: 2)])
        #expect(cells.filter(\.isReading).map(\.index) == [0])
        let read = Self.cells([Self.moment(day: 2, hour: 9, intensity: 2)], readingDay: 2)
        #expect(read.filter(\.isReading).map(\.index) == [2])
    }

    @Test("a bare moment completed: the cell rebuilds with its pebble")
    func completionUpdatesCell() {
        let id = UUID()
        let before = Self.cells([Self.moment(day: 1, hour: 9, intensity: nil, id: id)])
        #expect(before[1].pebbles == 0)
        let after = Self.cells([Self.moment(day: 1, hour: 9, intensity: 2, id: id)])
        #expect(after[1].pebbles == 1)
        #expect(Self.top(after[1])?.0.pebble != nil)
        #expect(Self.top(after[1])?.0.id == id)
        #expect(before[1] != after[1])
    }

    @Test("VoiceOver names each cell, in English and French")
    func voiceOverLabels() {
        let cells = Self.cells([
            Self.moment(day: 3, hour: 9, intensity: 2), Self.moment(day: 3, hour: 11, intensity: 1),
            Self.moment(day: 4, hour: 9, intensity: nil)
        ], today: V.local(2026, 10, 6, 12))
        func label(_ index: Int, _ emotion: String?, _ locale: Locale) -> String {
            SpineCopy.calendarDay(cells[index], emotion: emotion, calendar: V.paris, locale: locale,
                                  dateLocale: locale)
        }
        #expect(label(3, "amused", V.en) == "Thursday 5, two pebbles, amused")
        #expect(label(3, "amusé", V.fr) == "jeudi 5, deux galets, amusé")
        #expect(label(1, nil, V.en) == "Tuesday 3, still")
        #expect(label(1, nil, V.fr) == "mardi 3, calme")
        #expect(label(5, nil, V.en) == "Saturday 7")
        #expect(label(4, nil, V.en) == "Friday 6")
        #expect(label(4, "", V.en) == "Friday 6")
        #expect(SpineCopy.calendarHint(locale: V.en) == "Goes to this day")
        #expect(SpineCopy.calendarHint(locale: V.fr) == "Va à ce jour")
        #expect(SpineCopy.calendarA11y(locale: V.en) == "The week's days")
        #expect(SpineCopy.calendarA11y(locale: V.fr) == "Les jours de la semaine")
    }

    @Test("weekday and day by template EEEEd")
    func weekdayDay() {
        let thursday = V.local(2026, 10, 5)
        #expect(SpineDates.weekdayDay(thursday, calendar: V.paris, locale: V.en) == "Thursday 5")
        #expect(SpineDates.weekdayDay(thursday, calendar: V.paris, locale: V.fr) == "jeudi 5")
    }
}
