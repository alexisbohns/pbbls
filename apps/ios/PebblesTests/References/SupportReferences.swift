import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The crisis-lines sheet, from the bundled `crisis-resources.json`. The
    /// country it opens on follows the run's region (CI pins it), so the
    /// reference is the CI render.
    @Suite("Support references") @MainActor
    struct SupportReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func crisisResources(scheme: ReferenceScheme) {
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(CrisisResourcesSheet()), named: "crisisResources",
                                               config: ReferenceConfig(scheme: scheme))
        }
    }
}
