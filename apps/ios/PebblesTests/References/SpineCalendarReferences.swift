import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1796 D5–D10: the week calendar under the week's line on the Path without
    /// the rail (the verso: line, calendar, tiles). The fixture week read on
    /// Thursday; the current week on a Wednesday (three days drawn, four future);
    /// a Thursday of eight moments; the largest size the cells grow to; and
    /// right-to-left, Monday at the trailing edge.
    @Suite("Spine calendar references")
    @MainActor
    struct SpineCalendarReferences {
        // swiftlint:disable:next type_name
        typealias F = SpineFixtureWeek

        @Test(arguments: ReferenceScheme.allCases)
        func calendarFixture(scheme: ReferenceScheme) async throws {
            let locales: Set<ReferenceLocale> = scheme == .paper ? [.en, .fr] : [.en]
            ReferenceImage.renderAndSave(try await verso(), named: "calendarFixture",
                                         config: ReferenceConfig(scheme: scheme, locales: locales))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func calendarCurrentWeek(scheme: ReferenceScheme) async throws {
            // Wednesday 7 October 2026 in Paris: the week's moments up to then.
            let wednesday = Vectors.at("2026-10-07T18:00:00Z")
            let moments = F.moments.filter { $0.happenedAt <= wednesday }
            ReferenceImage.renderAndSave(try await verso(moments: moments, today: wednesday, readingDay: nil),
                                         named: "calendarCurrentWeek", config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func calendarCrowded(scheme: ReferenceScheme) async throws {
            // Thursday 8 holds two fixture moments; six more make eight, one of them blank.
            let extra = (0..<6).map { n in
                Self.moment(at: "2026-10-08T0\(n + 1):30:00Z", intensity: n == 5 ? nil : 1 + n % 3)
            }
            ReferenceImage.renderAndSave(try await verso(moments: F.moments + extra), named: "calendarCrowded",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test
        func calendarAx2() async throws {
            ReferenceImage.renderAndSave(try await verso(), named: "calendarFixture",
                                         config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func calendarRTL(scheme: ReferenceScheme) async throws {
            ReferenceImage.renderAndSave(try await verso().environment(\.layoutDirection, .rightToLeft),
                                         named: "calendarRTL", config: ReferenceConfig(scheme: scheme))
        }

        private static func moment(at iso: String, intensity: Int?) -> MomentSummary {
            let id = UUID()
            let at = Vectors.at(iso)
            let pebble = intensity.map {
                MomentSummary.PebbleSummary(id: id, intensity: $0, positiveness: 1, visibility: .private,
                                            emotion: nil, glyph: nil, souls: [])
            }
            return MomentSummary(id: id, name: nil, happenedAt: at, createdAt: at, firstSnapPath: nil,
                                 pebble: pebble)
        }

        /// The verso without the rail, its tiles live; reading day 3 (Thursday) unless told otherwise.
        private func verso(
            moments: [MomentSummary] = F.moments, today: Date = F.today, readingDay: Int? = 3
        ) async throws -> some View {
            let model = PathModel(calendar: F.calendar, now: { today })
            await model.load { moments }
            model.updateSouls(names: F.soulNames, glyphs: F.soulGlyphs)
            let page = try #require(model.page(for: F.weekStart))
            var context = F.context(model, page: page, wrap: F.weekWrap(live: true), layout: .open)
            context.readingDay = readingDay
            return SpineWeekStack(context: context, part: .verso)
                .environment(\.spineSnapSource, SpineFixturePhotos.source)
        }
    }
}
