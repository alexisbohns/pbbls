import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The signed-out screen in its two modes: log in, and sign up with the four
    /// consent boxes. Captured from a real window (`renderHostedAndSave`): the
    /// mode switcher and the fields are UIKit-backed.
    @Suite("Auth references") @MainActor
    struct AuthReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func authLogin(scheme: ReferenceScheme) {
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(AuthView()), named: "authLogin",
                                               config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func authSignup(scheme: ReferenceScheme) {
            ReferenceImage.renderHostedAndSave(ScreenHost.wrap(AuthView(initialMode: .signup)), named: "authSignup",
                                               config: ReferenceConfig(scheme: scheme))
        }
    }
}
