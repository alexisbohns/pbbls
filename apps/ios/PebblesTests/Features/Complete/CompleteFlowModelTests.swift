import Foundation
import Testing
@testable import Pebbles

@Suite("CompleteFlowModel")
@MainActor
struct CompleteFlowModelTests {

    private final class Recorder { var taps: [TapHaptic] = [] }

    private func model() -> (CompleteFlowModel, Recorder) {
        let recorder = Recorder()
        return (CompleteFlowModel(haptic: { recorder.taps.append($0) }), recorder)
    }

    @Test("a success opens the success step, and the ceremony plays the haptic")
    func success() {
        let (model, recorder) = model()
        let result = CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil)
        model.succeed(with: result, cardChoice: cardChoice())
        #expect(model.step == .success)
        #expect(model.completed == result)
        #expect(recorder.taps.isEmpty)
    }

    @Test("a success owes one achievement check, taken once; a quiet one owes none")
    func achievementCheckIsOwedOnce() {
        let (model, _) = model()
        #expect(!model.takePendingAchievementCheck())
        model.succeed(with: CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil), cardChoice: cardChoice())
        #expect(model.takePendingAchievementCheck())
        #expect(!model.takePendingAchievementCheck())

        let (quiet, _) = self.model()
        quiet.succeed(with: CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil), cardChoice: cardChoice(),
                      quiet: true)
        #expect(!quiet.takePendingAchievementCheck())
    }

    @Test("closing marks the flow as leaving, silently")
    func closing() {
        let (model, recorder) = model()
        #expect(!model.isClosing)
        model.beginClosing()
        #expect(model.isClosing)
        #expect(recorder.taps.isEmpty)
    }
}

// MARK: - The card phase (moment objects, Task 6)

extension CompleteFlowModelTests {

    private static let momentId = UUID(uuidString: "00000000-0000-4000-C0DE-000000000006") ?? UUID()

    /// A no-photo moment with words: the row offers telegram, tag and classic.
    private func cardChoice() -> CardChoiceModel {
        let snapshot = ObjectReferenceFixtures.noPhotoWords
        return CardChoiceModel(momentId: Self.momentId, snapshot: snapshot,
                               drawn: MomentObjectProposal.slug(for: snapshot, domainSlugs: [])) { _ in }
    }

    private func succeeded() -> (CompleteFlowModel, Recorder) {
        let (model, recorder) = model()
        model.succeed(with: CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil), cardChoice: cardChoice())
        return (model, recorder)
    }

    @Test("a success opens on the ceremony, holding the card choice")
    func succeedStartsOnCeremony() {
        let (model, _) = succeeded()
        #expect(model.step == .success)
        #expect(model.successPhase == .ceremony)
        #expect(model.cardChoice != nil)
    }

    @Test("the card phase only moves forward, and only after a success")
    func showCardMovesForward() {
        let (early, _) = model()
        early.showCard()
        #expect(early.successPhase == .ceremony)

        let (model, _) = succeeded()
        model.showCard()
        #expect(model.successPhase == .card)
        model.showCard()
        #expect(model.successPhase == .card)
        #expect(model.step == .success)
    }

    @Test("no way back from the card: a late tap on the sentence does nothing, silently")
    func noWayBackFromCard() async {
        let (model, recorder) = succeeded()
        model.showCard()
        let taps = recorder.taps
        #expect(!model.goBack())
        model.send(.back)
        await model.answer(.duration(2))
        #expect(model.draft.isEmpty)
        #expect(model.step == .success)
        #expect(model.successPhase == .card)
        #expect(recorder.taps == taps)
    }

    @Test("words saved from the ceremony mark the content stale")
    func wordsEditMarksContentStale() {
        let (model, _) = succeeded()
        #expect(!model.contentStale)
        model.momentEdited()
        #expect(model.contentStale)
    }

    @Test("leaving from Capture or Home opens the moment on the Path")
    func exitFromCaptureOpens() {
        let (model, _) = succeeded()
        let id = UUID()
        #expect(model.exit(landing: .openOnPath, momentId: id) == .dismissAndOpen(id))
    }

    @Test("leaving from the held page only dismisses: its print is the landing")
    func exitFromHeldPageStays() {
        let (model, _) = succeeded()
        #expect(model.exit(landing: .stayOnHost, momentId: UUID()) == .dismiss)
    }
}
