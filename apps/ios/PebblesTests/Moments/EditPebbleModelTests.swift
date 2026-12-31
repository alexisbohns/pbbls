import Foundation
import Supabase
import Testing
@testable import Pebbles

/// Editing a pebble (spec F24) on a server that can fail, lose its answer, or have changed meanwhile.
@Suite("Edit pebble")
@MainActor
struct EditPebbleModelTests: KeepFixtures {

    @MainActor
    private final class Phone {
        let server = FakeMomentServer()
        let moment: UUID
        var clock = ContinuousClock.now
        var taps: [TapHaptic] = []
        /// What the pebble earned: each new answer that reaches the server adds one.
        var karma = 4
        var whileSettling: () async -> Void = {}
        var onKarma: () -> Void = {}

        init(_ payload: SaveMomentPayload, _ pebble: FakeMomentServer.Pebble) {
            server.seed(payload)
            moment = server.moments[0].id
            server.pebbles[moment] = pebble
        }

        var pebble: FakeMomentServer.Pebble? { server.pebbles[moment] }

        func wait(_ milliseconds: Int = 300) { clock += .milliseconds(milliseconds) }

        func edit() throws -> EditPebbleModel {
            try #require(EditPebbleModel(
                detail: try server.detail(moment),
                server: EditPebbleServer(
                    moment: { try self.server.detail(self.moment) },
                    complete: { payload in
                        let before = self.pebble
                        defer { if self.pebble != before { self.karma += 1 } }
                        return try await self.server.complete(payload)
                    },
                    karma: { _ in
                        self.onKarma()
                        return self.karma
                    }),
                haptic: { self.taps.append($0) }, now: { self.clock },
                pause: {
                    await self.whileSettling()
                    self.wait()
                }))
        }
    }

    private let joy = UUID(), calm = UUID(), fear = UUID(), autumn = UUID(), wins = UUID()
    private let four = (0..<4).map { _ in UUID() }

    private func phone() -> Phone {
        let phone = Phone(payload(), FakeMomentServer.Pebble(
            id: UUID(), intensity: 3, positiveness: 1, emotionIds: [joy, calm], domainIds: four,
            collectionIds: [autumn, wins], skin: "telegram"))
        phone.server.collections = [autumn, wins]
        return phone
    }

    /// One answer changed, and back on the page.
    private func change(_ model: EditPebbleModel, on phone: Phone, duration: Int = 2) async {
        model.open(at: .duration)
        phone.wait()
        await model.answer(.duration(duration))
        phone.wait()
        model.closeSentence()
        phone.wait()
    }

    // MARK: What is saved

    @Test func anUnchangedPebbleCannotBeSaved() async throws {
        let phone = phone()
        let model = try phone.edit()
        #expect(!model.canSave)
        #expect(!model.isDirty)
        // The sentence's own button then only leaves.
        #expect(await model.save() == .unchanged)
        #expect(phone.server.completions.isEmpty)
    }

    @Test func savingSendsOnlyWhatChanged() async throws {
        let phone = phone()
        let before = try #require(phone.pebble)
        let model = try phone.edit()
        await change(model, on: phone)
        #expect(model.canSave)
        #expect(await model.save() == .written(karma: 1))
        var asked = CompletePebblePayload(momentId: phone.moment)
        asked.intensity = 2
        #expect(phone.server.completions == [asked])
        var after = before
        after.intensity = 2
        #expect(phone.pebble == after, "the second emotion, the fourth domain and the card stay")
    }

    @Test func anAnswerPutBackIsNoChange() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        #expect(model.isDirty)
        await change(model, on: phone, duration: 3)
        #expect(!model.isDirty && !model.canSave)
    }

    @Test func anUnfinishedSentenceCannotBeSaved() throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .emotion)
        phone.wait()
        model.send(.emotion(joy))
        model.send(.emotion(calm))
        #expect(model.isDirty && !model.canSave)
    }

    @Test func aCollectionIsSavedAlone() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.file(in: wins)
        _ = await model.save()
        var asked = CompletePebblePayload(momentId: phone.moment)
        asked.collectionIds = [wins]
        #expect(phone.server.completions == [asked])
    }

    @Test func aCollectionDeletedElsewhereIsSaid() async throws {
        let phone = phone()
        let model = try phone.edit()
        phone.server.collections = [autumn]
        model.file(in: wins)
        #expect(await model.save() == nil)
        #expect(model.failure?.message == MomentWriteError.collectionNotOwned.userMessage)
        #expect(model.failure?.canRetry == true)
    }

    // MARK: Twice, and lost answers

    @Test func aDoubleTapSavesOnce() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        var second: EditPebbleModel.Outcome?
        phone.server.onComplete = {
            #expect(model.isSaving)
            second = await model.save()
        }
        #expect(await model.save() == .written(karma: 1))
        #expect(second == nil)
        // The sheet is on its way out: still locked.
        #expect(await model.save() == nil)
        #expect(phone.server.completions.count == 1)
    }

    @Test func aFailedSaveKeepsTheAnswersAndCanBeTriedAgain() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.completionFaults = [.neverArrived]
        #expect(await model.save() == nil)
        #expect(model.failure?.canRetry == true)
        #expect(model.draft.intensity == 2)
        #expect(!model.isSaving && model.canSave)
        #expect(await model.save() == .written(karma: 1))
        #expect(model.failure == nil)
    }

    @Test func aLostAnswerIsFoundAndNotSaidToFail() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.completionFaults = [.lostAnswer]
        #expect(await model.save() == .written(karma: 1))
        #expect(phone.server.completions.count == 1)
    }

    @Test("lost, and the check too: trying again writes the same values on the same pebble, counted once")
    func tryingAgainAfterALostAnswer() async throws {
        let phone = phone()
        let id = try #require(phone.pebble).id
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.completionFaults = [.lostAnswer]
        phone.server.onComplete = { phone.server.readsFail = true }
        #expect(await model.save() == nil)
        #expect(model.isBehind)
        phone.server.onComplete = {}
        phone.server.readsFail = false
        #expect(await model.save() == .written(karma: 1))
        #expect(phone.server.completions.count == 2)
        #expect(phone.server.completions.first == phone.server.completions.last)
        #expect(phone.pebble?.id == id && phone.server.pebbles.count == 1)
    }

    @Test("an answer put back after a lost save is sent back: the server may hold the other one")
    func puttingBackAfterALostAnswer() async throws {
        let phone = phone()
        let before = try #require(phone.pebble)
        let model = try phone.edit()
        await change(model, on: phone)
        model.file(in: nil)
        phone.server.completionFaults = [.lostAnswer]
        phone.server.onComplete = { phone.server.readsFail = true }
        #expect(await model.save() == nil)
        phone.server.onComplete = {}
        phone.server.readsFail = false
        await change(model, on: phone, duration: 3)
        model.file(in: autumn)
        #expect(model.isDirty && model.canSave)
        _ = await model.save()
        #expect(phone.pebble == before, "both collections too")
    }
}

