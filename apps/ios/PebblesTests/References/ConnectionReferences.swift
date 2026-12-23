import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// A connection's page (#1851) from the captured payload. The photo cannot
    /// load without a network, so its tile shows its resting ground.
    @Suite("Connection references") @MainActor
    struct ConnectionReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func connectionPage(scheme: ReferenceScheme) async throws {
            let id = UUID()
            let page = try SharedMomentFixtures.page()
            let model = ConnectionDetailModel(connectionId: id)
            await model.load(connections: { [SharedMomentFixtures.connection(id)] },
                             page: { _ in SharedMomentsPage(moments: page.moments, hasMore: true) })
            // `ImageRenderer` cannot draw a `List`, so the rows are stacked.
            let view = VStack(spacing: Spacing.md) {
                ForEach(model.moments) { SharedMomentRow(moment: $0, ownerName: "Tom", onReport: {}) }
            }
            .padding(Spacing.lg)
            .frame(width: ReferenceConfig.phoneWidth)
            .background(Color.pebbles.surface)
            .environment(SupabaseService())
            let locales: Set<ReferenceLocale> = scheme == .paper ? [.en, .fr] : [.en]
            ReferenceImage.renderAndSave(view, named: "connectionPage",
                                         config: ReferenceConfig(scheme: scheme, locales: locales))
        }
    }
}
