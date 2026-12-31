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

    @Test("the valence step arrives empty and Continue is gated on a pick")
    func noSeed() {
        let (model, recorder) = model()
        #expect(model.step == .valence)
        #expect(model.draft.valence == nil)
        #expect(!model.isAnswered)
        model.advance()
        #expect(model.step == .valence)
        #expect(recorder.taps == [.warning])
        model.select(valence: .highlightMedium)
        #expect(model.isAnswered)
        model.advance()
        #expect(model.step == .emotion)
    }

    @Test("valence commits in place; emotion commits and advances to life")
    func tiles() {
        let (model, recorder) = model()
        model.select(valence: .highlightLarge)
        #expect(model.step == .valence)
        model.advance()
        #expect(model.step == .emotion)
        model.select(emotionId: UUID())
        #expect(model.step == .life)
        #expect(recorder.taps == [.selection, .advance, .selection])
    }

    @Test("domains toggle up to three, in tap order; the fourth is refused with a warning")
    func toggleDomain() {
        let (model, recorder) = model()
        let ids = (0..<4).map { _ in UUID() }
        ids.forEach { model.toggleDomain($0) }
        #expect(model.draft.domainIds == Array(ids.prefix(3)))
        #expect(recorder.taps.last == .warning)
        model.toggleDomain(ids[0])
        #expect(model.draft.domainIds == [ids[1], ids[2]])
    }

    @Test("life is answered with a domain; souls are optional")
    func lifeAnswered() {
        let (model, _) = model()
        model.go(to: .life)
        #expect(!model.isAnswered)
        model.toggleSoul(UUID())
        #expect(!model.isAnswered)
        model.toggleDomain(UUID())
        #expect(model.isAnswered)
    }

    @Test("a mandatory step blocks advance with a warning")
    func gated() {
        let (model, recorder) = model()
        model.advance()
        #expect(model.step == .valence)
        #expect(recorder.taps == [.warning])
    }

    @Test("souls toggle on the life step without advancing; collection selects in place")
    func optionalPicks() {
        let (model, recorder) = model()
        model.go(to: .life)
        let soul = UUID()
        model.toggleSoul(soul)
        #expect(model.step == .life)
        #expect(model.draft.soulIds == [soul])
        model.toggleSoul(soul)
        #expect(model.draft.soulIds.isEmpty)
        let collection = UUID()
        model.select(collectionId: collection)
        #expect(model.step == .life)
        #expect(model.draft.collectionId == collection)
        model.select(collectionId: nil)
        #expect(model.draft.collectionId == nil)
        #expect(recorder.taps == [.selection, .selection, .selection, .selection])
    }

    @Test("setSouls mirrors the chooser's order without a haptic of its own; life never advances past itself")
    func setSouls() {
        let (model, recorder) = model()
        model.go(to: .life)
        let first = UUID()
        let second = UUID()
        model.setSouls([first, second])
        #expect(model.draft.soulIds == [first, second])
        model.setSouls([first, second])
        model.setSouls([second, first])
        #expect(model.draft.soulIds == [second, first])
        #expect(recorder.taps.isEmpty)
        model.toggleDomain(UUID())
        model.advance()
        #expect(model.step == .life)
    }

    @Test("back preserves answers")
    func backKeepsAnswers() {
        let (model, _) = model()
        model.go(to: .life)
        let domain = UUID()
        model.toggleDomain(domain)
        model.back()
        #expect(model.step == .emotion)
        #expect(model.draft.domainIds == [domain])
    }

    @Test("restore sanitizes and lands on the first unanswered mandatory step")
    func restore() {
        let (model, _) = model()
        var saved = CompleteDraft()
        saved.valence = .neutralSmall
        saved.emotionId = UUID()
        saved.soulIds = [UUID()]
        saved.collectionId = UUID()
        model.restore(saved, known: .init(collectionIds: []))
        #expect(model.step == .life)
        #expect(model.draft.collectionId == nil)
        #expect(model.draft.soulIds == saved.soulIds)
        saved.domainIds = [UUID()]
        model.restore(saved, known: .init(collectionIds: []))
        #expect(model.step == .life)
    }

    @Test("the autosave is the draft, nothing is held back")
    func autosaveIsDraft() {
        let (model, _) = model()
        #expect(model.draftToAutosave.isEmpty)
        model.select(valence: .lowlightSmall)
        #expect(model.draftToAutosave == model.draft)
        #expect(model.draftToAutosave.valence == .lowlightSmall)
    }

    @Test("a restore without a valence lands on an empty valence step")
    func restoreWithoutValence() {
        let (model, _) = model()
        var noValence = CompleteDraft()
        noValence.soulIds = [UUID()]
        let soul = noValence.soulIds[0]
        model.restore(noValence, known: .init(collectionIds: []))
        #expect(model.step == .valence)
        #expect(model.draft.valence == nil)
        #expect(model.draftToAutosave.soulIds == [soul])
    }

    @Test("success goes to the success step and the ceremony plays the haptic; failure stays put")
    func outcomes() {
        let (model, recorder) = model()
        model.go(to: .life)
        model.beginCompleting()
        model.fail("nope")
        #expect(model.step == .life)
        #expect(model.completeError == "nope")
        model.beginCompleting()
        #expect(model.completeError == nil)
        let result = CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil)
        model.succeed(with: result, cardChoice: cardChoice())
        #expect(model.step == .success)
        #expect(model.completed == result)
        #expect(recorder.taps.suffix(1) == [.warning])
        #expect(!recorder.taps.contains(.success))
    }

    @Test("a success owes one achievement check, taken once; a quiet one owes none")
    func achievementCheckIsOwedOnce() {
        let (model, _) = model()
        #expect(!model.takePendingAchievementCheck())
        model.beginCompleting()
        model.succeed(with: CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil), cardChoice: cardChoice())
        #expect(model.takePendingAchievementCheck())
        #expect(!model.takePendingAchievementCheck())

        let (quiet, _) = self.model()
        quiet.beginCompleting()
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

    @Test("quiet success does not buzz")
    func quietSuccessIsSilent() {
        let (model, recorder) = model()
        model.beginCompleting()
        let result = CompletionResult(pebbleId: UUID(), karmaDelta: 4, glyph: nil)
        model.succeed(with: result, cardChoice: cardChoice(), quiet: true)
        #expect(model.step == .success)
        #expect(model.completed == result)
        #expect(!recorder.taps.contains(.success))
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
        model.go(to: .life)
        model.beginCompleting()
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

    @Test("no way back from the card: back and advance do nothing, silently")
    func noWayBackFromCard() {
        let (model, recorder) = succeeded()
        model.showCard()
        let taps = recorder.taps
        model.back()
        model.advance()
        #expect(model.step == .success)
        #expect(model.successPhase == .card)
        #expect(recorder.taps == taps)
    }

    @Test("the card choice never enters the autosaved draft")
    func cardIsNotDrafted() {
        let (model, _) = succeeded()
        model.showCard()
        let before = model.draftToAutosave
        model.cardChoice?.select(TagObject.slug)
        #expect(model.cardChoice?.selection == TagObject.slug)
        #expect(model.draftToAutosave == before)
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

// MARK: - Who was there (the moment's people)

extension CompleteFlowModelTests {

    private struct Offline: Error {}

    @Test("the strip starts from the moment's people, and an old draft adds its own")
    func anOldDraftAddsItsPeople() async throws {
        let lea = UUID(), tom = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea, tom])
        var saved = CompleteDraft()
        saved.valence = .neutralSmall
        saved.soulIds = [ana, tom]
        model.restore(saved, known: .init(collectionIds: []))
        #expect(model.draft.soulIds == [lea, tom, ana])

        var writes: [[UUID]] = []
        try await model.savePeople(read: { [lea, tom] }, write: { writes.append($0) })
        #expect(writes == [[lea, tom, ana]])
        // A retry after a failed completion does not write them again.
        try await model.savePeople(read: { throw Offline() }, write: { writes.append($0) })
        #expect(writes.count == 1)
    }

    @Test("a draft restored before the people are known is joined too")
    func peopleAfterTheRestore() {
        let lea = UUID(), ana = UUID()
        let (model, _) = model()
        var saved = CompleteDraft()
        saved.soulIds = [ana]
        model.restore(saved, known: .init(collectionIds: []))
        model.start(people: [lea])
        #expect(model.draft.soulIds == [lea, ana])
    }

    @Test("the moment's own people make no draft; those added stay in it until they are saved")
    func autosaveHoldsOnlyTheAdded() async throws {
        let lea = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        #expect(model.draftToAutosave.isEmpty)
        model.toggleSoul(ana)
        #expect(model.draftToAutosave.soulIds == [ana])
        await #expect(throws: Offline.self) {
            try await model.savePeople(read: { [lea] }, write: { _ in throw Offline() })
        }
        #expect(model.draftToAutosave.soulIds == [ana])
        try await model.savePeople(read: { [lea] }, write: { _ in })
        #expect(model.draftToAutosave.soulIds.isEmpty)
    }

    @Test("an untouched set is not written, in any order; an emptied one is")
    func unchangedPeopleAreNotWritten() async throws {
        let lea = UUID(), tom = UUID()
        let (model, _) = model()
        model.start(people: [lea, tom])
        model.setSouls([tom, lea])
        var writes: [[UUID]] = []
        try await model.savePeople(read: { [lea, tom] }, write: { writes.append($0) })
        #expect(writes.isEmpty)
        model.setSouls([])
        try await model.savePeople(read: { [lea, tom] }, write: { writes.append($0) })
        #expect(writes == [[]])
    }

    @Test("people that cannot be read are never overwritten")
    func unknownPeopleBlockTheWrite() async throws {
        let lea = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: nil)
        model.toggleSoul(ana)
        var writes: [[UUID]] = []
        await #expect(throws: Offline.self) {
            try await model.savePeople(read: { throw Offline() }, write: { writes.append($0) })
        }
        #expect(writes.isEmpty)
        // Read at last: Léa was there, and stays.
        try await model.savePeople(read: { [lea] }, write: { writes.append($0) })
        #expect(writes == [[lea, ana]])
    }

    @Test("someone deleted meanwhile leaves the strip, the others stay")
    func goneSoulLeavesTheStrip() {
        let lea = UUID(), tom = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        model.toggleSoul(tom)
        model.toggleSoul(ana)
        // Léa is the moment's own: a list without her proves nothing.
        model.keepSouls(among: [ana])
        #expect(model.draft.soulIds == [lea, ana])
    }

    @Test("after a lost answer the strip is written again, even set back to what it was")
    func lostPeopleAnswer() async throws {
        let lea = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        model.setSouls([lea, ana])
        await #expect(throws: Offline.self) {
            try await model.savePeople(read: { [lea] }, write: { _ in throw Offline() })
        }
        #expect(model.peopleUnsure)
        model.setSouls([lea])
        var writes: [[UUID]] = []
        try await model.savePeople(read: { [lea, ana] }, write: { writes.append($0) })
        #expect(writes == [[lea]])
        #expect(!model.peopleUnsure)
    }

    @Test("the strip does not move while the pebble is being made")
    func stripIsStillWhileCompleting() {
        let lea = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        model.beginCompleting()
        model.toggleSoul(ana)
        #expect(model.draft.soulIds == [lea])
        model.setSouls([])
        #expect(model.draft.soulIds == [lea])
        model.fail("x")
        model.toggleSoul(ana)
        #expect(model.draft.soulIds == [lea, ana])
    }

    @Test("someone noted on another device while the flow was open stays, and joins the strip")
    func flowKeepsWhoWasNotedElsewhere() async throws {
        let lea = UUID(), tom = UUID(), ana = UUID(), zoe = UUID()
        let (model, _) = model()
        model.start(people: [lea, tom])
        var saved = CompleteDraft()
        saved.soulIds = [ana]
        model.restore(saved, known: .init(collectionIds: []))
        model.toggleSoul(lea)
        var writes: [[UUID]] = []
        let wrote = try await model.savePeople(read: { [lea, tom, zoe] }, write: { writes.append($0) })
        #expect(wrote)
        #expect(writes == [[tom, zoe, ana]])
        #expect(model.momentPeople == [tom, zoe, ana])
        #expect(model.draft.soulIds == [tom, zoe, ana])
    }

    @Test("the read before the write fails: nothing is written, the strip and its draft stay")
    func flowWritesNothingUnread() async throws {
        let lea = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        model.toggleSoul(ana)
        var writes: [[UUID]] = []
        await #expect(throws: Offline.self) {
            try await model.savePeople(read: { throw Offline() }, write: { writes.append($0) })
        }
        #expect(writes.isEmpty)
        #expect(model.draft.soulIds == [lea, ana])
        #expect(model.draftToAutosave.soulIds == [ana])
        #expect(!model.peopleUnsure)
    }

    @Test("a list without someone of the draft drops nobody; the refusal and a fresh list do")
    func oldListKeepsTheDraft() async throws {
        let lea = UUID(), tom = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        var saved = CompleteDraft()
        saved.soulIds = [tom]
        // Tom was created inline and the refresh after it failed: the list is without him.
        model.restore(saved, known: .init(collectionIds: []))
        #expect(model.draft.soulIds == [lea, tom])
        #expect(model.draftToAutosave.soulIds == [tom])
        model.keepSouls(among: [lea])
        #expect(model.draftToAutosave.soulIds.isEmpty)
    }

    @Test("with the people unknown, someone of the draft taken off the strip is taken off the moment too")
    func takenOffWhileUnknown() async throws {
        let lea = UUID(), ana = UUID(), tom = UUID()
        let (model, _) = model()
        model.start(people: nil)
        var saved = CompleteDraft()
        saved.soulIds = [ana, tom]
        model.restore(saved, known: .init(collectionIds: []))
        model.toggleSoul(ana)
        var writes: [[UUID]] = []
        try await model.savePeople(read: { [lea, ana] }, write: { writes.append($0) })
        #expect(writes == [[lea, tom]])
    }
}