// MARK: Changed or removed elsewhere

extension EditPebbleModelTests {
    @Test func aPebbleRemovedElsewhereIsNotMadeAgain() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.pebbles = [:]
        #expect(await model.save() == nil)
        #expect(model.gone == .pebble)
        #expect(model.failure == .pebbleGone)
        #expect(model.failure?.canRetry == false)
        #expect(phone.server.completions.isEmpty && phone.server.pebbles.isEmpty)
        #expect(!model.canSave && model.isBehind)
        #expect(await model.save() == nil)
        #expect(model.leave(), "nothing is left to keep: no question")
    }

    @Test func aPebbleRemovedDuringTheSaveIsNotMadeAgain() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.onComplete = { phone.server.pebbles = [:] }
        #expect(await model.save() == nil)
        #expect(model.gone == .pebble)
        #expect(phone.server.pebbles.isEmpty)
    }

    @Test("the pebble is looked for last: nothing is read between that and the write")
    func aPebbleRemovedDuringTheReadsIsNotMadeAgain() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.onKarma = { phone.server.pebbles = [:] }
        #expect(await model.save() == nil)
        #expect(model.gone == .pebble)
        #expect(phone.server.completions.isEmpty)
    }

    @Test func aPebbleRemovedThenMadeAgainElsewhereIsLeftAlone() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        let other = FakeMomentServer.Pebble(id: UUID(), intensity: 1, positiveness: 0, emotionIds: [fear],
                                            domainIds: [four[0]])
        phone.server.pebbles[phone.moment] = other
        #expect(await model.save() == nil)
        #expect(model.gone == .pebble)
        #expect(phone.pebble == other)
    }

    @Test func aMomentDeletedElsewhereIsSaid() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.delete(phone.moment)
        #expect(await model.save() == nil)
        #expect(model.gone == .moment)
        #expect(model.failure?.message == MomentWriteError.momentNotFound.userMessage)
        #expect(phone.server.completions.isEmpty)
    }

    @Test func whatChangedElsewhereStays() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.pebbles[phone.moment]?.emotionIds = [fear]
        phone.server.pebbles[phone.moment]?.positiveness = -1
        _ = await model.save()
        #expect(phone.pebble?.emotionIds == [fear])
        #expect(phone.pebble?.positiveness == -1)
        #expect(phone.pebble?.intensity == 2)
    }

    @Test func offlineNothingIsSent() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.readsFail = true
        #expect(await model.save() == nil)
        #expect(model.failure?.canRetry == true)
        #expect(phone.server.completions.isEmpty)
        #expect(!model.isBehind)
    }

    // MARK: Leaving

    @Test func leavingAsksOnlyWithAChange() async throws {
        let phone = phone()
        let model = try phone.edit()
        #expect(!model.holdsSheet)
        #expect(model.leave())
        await change(model, on: phone)
        #expect(model.holdsSheet)
        #expect(!model.leave())
        #expect(model.asksToLeave)
    }

    @Test func aRunningSaveCannotBeLeft() async throws {
        let phone = phone()
        let model = try phone.edit()
        await change(model, on: phone)
        phone.server.onComplete = {
            #expect(model.holdsSheet)
            #expect(!model.leave())
            #expect(!model.asksToLeave)
            model.file(in: nil)
            model.open(at: .domain)
            #expect(!model.isOpen)
            #expect(model.draft.collectionId == self.autumn)
        }
        #expect(await model.save() != nil)
    }

    // MARK: The sentence over the page

    @Test func backFromTheQuestionOpenedReturnsToThePage() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .polarity)
        #expect(model.isOpen && model.openedAt == .polarity && model.sentence.question == .polarity)
        phone.wait()
        await model.answer(.polarity(0))
        #expect(model.sentence.question == .emotion)
        phone.wait()
        model.goBack()
        #expect(model.isOpen && model.sentence.question == .polarity)
        phone.wait()
        model.goBack()
        #expect(!model.isOpen)
        #expect(model.draft.positiveness == 0, "going back erases nothing")
    }

    @Test func closingWhileAnAnswerSettlesKeepsItAndGoesNoFurther() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .duration)
        phone.wait()
        phone.whileSettling = { model.closeSentence() }
        await model.answer(.duration(1))
        #expect(!model.isOpen)
        #expect(model.draft.intensity == 1)
        #expect(model.sentence.question == .duration)
    }

    @Test("Save takes the place of Validate: the second of two quick taps saves nothing")
    func aDoubleTapOnValidateDoesNotSave() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .emotion)
        phone.wait()
        model.send(.emotion(calm))
        phone.wait()
        model.send(.validate)
        #expect(model.sentence.question == .domain)
        #expect(await model.save() == nil)
        #expect(phone.server.completions.isEmpty)
        phone.wait()
        #expect(await model.save() == .written(karma: 1))
    }

    @Test func aDoubleTapOnACellPicksItOnce() throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .emotion)
        phone.wait()
        model.send(.emotion(calm))
        phone.wait(120)
        model.send(.emotion(calm))
        #expect(model.draft.emotionIds == [joy])
        model.send(.emotion(fear))
        #expect(model.draft.emotionIds == [joy, fear])
    }
}
