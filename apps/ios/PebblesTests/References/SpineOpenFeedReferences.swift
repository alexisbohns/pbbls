import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1796 D2–D4: the Path without the rail. The fixture week's days in the
    /// feed suite's slices, each a label line and its objects centred in the
    /// 330 column (an entry at the margin); the verso (line, calendar, tiles);
    /// a Thursday of eight moments; Monday at `.accessibility2`; Monday right-to-left.
    @Suite("Spine open feed references")
    @MainActor
    struct SpineOpenFeedReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func openMonday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(0...0), named: "openMonday",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func openTuesday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(1...1), named: "openTuesday",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func openWednesday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(2...2), named: "openWednesday",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func openThursday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(3...3), named: "openThursday",
                                                     config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        /// The still Friday: its line with the still word, then `dayTop`.
        @Test(arguments: ReferenceScheme.allCases)
        func openFriday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(4...4), named: "openFriday",
                                                     config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func openSaturday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(5...5), named: "openSaturday",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Sunday, the week's last day: `dayBottom` under it, then the mouth.
        @Test(arguments: ReferenceScheme.allCases)
        func openSunday(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(6...6, part: .whole), named: "openSunday",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// The verso without the rail: the week's line, the calendar, the tiles.
        @Test(arguments: ReferenceScheme.allCases)
        func openVerso(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(nil, part: .verso), named: "openVerso",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Review Focus 1: one label line, eight moments 28 pt apart.
        @Test(arguments: ReferenceScheme.allCases)
        func crowdedDay(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(3...3, moments: SpineFixtureWeek.crowded),
                                                     named: "crowdedDay",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Review Focus 4: the label line grows and wraps; objects scale as pictures.
        @Test
        func openFeedAx2() async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(0...0), named: "openMonday",
                                                     config: ReferenceConfig(scheme: .paper,
                                                                             dynamicType: .accessibility2))
        }

        /// The label line leads at the trailing edge; objects stay centred.
        @Test(arguments: ReferenceScheme.allCases)
        func openRTL(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await stack(0...0).environment(\.layoutDirection,
                                                                                        .rightToLeft),
                                                     named: "openRTL", config: ReferenceConfig(scheme: scheme))
        }

        /// `SpineWeekStack` without the rail, 393 wide, the live wrap's tiles; reading day Thursday.
        private func stack(
            _ days: ClosedRange<Int>?, part: SpineWeekStack.Part = .days,
            moments: [MomentSummary] = SpineFixtureWeek.moments
        ) async throws -> some View {
            let model = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
            await model.load { moments }
            model.updateSouls(names: SpineFixtureWeek.soulNames, glyphs: SpineFixtureWeek.soulGlyphs)
            let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
            var context = SpineFixtureWeek.context(model, page: page, wrap: SpineFixtureWeek.weekWrap(live: true),
                                                   layout: .open)
            context.readingDay = 3
            return SpineWeekStack(context: context, days: days, part: part)
                .environment(\.spineSnapSource, SpineFixturePhotos.source)
        }
    }
}