// MARK: - A draft that comes back after the flow was started

extension CompleteFlowModelTests {

    /// What waits on disk: other answers, and Tom.
    private func waiting(_ people: [UUID]) -> CompleteDraft {
        var saved = CompleteDraft()
        saved.valence = .neutralSmall
        saved.emotionId = UUID()
        saved.soulIds = people
        return saved
    }

    @Test("a flow started before the draft could be read keeps its answers, and the draft's people reach the moment")
    func lateDraftKeepsItsPeople() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("late-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = CompleteDraftStore(directory: dir)
        let moment = UUID(), owner = UUID(), lea = UUID(), tom = UUID(), emotion = UUID(), domain = UUID()
        store.save(waiting([tom]), momentId: moment, ownerId: owner)
        let autosave = CompleteAutosave(store: store, momentId: moment, ownerId: { owner })

        // Opened on a slow network: a valence before the reference data.
        let (model, _) = model()
        model.start(people: [lea])
        model.select(valence: .lowlightSmall)
        model.advance()
        #expect(!model.hasRestored, "nothing may be saved over the file yet")
        // The reference data arrives.
        model.restore(store.load(momentId: moment, ownerId: owner), known: .init(collectionIds: []))
        #expect(model.hasRestored)
        #expect(model.draft.valence == .lowlightSmall)
        #expect(model.draft.emotionId == nil)
        #expect(model.step == .emotion)
        #expect(model.draft.soulIds == [lea, tom])

        model.select(emotionId: emotion)
        model.toggleDomain(domain)
        autosave.schedule(model.draftToAutosave)
        autosave.flush()
        #expect(store.load(momentId: moment, ownerId: owner)?.soulIds == [tom], "Tom waits until he is written")
        var writes: [[UUID]] = []
        try await model.savePeople(read: { [lea] }, write: { writes.append($0) })
        #expect(writes == [[lea, tom]])
    }

