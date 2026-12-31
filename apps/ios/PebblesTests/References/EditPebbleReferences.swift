import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// Edit pebble (spec F24): the sentence written out, a question open over it, and a save that failed.
    @Suite("Edit pebble references") @MainActor
    struct EditPebbleReferences {
        private static let phone = CGSize(width: ReferenceConfig.phoneWidth, height: 790)
        /// An iPhone SE under its status bar.
        private static let small = CGSize(width: 375, height: 647)
        private static let autumn = PebbleCollection(id: SentenceFixtures.id("autumn"), name: "Autumn")

        private static func ref(_ slug: String) -> [String: Any] {
            ["id": SentenceFixtures.id(slug).uuidString, "slug": slug, "name": slug.capitalized]
        }

        private static func detail(emotions: [String], domains: [String]) throws -> MomentDetail {
            let server = FakeMomentServer()
            var payload = SaveMomentPayload()
            payload.name = String(localized: "Coffee with Léa")
            server.seed(payload)
            let row = try JSONSerialization.data(withJSONObject: [
                "id": UUID().uuidString, "intensity": 2, "positiveness": 1, "visibility": "secret",
                "emotion": ref(emotions[0]), "secondary_emotion": emotions.count > 1 ? ref(emotions[1]) : NSNull(),
                "domains": domains.map(ref), "collections": [["id": autumn.id.uuidString, "name": autumn.name]]
            ] as [String: Any])
            return try KeepRow.make(payload, [
                "souls": [["id": SoulFixtures.sixteen[2].id.uuidString, "name": "Léa"]],
                "pebble": try JSONSerialization.jsonObject(with: row)
            ])
        }

        /// Its saves all fail: offline.
        private static func model(_ emotions: [String] = ["proud", "amazed"],
                                  _ domains: [String] = ["friends", "work", "spirituality"]) throws -> EditPebbleModel {
            try #require(EditPebbleModel(
                detail: try detail(emotions: emotions, domains: domains),
                server: EditPebbleServer(moment: { throw URLError(.notConnectedToInternet) },
                                         complete: { _ in throw URLError(.notConnectedToInternet) },
                                         karma: { _ in 0 }),
                haptic: { _ in }))
        }

        private static func save(_ config: ReferenceConfig, size: CGSize, suffix: String) async throws {
            func save(_ view: some View, _ name: String) {
                let host = ScreenHost.wrap(
                    view.frame(width: size.width, height: size.height),
                    domains: SentenceFixtures.domains, souls: SoulFixtures.sixteen, collections: [autumn],
                    emotions: SentenceFixtures.emotions)
                ReferenceImage.renderHostedAndSave(host, named: name + suffix, config: config, height: size.height + 62)
            }
            let page = { (model: EditPebbleModel) in EditPebbleSheet(model: model, onChanged: {}, onGone: {}) }

            save(page(try model()), "written")
            save(page(try model(["calm"], ["work", "health", "family", "travel"])), "writtenFourDomains")
            save(page(try model(["calm"], [])), "writtenNoDomain")

            let failed = try model()
            failed.file(in: nil)
            _ = await failed.save()
            save(page(failed), "failure")

            let open = try model()
            open.open(at: .emotion)
            save(EditPebbleSentence(model: open, onSave: {}), "questionOpen")
            // The last one, with what the save says.
            failed.open(at: .domain)
            save(EditPebbleSentence(model: failed, onSave: {}), "lastQuestionFailure")
        }

        @Test(arguments: ReferenceScheme.allCases)
        func screens(scheme: ReferenceScheme) async throws {
            try await Self.save(ReferenceConfig(scheme: scheme, locales: [.en, .fr]), size: Self.phone, suffix: "")
        }

        @Test(arguments: [DynamicTypeSize.large, .accessibility2])
        func small(type: DynamicTypeSize) async throws {
            try await Self.save(ReferenceConfig(scheme: .paper, locales: [.en, .fr], dynamicType: type),
                                size: Self.small, suffix: "Small")
        }
    }
}
