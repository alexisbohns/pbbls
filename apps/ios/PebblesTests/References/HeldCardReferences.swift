import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1146 E1: a photo card (F1, with the French row), a public card under
    /// its bar (F2, Share showing), a card without a photo (F3). Paper and Night.
    /// Android: PebbleCardScreenshots. The ⋮ menu is a popover `ImageRenderer`
    /// cannot draw; it is checked on the device.
    @Suite("Held card references")
    @MainActor
    struct HeldCardReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func photoRecto(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(HeldCardStill(detail: HeldCardFixtures.f1), named: "f1-recto",
                                                     config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        /// Moment objects part 1: the voice machine is a block of the page below the card, with a voice.
        @Test(arguments: ReferenceScheme.allCases)
        func photoRectoVoice(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(
                HeldCardStill(detail: HeldCardFixtures.f1Voice),
                named: "f1-recto-voice", config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func publicCard(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(HeldCardStill(detail: HeldCardFixtures.f2, showsBar: true),
                                                     named: "f2-recto",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func noPhoto(scheme: ReferenceScheme) async {
            let still = HeldCardStill(detail: HeldCardFixtures.f3, palette: HeldCardFixtures.blue,
                                      families: ["sadness"])
            await ReferenceImage.renderStonesAndSave(still, named: "f3-recto",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test
        func largestType() async {
            await ReferenceImage.renderStonesAndSave(HeldCardStill(detail: HeldCardFixtures.f1), named: "f1-recto",
                                                     config: ReferenceConfig(scheme: .paper,
                                                                             dynamicType: .accessibility2))
        }
    }
}
