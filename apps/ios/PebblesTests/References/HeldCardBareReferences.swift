import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1146 E3: the bare page with and without a photo (French row, ax2), and
    /// the print at 0.2 (the card feeding out of the place), 0.5 (the stone
    /// pressed, the parts printing) and 0.9 (the card rising, the page stepping
    /// back). Android: BareMomentPageScreenshots, CardCompletionScreenshots.
    @Suite("Held card bare references")
    @MainActor
    struct HeldCardBareReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func bare(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(HeldCardPrintStill(), named: "bare-photo",
                                         config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
            ReferenceImage.assertMatches(HeldCardPrintStill(bare: HeldCardFixtures.f4NoPhoto), named: "bare-plain",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test
        func bareLargestType() {
            ReferenceImage.assertMatches(HeldCardPrintStill(bare: HeldCardFixtures.f4NoPhoto), named: "bare-plain",
                                         config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        /// #1728: a voice-only moment (no name, no photo, no words): the player takes the photo's
        /// place, and the page keeps no empty photo slot.
        @Test(arguments: ReferenceScheme.allCases)
        func bareVoiceOnly(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(
                HeldCardPrintStill(bare: HeldCardFixtures.f4VoiceOnly, voicePlayback: VoicePlayback()),
                named: "bare-voice-only", config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        /// #1728 Review Focus 4: the voice could not be fetched; the line says so and the page stays whole.
        @Test(arguments: ReferenceScheme.allCases)
        func bareVoiceUnavailable(scheme: ReferenceScheme) async {
            let repo = FakeVoiceRepository()
            repo.signedURLResult = .failure(FakeVoiceFailure(tag: "gone"))
            let player = VoicePlayer()
            await player.load(storagePath: "u/v/voice.m4a", repo: repo)
            #expect(player.state == .unavailable)
            ReferenceImage.assertMatches(
                HeldCardPrintStill(bare: HeldCardFixtures.f4VoiceOnly, voicePlayback: VoicePlayback(player: player)),
                named: "bare-voice-unavailable", config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        @Test(arguments: [0.2, 0.5, 0.9])
        func print(t: Double) {
            ReferenceImage.assertMatches(HeldCardPrintStill(t: t), named: "print-\(Int(t * 100))",
                                         config: ReferenceConfig(scheme: .paper))
        }
    }
}
