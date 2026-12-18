import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// Part C2: the bare page, its unsealed object at the top and the blocks
    /// under it ending on the place, with and without a photo (French row,
    /// ax2), voice only, with a draft waiting; and
    /// the print at 0.2 (the card feeding out of the place), 0.5 (the stone
    /// pressed, the parts printing) and 0.9 (the card rising, the page stepping
    /// back). Android: BareMomentPageScreenshots, CardCompletionScreenshots.
    @Suite("Held card bare references")
    @MainActor
    struct HeldCardBareReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func bare(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(HeldCardPrintStill(), named: "bare-photo",
                                         config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
            ReferenceImage.renderAndSave(HeldCardPrintStill(bare: HeldCardFixtures.f4NoPhoto), named: "bare-plain",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test
        func bareLargestType() {
            ReferenceImage.renderAndSave(HeldCardPrintStill(bare: HeldCardFixtures.f4NoPhoto), named: "bare-plain",
                                         config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        /// #1728: a voice-only moment (no name, no photo, no words): the player takes the photo's
        /// place, and the page keeps no empty photo slot.
        @Test(arguments: ReferenceScheme.allCases)
        func bareVoiceOnly(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(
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
            ReferenceImage.renderAndSave(
                HeldCardPrintStill(bare: HeldCardFixtures.f4VoiceOnly, voicePlayback: VoicePlayback(player: player)),
                named: "bare-voice-unavailable", config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        /// D14: a Complete draft waits (Continue), and the moment has no words ("Add a few words").
        @Test(arguments: ReferenceScheme.allCases)
        func bareDraft(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(
                HeldCardPrintStill(bare: HeldCardFixtures.f4VoiceOnly, voicePlayback: VoicePlayback(), hasDraft: true),
                named: "bare-draft", config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: [0.2, 0.5, 0.9])
        func print(t: Double) {
            ReferenceImage.renderAndSave(HeldCardPrintStill(t: t), named: "print-\(Int(t * 100))",
                                         config: ReferenceConfig(scheme: .paper))
        }
    }
}
