import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The consent gate (`RootView` draws it over the app): all four acts
    /// missing, two of them ticked, all ticked so Continue is live, and the
    /// failed read that fails closed. The model is driven through its own
    /// service seam, so every state is one the gate really reaches.
    @Suite("Consent gate references") @MainActor
    struct ConsentGateReferences {
        private static func gate(_ consents: FakeConsentService) async -> ConsentGateModel {
            let model = ConsentGateModel()
            model.service = consents
            model.cache = ConsentPreferences(defaults: UserDefaults(suiteName: "consent-gate-references-\(UUID())")!)
            model.start(userId: "reader")
            await model.work?.value
            return model
        }

        private static func view(_ model: ConsentGateModel) -> some View {
            ScreenHost.wrap(ConsentGateView(model: model, onSignOut: {}))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func consentGateRequired(scheme: ReferenceScheme) async {
            let model = await Self.gate(FakeConsentService(rows: []))
            ReferenceImage.renderHostedAndSave(Self.view(model), named: "consentGateRequired",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func consentGatePartlyTicked(scheme: ReferenceScheme) async {
            let model = await Self.gate(FakeConsentService(rows: []))
            model.toggle(.terms, true)
            model.toggle(.privacy, true)
            ReferenceImage.renderHostedAndSave(Self.view(model), named: "consentGatePartlyTicked",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func consentGateReady(scheme: ReferenceScheme) async {
            let model = await Self.gate(FakeConsentService(rows: []))
            for kind in ConsentGateLogic.required { model.toggle(kind, true) }
            ReferenceImage.renderHostedAndSave(Self.view(model), named: "consentGateReady",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func consentGateFailed(scheme: ReferenceScheme) async {
            let consents = FakeConsentService()
            consents.activeFailure = URLError(.notConnectedToInternet)
            let model = await Self.gate(consents)
            ReferenceImage.renderHostedAndSave(Self.view(model), named: "consentGateFailed",
                                               config: ReferenceConfig(scheme: scheme))
        }
    }
}
