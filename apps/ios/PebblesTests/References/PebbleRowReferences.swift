import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The soul's and collection's list rows, their stones at 56 pt, in a real
    /// `List` so that a shadow cut by a row would show. Also at the largest text.
    @Suite("Pebble row references")
    @MainActor
    struct PebbleRowReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func list(scheme: ReferenceScheme) async {
            await save(rows, named: "rows", config: ReferenceConfig(scheme: scheme))
        }

        @Test
        func largestType() async {
            await save(rows.environment(\.dynamicTypeSize, .accessibility5), named: "rows-ax5",
                       config: ReferenceConfig(scheme: .paper))
        }

        private func save(_ view: some View, named name: String, config: ReferenceConfig) async {
            let screen = ScreenHost.wrap(view, emotions: PathSheetsReferences.emotions)
            await ReferenceImage.drawHostedStones(screen, config: config)
            ReferenceImage.renderHostedAndSave(screen, named: name, config: config)
        }

        private var rows: some View {
            List(SpineFixtureWeek.moments.prefix(7).map(Self.felt)) { moment in
                PebbleRow(moment: moment, onTap: {}, onDelete: {})
            }
        }

        /// The fixture's moment under one of the sheets' emotions, so the row's
        /// stone has a family.
        private static func felt(_ moment: MomentSummary) -> MomentSummary {
            guard let pebble = moment.pebble, let slug = SpineFixtureWeek.family(of: pebble.emotion),
                  let row = PathSheetsReferences.emotions.first(where: { $0.categorySlug == slug })
            else { return moment }
            let emotion = EmotionRef(id: row.id, slug: row.slug, name: row.name)
            let felt = MomentSummary.PebbleSummary(id: pebble.id, intensity: pebble.intensity,
                                                   positiveness: pebble.positiveness, visibility: pebble.visibility,
                                                   emotion: emotion, glyph: pebble.glyph, souls: pebble.souls)
            return MomentSummary(id: moment.id, name: moment.name, happenedAt: moment.happenedAt,
                                 createdAt: moment.createdAt, firstSnapPath: nil, pebble: felt)
        }
    }
}
