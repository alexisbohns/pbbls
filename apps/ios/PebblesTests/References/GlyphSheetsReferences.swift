import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The carve studio on an empty canvas. Captured from a real window
    /// (`assertHostedMatches`).
    ///
    /// Not here: the swap drawer (`GlyphDetailDrawer`). Its night render flips
    /// between two byte-different frames of the Cancel glass pill (235 px, the
    /// same box every time) however long the window settles, so a recording would
    /// not reproduce and the re-baseline bot would refuse it.
    @Suite("Glyph sheets references") @MainActor
    struct GlyphSheetsReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func glyphCarve(scheme: ReferenceScheme) {
            ReferenceImage.assertHostedMatches(ScreenHost.wrap(GlyphCarveSheet(onSaved: { _ in })),
                                               named: "glyphCarve", config: ReferenceConfig(scheme: scheme))
        }
    }
}
