import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The card picker, "Its card" (stack 3, Task 5): a photo moment of the
    /// family domain opened on its proposal `old-print` (row: instant, old
    /// print, tag, classic), words with no photo on `telegram`, a voice with
    /// no photo on `cassette`, a failed save (the error line and "Try again"),
    /// and words at `.accessibility2`. A frozen model over the fixture photos;
    /// the snapshots carry their ratios, so nothing is probed.
    @Suite("Moment card picker references")
    @MainActor
    struct MomentCardPickerReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func pickerPhotoFamily(scheme: ReferenceScheme) async {
            let snapshot = ObjectReferenceFixtures.photo(.portrait)
            let drawn = MomentObjectProposal.slug(for: snapshot, domainSlugs: ["family"])
            await render(model(snapshot, drawn: drawn), named: "picker-photo-family",
                         config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func pickerWords(scheme: ReferenceScheme) async {
            let snapshot = ObjectReferenceFixtures.noPhotoWords
            await render(model(snapshot, drawn: proposal(snapshot)), named: "picker-words",
                   config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func pickerVoice(scheme: ReferenceScheme) async {
            let snapshot = ObjectReferenceFixtures.noPhotoVoice
            await render(model(snapshot, drawn: proposal(snapshot)), named: "picker-voice",
                   config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func pickerFailed(scheme: ReferenceScheme) async {
            let snapshot = ObjectReferenceFixtures.noPhotoWords
            let failing = CardChoiceModel(momentId: Self.momentId, snapshot: snapshot, drawn: proposal(snapshot)) { _ in
                throw PickerSaveFailed()
            }
            failing.select(TagObject.slug)
            _ = await failing.confirm()
            #expect(failing.phase == .failed)
            await render(failing, named: "picker-failed", config: ReferenceConfig(scheme: scheme))
        }

        @Test func pickerLargeType() async {
            let snapshot = ObjectReferenceFixtures.noPhotoWords
            await render(model(snapshot, drawn: proposal(snapshot)), named: "picker-words",
                   config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        private static let momentId = UUID(uuidString: "00000000-0000-4000-F0B3-000000000001") ?? UUID()

        private func proposal(_ snapshot: MomentObjectSnapshot) -> String {
            MomentObjectProposal.slug(for: snapshot, domainSlugs: [])
        }

        private func model(_ snapshot: MomentObjectSnapshot, drawn: String) -> CardChoiceModel {
            CardChoiceModel(momentId: Self.momentId, snapshot: snapshot, drawn: drawn) { _ in }
        }

        private func render(_ model: CardChoiceModel, named name: String, config: ReferenceConfig,
                            sourceLocation: SourceLocation = #_sourceLocation) async {
            let context = ObjectReferenceFixtures.context(model.snapshot, form: .path)
            let view = MomentCardPickerContent(model: model, context: context, width: ReferenceConfig.phoneWidth,
                                               rowScrolls: false)
                .background(Color.pebbles.surface)
                .environment(\.spineSnapSource, SpineFixturePhotos.source)
                .environment(\.objectDateLocale, ObjectReferenceFixtures.dateLocale)
            await ReferenceImage.renderStonesAndSave(view, named: name, config: config, sourceLocation: sourceLocation)
        }
    }
}

private struct PickerSaveFailed: Error {}
