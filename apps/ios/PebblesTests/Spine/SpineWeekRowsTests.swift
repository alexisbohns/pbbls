import Foundation
import Testing
@testable import Pebbles

/// #1130 §Geometry: per day a seam then its pebbles; 58 above a day's first
/// pebble (carried by the seam row), 38 between pebbles, 34 below the last,
/// less the next seam's 14 pt overhang, except under the week's last day.
@Suite("Spine week rows")
@MainActor
struct SpineWeekRowsTests {
    @Test("the fixture week: seven seams, fifteen pebbles, in reading order")
    func order() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let rows = SpineWeekRows.days(page)
        #expect(rows.filter { if case .seam = $0 { return true } else { return false } }.count == 7)
        let pebbles = rows.compactMap { row -> MomentSummary? in
            if case let .pebble(moment, _, _) = row { return moment } else { return nil }
        }
        #expect(pebbles.map(\.id) == page.contents.map(\.id))
    }

    @Test("bottom pads: 38 inside a day, 20 before the next seam, 34 under the last day")
    func pads() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let pads = SpineWeekRows.days(page).compactMap { row -> CGFloat? in
            if case let .pebble(_, _, bottom) = row { return bottom } else { return nil }
        }
        #expect(pads.first == SpineLayout.pebbleGap)
        #expect(pads.contains(SpineLayout.dayPadBottom - SpineLayout.seamOverhang))
        #expect(pads.last == SpineLayout.dayPadBottom)
    }

    @Test("a slice keeps only the days asked for")
    func slice() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let rows = SpineWeekRows.days(page, only: 4...4)
        #expect(rows.count == 1)
        guard case let .seam(day, _) = rows[0] else { Issue.record("Friday is a seam"); return }
        #expect(day.isStill)
    }

    @Test("at the default size a day with moments keeps the spec's 50 under its seam, a still day none")
    func padAtLarge() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        for day in page.week.days {
            let pad = SpineWeekRows.seamPad(day, dynamicTypeSize: .large, legibilityWeight: .regular)
            #expect(pad == (day.isStill ? 0 : SpineLayout.dayPadTop - SpineLayout.seamHeight), "day \(day.index)")
        }
    }

    @Test("a tall label grows the pad until its text clears the first ring by 4")
    func padGrows() async throws {
        // A 100 pt tab, its text 95; the ring 12 pt above the row: 95 + 4 − 22 + 12.
        #expect(SpineLayout.seamPad(labelHeight: 100, ringTop: -12) == 89)
        #expect(SpineLayout.seamPad(labelHeight: 40, ringTop: -12) == 50)

        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let label = DaySeam.labelHeight(dynamicTypeSize: .accessibility2, legibilityWeight: .regular)
        for day in page.week.days {
            guard let first = day.moments.first else { continue }
            let pad = SpineWeekRows.seamPad(day, dynamicTypeSize: .accessibility2, legibilityWeight: .regular)
            let ring = SpinePebble.ringTop(for: first, dynamicTypeSize: .accessibility2, legibilityWeight: .regular)
            #expect(pad > SpineLayout.dayPadTop - SpineLayout.seamHeight, "day \(day.index)")
            let seam = SpineLayout.seamOverhang + SpineLayout.seamHeight
            let gap = seam + pad + ring - (label - SpineLayout.labelPadBottom)
            // Exactly 4 where the ring rises above the row; more where it starts below it.
            #expect(gap >= SpineLayout.labelClearance - 0.001, "day \(day.index)")
        }
    }

    @Test("the verso opens with the week's line, then its tiles once the wrap lists any; the page ends at the mouth")
    func versoAndClosing() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        #expect(SpineWeekRows.verso(page, wrap: nil).map(\.id) == ["line"])
        #expect(SpineWeekRows.verso(page, wrap: SpineFixtureWeek.weekWrap(live: true)).map(\.id) == ["line", "tiles"])
        #expect(SpineWeekRows.closing(page).map(\.id) == ["mouth"])
    }

    @Test("an empty current week is its line alone: no tiles, no days, no mouth")
    func emptyWeek() async throws {
        let model = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
        await model.load { [] }
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        #expect(SpineWeekRows.verso(page, wrap: nil).map(\.id) == ["line"])
        #expect(SpineWeekRows.days(page).isEmpty)
        #expect(SpineWeekRows.closing(page).isEmpty)
    }

    @Test("without the rail the week calendar follows the line, before the tiles; the rail keeps line and tiles")
    func openVersoHasCalendar() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let wrap = SpineFixtureWeek.weekWrap(live: true)
        #expect(SpineWeekRows.verso(page, wrap: wrap, layout: .open).map(\.id) == ["line", "week-calendar", "tiles"])
        #expect(SpineWeekRows.verso(page, wrap: nil, layout: .open).map(\.id) == ["line", "week-calendar"])
        #expect(SpineWeekRows.verso(page, wrap: wrap, layout: .rail).map(\.id) == ["line", "tiles"])
        #expect(SpineWeekRows.verso(page, wrap: wrap).map(\.id) == ["line", "tiles"])
    }

    @Test("an empty week draws no calendar: its line alone, no days, no mouth, without the rail too")
    func emptyWeekHasNoCalendar() async throws {
        let model = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
        await model.load { [] }
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        #expect(SpineWeekRows.verso(page, wrap: nil, layout: .open).map(\.id) == ["line"])
        #expect(SpineWeekRows.days(page, layout: .open).isEmpty)
        #expect(SpineWeekRows.closing(page, layout: .open).isEmpty)
    }

    // MARK: The Path without the rail (#1796 D2–D3)

    private static func pads(_ rows: [SpineRow]) -> [CGFloat] {
        rows.compactMap { row -> CGFloat? in
            if case let .pebble(_, _, bottom) = row { return bottom } else { return nil }
        }
    }

    @Test("without the rail: 28 inside a day, 40 before the next day, 34 under the last")
    func openPads() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let rows = SpineWeekRows.days(page, layout: .open)
        var expected: [CGFloat] = []
        let days = page.week.days
        for (offset, day) in days.enumerated() {
            for index in day.moments.indices {
                if index < day.moments.count - 1 {
                    expected.append(SpineLayout.Open.objectGap)
                } else {
                    expected.append(offset == days.count - 1 ? SpineLayout.Open.dayBottom : SpineLayout.Open.dayTop)
                }
            }
        }
        #expect(Self.pads(rows) == expected)
        #expect(Self.pads(rows).first == 28)
        #expect(Self.pads(rows).contains(40))
        #expect(Self.pads(rows).last == 34)
        // A day line: 14 to its first object; a still day 40 to the next line, 34 when last.
        let seams = rows.compactMap { row -> (SpineDay<MomentSummary>, Bool)? in
            if case let .seam(day, isLast) = row { return (day, isLast) } else { return nil }
        }
        for (day, isLast) in seams {
            let pad = SpineWeekRows.linePad(day, isLast: isLast)
            #expect(pad == (day.isStill ? (isLast ? 34 : 40) : 14), "day \(day.index)")
        }
    }

    @Test("the open rows are the rail's rows and ids, plus the calendar; a completion keeps its row id")
    func openIdsSurviveCompletion() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        let wrap = SpineFixtureWeek.weekWrap(live: true)
        func ids(_ page: SpinePage, _ layout: PathLayout) -> [String] {
            (SpineWeekRows.verso(page, wrap: wrap, layout: layout)
                + SpineWeekRows.days(page, layout: layout)
                + SpineWeekRows.closing(page, layout: layout)).map(\.id)
        }
        #expect(ids(page, .open).filter { $0 != "week-calendar" } == ids(page, .rail))
        #expect(ids(page, .open).contains("week-calendar"))

        // The bakery bread is bare; it gains a pebble.
        let bare = try #require(SpineFixtureWeek.moments.first { $0.pebble == nil && $0.name != nil })
        let donor = try #require(SpineFixtureWeek.moments.first { $0.pebble != nil }?.pebble)
        let completed = MomentSummary(
            id: bare.id, name: bare.name, happenedAt: bare.happenedAt, createdAt: bare.createdAt,
            firstSnapPath: bare.firstSnapPath,
            pebble: MomentSummary.PebbleSummary(id: UUID(), intensity: 2, positiveness: 1, visibility: .private,
                                                emotion: donor.emotion, glyph: nil, souls: [])
        )
        let after = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
        await after.load { SpineFixtureWeek.moments.map { $0.id == bare.id ? completed : $0 } }
        let completedPage = try #require(after.page(for: SpineFixtureWeek.weekStart))
        for layout in PathLayout.allCases {
            #expect(ids(completedPage, layout) == ids(page, layout), "\(layout)")
        }
        #expect(ids(completedPage, .open).contains(bare.id.uuidString))
    }

    @Test("the rail's rows are unchanged by the layout parameter: ids and pads")
    func railUnchanged() async throws {
        let model = await SpineFixtureWeek.model()
        let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
        #expect(SpineWeekRows.days(page).map(\.id) == SpineWeekRows.days(page, layout: .rail).map(\.id))
        #expect(Self.pads(SpineWeekRows.days(page)) == Self.pads(SpineWeekRows.days(page, layout: .rail)))
        let slice = SpineWeekRows.days(page, only: 0...2, layout: .rail)
        #expect(slice.map(\.id) == SpineWeekRows.days(page, only: 0...2).map(\.id))
        #expect(Self.pads(slice) == Self.pads(SpineWeekRows.days(page, only: 0...2)))
    }
}
