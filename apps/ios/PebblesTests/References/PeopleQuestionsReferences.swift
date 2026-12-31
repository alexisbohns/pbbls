import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The two questions asked while noting who was there (F15, F16): under the
    /// chooser, over its keyboard, and under the people row of a moment's page.
    @Suite("People questions references") @MainActor
    struct PeopleQuestionsReferences {
        private static let inesId = SoulFixtures.sixteen[4].id
        private static let ines = SharedMomentFixtures.connection(ScreenHost.uuid(1), name: "Inès Moreau")
        private static let tom = SharedMomentFixtures.connection(ScreenHost.uuid(2), name: "Tom")
        private static let lea = SharedMomentFixtures.connection(ScreenHost.uuid(3), name: "Léa")
        private static let moment = ScreenHost.uuid(4), sTom = ScreenHost.uuid(5)

        /// An iPhone 15, and an iPhone SE at accessibility2.
        private static let configs = ReferenceScheme.allCases.map { ReferenceConfig(scheme: $0, locales: [.en, .fr]) }
            + [ReferenceConfig(scheme: .paper, locales: [.en, .fr], dynamicType: .accessibility2)]

        private static func size(_ config: ReferenceConfig, tall: CGFloat) -> CGSize {
            config.dynamicType.isAccessibilitySize ? CGSize(width: 375, height: 647)
                : CGSize(width: ReferenceConfig.phoneWidth, height: tall)
        }

        // MARK: Under the chooser

        private static func linking(failing: Bool = false) async -> SoulLinking {
            let links = SoulFixtures.sixteen.map {
                SoulLink(id: $0.id, name: $0.name, connectionId: $0.name == "Léa" ? lea.id : nil)
            }
            let model = SoulLinking(before: [], store: .init(
                connections: { [ines, tom, lea] }, links: { links },
                link: { _, _ in if failing { throw URLError(.notConnectedToInternet) } }),
                declines: .init(isDeclined: { _, _ in false }, decline: { _, _ in }))
            await model.load()
            return model
        }

        private static func chooser(_ linking: SoulLinking, query: String? = nil, size: CGSize) -> some View {
            let model = SoulChooserModel(mode: .pick(allowsSkip: false), souls: SoulFixtures.sixteen,
                                         selection: [SoulFixtures.sixteen[2].id, inesId])
            if let query {
                model.isSearching = true
                model.query = query
            }
            return ScreenHost.wrap(
                SoulChooser(model: model, title: "Who was there?", linking: linking, scrolls: false)
                    .frame(width: size.width, height: size.height)
                    .background(Color.pebbles.surface))
        }

        @Test(arguments: configs)
        func chooserQuestion(config: ReferenceConfig) async {
            let size = Self.size(config, tall: 780)
            ReferenceImage.renderAndSave(Self.chooser(await Self.linking(), size: size),
                                         named: "linkQuestion", config: config)
            let refused = await Self.linking(failing: true)
            if let question = refused.question(staged: [Self.inesId]) { await refused.link(question) }
            ReferenceImage.renderAndSave(Self.chooser(refused, size: size), named: "linkRefused", config: config)
            let made = await Self.linking()
            if let question = made.question(staged: [Self.inesId]) { await made.link(question) }
            ReferenceImage.renderAndSave(Self.chooser(made, size: size), named: "linkMade", config: config)
        }

        /// What the keyboard leaves of the sheet.
        @Test(arguments: configs)
        func chooserNewPerson(config: ReferenceConfig) async {
            let size = CGSize(width: Self.size(config, tall: 0).width, height: 450)
            ReferenceImage.renderAndSave(Self.chooser(await Self.linking(), query: "Tom", size: size),
                                         named: "linkNewPerson", config: config)
        }

        // MARK: On a page

        private static func kept(_ outcome: ((MomentSharing) -> KeepOutcome)? = nil, size: CGSize) async -> some View {
            var payload = SaveMomentPayload()
            payload.name = "The canal with Léa"
            payload.description = "We talked until the light went."
            payload.happenedAt = Date(timeIntervalSince1970: 1_798_048_320)
            var detail = MomentDetail(kept: moment, payload, userId: ScreenHost.uuid(6),
                                      sharing: MomentSharing(level: .people, connectionIds: [lea.id]))
            detail.souls = [.init(id: SoulFixtures.sixteen[2].id, name: "Léa"), .init(id: sTom, name: "Tom")]
            let read = detail
            let choice = AudienceChoice(store: .init(connections: { [lea, tom] }, suggestions: { [] },
                                                     usualPhotoAnswer: { nil }, setUsualPhotoAnswer: { _ in }))
            await choice.load()
            let model = KeptModel(
                moment: detail, isAtOnce: false, audience: choice,
                store: .init(read: { read }, save: { _ in }, share: { outcome?($0) },
                             links: { [SoulLink(id: sTom, name: "Tom", connectionId: tom.id)] },
                             connections: { [lea, tom] }),
                pendings: PendingShares(), background: .none)
            await model.read()
            await model.offerToShow([sTom])
            if outcome != nil, let question = model.showQuestion { _ = await model.showToOneMore(question) }
            return ScreenHost.wrap(
                KeptPage(model: model, onDone: {}, onPebbleMade: {}, onRecordAnother: {}, isStill: true)
                    .frame(width: size.width, height: size.height))
                .environment(CompleteDraftStore(directory: FileManager.default.temporaryDirectory
                    .appendingPathComponent("people-questions-references")))
        }

        @Test(arguments: configs)
        func page(config: ReferenceConfig) async {
            // Taller than an SE at the large size: the page scrolls, a still does not.
            let width = Self.size(config, tall: 0).width
            let size = CGSize(width: width, height: config.dynamicType.isAccessibilitySize ? 1_400 : 860)
            ReferenceImage.renderAndSave(await Self.kept(size: size), named: "showQuestion", config: config)
            ReferenceImage.renderAndSave(await Self.kept({ .keptShareRefused(Self.moment, $0) }, size: size),
                                         named: "showRefused", config: config)
            ReferenceImage.renderAndSave(await Self.kept({ .keptShareUnchecked(Self.moment, $0) }, size: size),
                                         named: "showUnchecked", config: config)
        }
    }
}
