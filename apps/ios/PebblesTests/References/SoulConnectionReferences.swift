import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// Linking a person to a connection (F16): the row on their page, asking and
    /// linked, and the sheet with one connection already taken.
    @Suite("Soul connection references") @MainActor
    struct SoulConnectionReferences {
        private static let soul = ScreenHost.uuid(1)
        private static let lea = SharedMomentFixtures.connection(ScreenHost.uuid(2), name: "Léa Martin")
        private static let tom = SharedMomentFixtures.connection(ScreenHost.uuid(3), name: "Tom")

        private static func model(linked: Bool) async -> SoulConnectionModel {
            let links = [SoulLink(id: soul, name: "Léa", connectionId: linked ? lea.id : nil),
                         SoulLink(id: ScreenHost.uuid(4), name: "Tommy", connectionId: tom.id)]
            let model = SoulConnectionModel(soulId: soul, store: SoulConnectionStore(
                connections: { [lea, tom] }, links: { links }, link: { _, _ in }))
            await model.load()
            model.startPicking(name: "Léa")
            return model
        }

        private static func config(_ scheme: ReferenceScheme) -> ReferenceConfig {
            ReferenceConfig(scheme: scheme, locales: scheme == .paper ? [.en, .fr] : [.en])
        }

        @Test(arguments: ReferenceScheme.allCases)
        func soulConnectionRow(scheme: ReferenceScheme) async {
            let asking = await Self.model(linked: false)
            let linked = await Self.model(linked: true)
            let view = VStack(spacing: Spacing.lg) {
                SoulConnectionRow(model: asking, name: "Léa", onChoose: {})
                SoulConnectionRow(model: linked, name: "Léa", onChoose: {})
            }
            .padding(.vertical, Spacing.lg)
            .frame(width: ReferenceConfig.phoneWidth)
            .background(Color.pebbles.surface)
            ReferenceImage.renderAndSave(view, named: "soulConnectionRow", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func soulConnectionSheet(scheme: ReferenceScheme) async {
            let view = SoulConnectionSheet(model: await Self.model(linked: false), name: "Léa")
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(view), named: "soulConnectionSheet",
                                               config: Self.config(scheme))
        }
    }
}
