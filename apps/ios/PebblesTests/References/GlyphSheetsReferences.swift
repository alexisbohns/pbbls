import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The carve studio on an empty canvas. Captured from a real window
    /// (`renderHostedAndSave`).
    ///
    /// Not here: the swap drawer (`GlyphDetailDrawer`). Its night render flips
    /// between two byte-different frames of the Cancel glass pill (235 px, the
    /// same box every time) however long the window settles, so two renders of
    /// the same tree are not the same picture.
    @Suite("Glyph sheets references") @MainActor
    struct GlyphSheetsReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func glyphCarve(scheme: ReferenceScheme) {
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(GlyphCarveSheet(onSaved: { _ in })),
                                               named: "glyphCarve", config: ReferenceConfig(scheme: scheme))
        }
    }
}