    @Test("someone taken off or added before the draft came back keeps that last choice")
    func lateDraftBowsToTheChoice() async throws {
        let lea = UUID(), tom = UUID(), ana = UUID(), zoe = UUID()
        let (model, _) = model()
        model.start(people: [lea, tom])
        model.select(valence: .lowlightSmall)
        model.toggleSoul(tom)
        model.toggleSoul(ana)
        model.restore(waiting([tom, ana, zoe]), known: .init(collectionIds: []))
        #expect(model.draft.soulIds == [lea, ana, zoe])
        // Zoé, whom the draft brought, can be taken off like anyone.
        model.toggleSoul(zoe)
        var writes: [[UUID]] = []
        try await model.savePeople(read: { [lea, tom, zoe] }, write: { writes.append($0) })
        #expect(writes == [[lea, ana]])
    }

    @Test("a chooser opened before the draft came back takes off nobody it did not show")
    func lateDraftBehindTheChooser() {
        let lea = UUID(), tom = UUID(), ana = UUID()
        let (model, _) = model()
        model.start(people: [lea])
        model.select(valence: .lowlightSmall)
        model.willChooseSouls()
        model.restore(waiting([tom]), known: .init(collectionIds: []))
        model.setSouls([ana])
        #expect(model.draft.soulIds == [ana, tom])
        // Shown this time, he can be taken off.
        model.willChooseSouls()
        model.setSouls([ana])
        #expect(model.draft.soulIds == [ana])
    }
}
