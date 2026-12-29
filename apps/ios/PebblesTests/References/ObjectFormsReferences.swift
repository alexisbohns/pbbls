import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the pebble's shared forms on a material swatch, board l5's
    /// three stones (dark rough, pale soft, bright faceted) side by side. The
    /// ink stamp at 60 pt by size, at 40 pt and in each charge's own emotion;
    /// the postmark at 80 and 64 pt; the laid stone at 70 pt on kraft, with no
    /// ring; the stamp and the postmark without a glyph.
    @Suite("Object forms references")
    @MainActor
    struct ObjectFormsReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func stampSheet(scheme: ReferenceScheme) async {
            await assert(.stamps, named: "stamp-sheet", scheme: scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func markWithoutGlyph(scheme: ReferenceScheme) async {
            await assert(.bare, named: "mark-without-glyph", scheme: scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func postmarkSheet(scheme: ReferenceScheme) async {
            await assert(.postmarks, named: "postmark-sheet", scheme: scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func laidStoneSheet(scheme: ReferenceScheme) async {
            await assert(.laid, named: "laid-stone-sheet", scheme: scheme)
        }

        private func assert(_ kind: MomentObjectFormsSheet.Kind, named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) async {
            let sheet = MomentObjectFormsSheet(kind: kind, width: ReferenceConfig.phoneWidth)
                .padding(.vertical, 16)
                .background(Color.pebbles.surface)
                // The postmark's date in one locale whatever the recording machine's region and clock.
                .environment(\.objectDateLocale, Self.dateLocale)
            await ReferenceImage.renderStonesAndSave(sheet, named: name, config: ReferenceConfig(scheme: scheme),
                                                     sourceLocation: sourceLocation)
        }

        /// The app's language, day first, on a twenty-four-hour clock.
        static let dateLocale = SpineStrings.dateLocale(app: SpineStrings.appLocale,
                                                        device: Locale(identifier: "en_GB"))
    }
}
