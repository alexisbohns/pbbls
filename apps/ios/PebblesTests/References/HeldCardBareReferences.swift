import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// Part C2: the bare page, its unsealed object at the top and the blocks
    /// under it ending on the place, with and without a photo (French row,
    /// ax2), voice only, with a draft waiting; and
    /// the mark's print (`MarkPrint`): the swap to the chosen model, the mark
    /// landing and pressed, the pebble's blocks arriving, in the proposal, in
    /// another model and in `classic`. Android: BareMomentPageScreenshots,
    /// CardCompletionScreenshots.
    @Suite("Held card bare references")
    @MainActor
    struct HeldCardBareReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func bare(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(HeldCardPrintStill(), named: "bare-photo",
                                                     config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
            await ReferenceImage.renderStonesAndSave(HeldCardPrintStill(bare: HeldCardFixtures.f4NoPhoto),
                                                     named: "bare-plain",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test
        func bareLargestType() async {
            await ReferenceImage.renderStonesAndSave(HeldCardPrintStill(bare: HeldCardFixtures.f4NoPhoto),
                                                     named: "bare-plain",
                                                     config: ReferenceConfig(scheme: .paper,
                                                                             dynamicType: .accessibility2))
        }

        /// #1728: a voice-only moment (no name, no photo, no words): the player takes the photo's
        /// place, and the page keeps no empty photo slot.
        @Test(arguments: ReferenceScheme.allCases)
        func bareVoiceOnly(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(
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
            await ReferenceImage.renderStonesAndSave(
                HeldCardPrintStill(bare: HeldCardFixtures.f4VoiceOnly, voicePlayback: VoicePlayback(player: player)),
                named: "bare-voice-unavailable", config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        /// D14: a Complete draft waits (Continue), and the moment has no words ("Add a few words").
        @Test(arguments: ReferenceScheme.allCases)
        func bareDraft(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(
                HeldCardPrintStill(bare: HeldCardFixtures.f4VoiceOnly, voicePlayback: VoicePlayback(), hasDraft: true),
                named: "bare-draft", config: ReferenceConfig(scheme: scheme))
        }

        /// Part C2: F4's unsealed instant sealing as an instant. 0.15 mid-swap,
        /// 0.5 the stamp falling, 0.6 the press, 0.9 the pebble's blocks arriving.
        @Test(arguments: [0.15, 0.5, 0.6, 0.9])
        func print(t: Double) async {
            await ReferenceImage.renderStonesAndSave(HeldCardPrintStill(t: t),
                                                     named: "print-\(Int((t * 100).rounded()))",
                                                     config: ReferenceConfig(scheme: .paper))
        }

        /// The completion chose another model: the unsealed instant swaps to an old print, which takes the mark.
        @Test(arguments: [0.15, 0.6])
        func printToOtherModel(t: Double) async {
            await ReferenceImage.renderStonesAndSave(HeldCardPrintStill(t: t, sealedModel: OldPrintObject.self),
                                                     named: "print-old-print-\(Int((t * 100).rounded()))",
                                                     config: ReferenceConfig(scheme: .paper))
        }

        /// A chosen `classic` has no mark: its print is the swap alone.
        @Test
        func printClassic() async {
            await ReferenceImage.renderStonesAndSave(HeldCardPrintStill(t: 0.5, sealedModel: ClassicObject.self),
                                                     named: "print-classic-50", config: ReferenceConfig(scheme: .paper))
        }
    }
}
