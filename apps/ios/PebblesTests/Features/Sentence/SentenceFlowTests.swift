import Foundation
import Testing
@testable import Pebbles

/// The sentence on one phone, with its draft on disk and a server that can fail: taps, ways out, the write.
@Suite("Sentence flow")
@MainActor
struct SentenceFlowTests: KeepFixtures {

    /// One phone. `open()` is a fresh launch of the flow: the draft file is all that outlives the last one.
    @MainActor
    private final class Phone {
        let server = FakeMomentServer()
        let store: CompleteDraftStore
        let moment: UUID
        var account: UUID? = UUID()
        var clock = ContinuousClock.now
        var taps: [TapHaptic] = []
        var told: [String] = []
        /// Runs while an answer settles.
        var whileSettling: () async -> Void = {}
        private let directory: URL

        init(_ payload: SaveMomentPayload) {
            directory = FileManager.default.temporaryDirectory.appendingPathComponent("sentence-\(UUID().uuidString)")
            store = CompleteDraftStore(directory: directory)
            server.seed(payload)
            moment = server.moments[0].id
        }

        deinit { try? FileManager.default.removeItem(at: directory) }

        var file: CompleteDraft? { account.flatMap { store.load(momentId: moment, ownerId: $0) } }

        func wait(_ milliseconds: Int = 300) { clock += .milliseconds(milliseconds) }

        func launch() -> CompleteFlowModel {
            CompleteFlowModel(haptic: { self.taps.append($0) }, now: { self.clock }, pause: {
                await self.whileSettling()
                self.wait()
            })
        }

        func open(_ model: CompleteFlowModel, people: [UUID]? = []) async {
            await model.open(
                people: people,
                drafts: CompleteDraftKeeper(store: store, momentId: moment, account: { self.account }),
                server: server.pebbles(of: moment),
                listener: PeopleListener(
                    sending: { self.told.append("sending") },
                    saved: { self.told.append("saved \($0.map(\.name).joined(separator: " "))") },
                    unsure: { self.told.append("unsure") }))
            wait()
        }

        func open(people: [UUID]? = []) async -> CompleteFlowModel {
            let model = launch()
            await open(model, people: people)
            return model
        }
    }

    private let joy = UUID(), calm = UUID(), work = UUID()

    private func phone() -> Phone { Phone(payload()) }

    /// The four answers, one after the other.
    private func answerAll(_ model: CompleteFlowModel, on phone: Phone) async {
        await model.answer(.duration(2))
        phone.wait()
        await model.answer(.polarity(1))
        phone.wait()
        model.send(.emotion(joy))
        model.send(.emotion(calm))
        model.send(.validate)
        phone.wait()
        model.send(.domain(work))
        phone.wait()
    }

    private func answered() -> CompleteDraft {
        var draft = CompleteDraft()
        draft.valence = .highlightMedium
        draft.emotionIds = [joy, calm]
        draft.domainIds = [work]
        return draft
    }

    private func waiting(_ draft: CompleteDraft, on phone: Phone) throws {
        phone.store.save(draft, momentId: phone.moment, ownerId: try #require(phone.account))
    }

    private func made(_ model: CompleteFlowModel) async -> CompletionResult? {
        await model.make { "tag" }
    }

    // MARK: Taps

    @Test func fourAnswersMakeOnePebble() async throws {
        let phone = phone()
        let model = await phone.open()
        await answerAll(model, on: phone)
        #expect(model.draft == answered())
        let result = try #require(await made(model))
        let pebble = try #require(phone.server.pebbles[phone.moment])
        #expect(pebble.emotionIds == [joy, calm])
        #expect(pebble.domainIds == [work])
        #expect(pebble.intensity == 2 && pebble.positiveness == 1 && pebble.skin == "tag")
        #expect(result.pebbleId == pebble.id && result.karmaDelta == 4 && result.skin == "tag")
        #expect(phone.file == nil)
    }

    @Test func aTapSettlesBeforeTheQuestionLeaves() async {
        let phone = phone()
        let model = await phone.open()
        var seen: SentenceState?
        phone.whileSettling = { seen = model.sentence }
        await model.answer(.duration(3))
        #expect(seen?.question == .duration)
        #expect(seen?.draft.intensity == 3)
        #expect(model.sentence.question == .polarity)
    }

    @Test func aSecondTapDoesNotAnswerTheNextQuestion() async {
        let phone = phone()
        let model = await phone.open()
        phone.whileSettling = {
            await model.answer(.duration(1))
            model.send(.accept)
            _ = model.goBack()
        }
        await model.answer(.duration(3))
        phone.whileSettling = {}
        #expect(model.draft.intensity == 3)
        #expect(model.sentence.question == .polarity)
        // The next question has just come: still the same tap.
        await model.answer(.polarity(-1))
        model.send(.accept)
        #expect(model.draft.positiveness == nil)
        #expect(!model.goBack())
        #expect(model.sentence.question == .polarity)
        // A tap on the question that is leaving.
        phone.wait()
        await model.answer(.duration(1))
        #expect(model.sentence.question == .polarity)
        #expect(model.draft.intensity == 3 && model.draft.positiveness == nil)
    }

    @Test func aDoubleTapOnACellPicksItOnce() async throws {
        let phone = phone()
        var draft = CompleteDraft()
        draft.valence = .highlightMedium
        try waiting(draft, on: phone)
        let model = await phone.open()
        model.send(.emotion(joy))
        phone.wait(120)
        model.send(.emotion(joy))
        #expect(model.draft.emotionIds == [joy])
        model.send(.emotion(calm))
        #expect(model.draft.emotionIds == [joy, calm], "two cells may follow each other fast")
        phone.wait()
        model.send(.emotion(joy))
        #expect(model.draft.emotionIds == [calm], "later, it is another tap")
    }

    @Test func aDoubleTapOnValidateValidatesOnce() async throws {
        let phone = phone()
        var draft = answered()
        draft.domainIds = []
        draft.emotionIds = []
        try waiting(draft, on: phone)
        let model = await phone.open()
        model.send(.emotion(joy))
        model.send(.validate)
        #expect(model.sentence.question == .domain)
        model.send(.validate)
        model.send(.domain(work))
        #expect(model.draft.domainIds.isEmpty)
        #expect(model.sentence.question == .domain)
    }

    @Test func aDoubleTapOnBackGoesBackOnce() async throws {
        let phone = phone()
        var draft = CompleteDraft()
        draft.intensity = 2
        try waiting(draft, on: phone)
        let model = await phone.open()
        #expect(!model.goBack())
        #expect(model.sentence.question == .duration)
        #expect(!model.goBack(), "the second tap must not leave the sentence")
        phone.wait()
        #expect(model.goBack())
    }

    @Test func twoTapsOnSeeMyPebbleSendOneCall() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        var second: CompletionResult?
        phone.server.onComplete = {
            phone.server.onComplete = {}
            second = await made(model)
            #expect(!model.goBack())
            model.send(.domain(joy))
        }
        #expect(await made(model) != nil)
        #expect(second == nil)
        #expect(phone.server.completions.count == 1)
        #expect(model.draft == answered())
    }

    // MARK: Ways out

    @Test func everyAnswerIsOnDiskAsItIsGiven() async {
        let phone = phone()
        let model = await phone.open()
        phone.whileSettling = { #expect(phone.file?.intensity == 2, "a kill while it settles loses nothing") }
        await model.answer(.duration(2))
        phone.whileSettling = {}
        phone.wait()
        await model.answer(.polarity(1))
        phone.wait()
        model.send(.emotion(joy))
        #expect(phone.file == model.draft)
        // Killed here. The next launch comes back to it.
        let next = await phone.open()
        #expect(next.draft == model.draft)
        #expect(next.sentence.question == .domain)
    }

    @Test func untouchedLeavesNoFile() async {
        let phone = phone()
        let model = await phone.open()
        model.keep()
        model.beginClosing()
        #expect(phone.file == nil)
    }

    @Test func closingWhileAnAnswerSettlesKeepsIt() async {
        let phone = phone()
        let model = await phone.open()
        phone.whileSettling = { model.beginClosing() }
        await model.answer(.duration(3))
        #expect(phone.file?.intensity == 3)
        #expect(model.sentence.question == .duration)
    }

    @Test func aClosedListIsClosedWhateverTheClock() async throws {
        let phone = phone()
        var draft = CompleteDraft()
        draft.valence = .neutralSmall
        try waiting(draft, on: phone)
        let model = await phone.open()
        model.send(.accept)
        #expect(model.sentence.showsAll)
        model.closeAll()
        #expect(!model.sentence.showsAll)
    }

    @Test func aSentenceStartedBeforeItsFileCouldBeReadLosesNothing() async throws {
        let phone = phone()
        let ana = UUID()
        phone.server.known = [ana: "Ana"]
        var draft = answered()
        draft.pendingSoulIds = [ana]
        let account = phone.account
        try waiting(draft, on: phone)
        phone.account = nil
        let model = await phone.open()
        await model.answer(.duration(3))
        phone.wait()
        #expect(model.draft.emotionIds.isEmpty)
        phone.account = account
        #expect(phone.file == draft, "nothing is written over a file nobody read")
        await model.answer(.polarity(-1))
        #expect(model.draft.valence == .lowlightLarge, "the answers given here stay")
        #expect(model.draft.emotionIds == [joy, calm] && model.draft.domainIds == [work])
        #expect(model.sentence.question == .emotion)
        #expect(phone.file == model.draft)
        #expect(phone.file?.pendingSoulIds == [ana])
        phone.wait()
        model.send(.validate)
        phone.wait()
        #expect(await made(model) != nil)
        #expect(phone.server.souls[phone.moment]?.map(\.name) == ["Ana"])
    }

    @Test func anotherAccountNeverGetsTheFile() async {
        let phone = phone()
        let model = await phone.open()
        phone.account = UUID()
        await model.answer(.duration(3))
        #expect(phone.file == nil)
    }

    // MARK: The write fails

    @Test func aFailureKeepsTheSentence() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        phone.server.completionFaults = [.neverArrived]
        #expect(await made(model) == nil)
        #expect(model.step == .sentence && !model.isCompleting)
        #expect(model.sentence.question == .domain && model.draft == answered())
        #expect(model.failure == SentenceFailure(URLError(.notConnectedToInternet)))
        #expect(phone.file == answered())
        #expect(phone.taps.last == .warning)
        let result = try #require(await made(model))
        #expect(model.failure == nil)
        #expect(result.karmaDelta == 4)
    }

    @Test func aLostAnswerFindsThePebbleItMade() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        phone.server.completionFaults = [.lostAnswer]
        let result = try #require(await made(model))
        #expect(result.pebbleId == phone.server.pebbles[phone.moment]?.id)
        #expect(result.karmaDelta == 4)
        #expect(phone.server.completions.count == 1)
        #expect(phone.file == nil)
    }

    /// The answer is lost and so is the read after it: nothing is claimed, and the second press ends well.
    @Test func aSecondTryAfterALostAnswerIsTheSamePebble() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        phone.server.completionFaults = [.lostAnswer]
        phone.server.onComplete = { phone.server.readsFail = true }
        #expect(await made(model) == nil)
        #expect(model.failure == SentenceFailure(URLError(.networkConnectionLost)))
        #expect(phone.file == answered())
        let first = try #require(phone.server.pebbles[phone.moment])
        phone.server.onComplete = {}
        phone.server.readsFail = false
        // One answer changed in between.
        phone.wait()
        model.send(.domain(joy))
        let result = try #require(await made(model))
        #expect(result.pebbleId == first.id)
        #expect(result.karmaDelta == 4, "what this pebble earned, not zero")
        #expect(phone.server.pebbles.count == 1)
        #expect(phone.server.pebbles[phone.moment]?.domainIds == [work, joy])
    }

    @Test func aPebbleMadeOnAnotherDeviceMeanwhileKeepsItsCard() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        let collection = UUID()
        phone.server.pebbles[phone.moment] = .init(
            id: UUID(), intensity: 1, positiveness: 0, emotionIds: [calm], domainIds: [joy],
            collectionIds: [collection], skin: "instant")
        let result = try #require(await made(model))
        let pebble = try #require(phone.server.pebbles[phone.moment])
        #expect(result.pebbleId == pebble.id && result.skin == "instant")
        #expect(result.karmaDelta == 0, "this press earned nothing")
        #expect(pebble.emotionIds == [joy, calm] && pebble.intensity == 2)
        #expect(pebble.skin == "instant" && pebble.collectionIds == [collection])
    }

    /// A pebble is found after a lost answer, but it says something else: it is not this one.
    @Test func anotherPebbleIsNotTakenForThisOne() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        phone.server.completionFaults = [.neverArrived]
        phone.server.onComplete = {
            phone.server.pebbles[phone.moment] = .init(
                id: UUID(), intensity: 1, positiveness: 0, emotionIds: [self.calm], domainIds: [self.joy])
        }
        #expect(await made(model) == nil)
        #expect(model.failure != nil)
        #expect(phone.file == answered())
    }

    @Test func aMomentDeletedMeanwhileSaysSo() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        phone.server.delete(phone.moment)
        #expect(await made(model) == nil)
        #expect(model.failure?.message == MomentWriteError.momentNotFound.userMessage)
        #expect(model.failure?.canRetry == false)
        #expect(phone.server.pebbles.isEmpty)
    }

    @Test func aCollectionDeletedSinceTheOldDraftDoesNotStopThePebble() async throws {
        let phone = phone()
        var draft = answered()
        draft.collectionId = UUID()
        try waiting(draft, on: phone)
        let model = await phone.open()
        #expect(await made(model) != nil)
        #expect(model.draft.collectionId == nil)
        #expect(phone.server.pebbles[phone.moment]?.collectionIds == [])
    }

    @Test func aFlowClosedWhileItsPebbleIsMadeStillMakesIt() async throws {
        let phone = phone()
        try waiting(answered(), on: phone)
        let model = await phone.open()
        phone.server.onComplete = { model.beginClosing() }
        #expect(await made(model) != nil)
        model.keep()
        #expect(phone.file == nil, "no draft comes back over a pebble")
    }

    // MARK: An older draft's people

    @Test func anOldDraftsPeopleJoinTheMomentOnOpening() async throws {
        let phone = phone()
        let lea = UUID(), tom = UUID(), ana = UUID()
        phone.server.known = [lea: "Léa", tom: "Tom", ana: "Ana"]
        phone.server.souls[phone.moment] = [.init(id: lea, name: "Léa"), .init(id: tom, name: "Tom")]
        var draft = answered()
        draft.pendingSoulIds = [ana, tom]
        try waiting(draft, on: phone)
        // Tom was noted on another device: this phone knows only Léa.
        let model = await phone.open(people: [lea])
        #expect(phone.server.peopleWrites == [[lea, tom, ana]])
        #expect(model.draft.pendingSoulIds.isEmpty)
        #expect(phone.file == answered())
        #expect(model.peopleShown == [lea, tom, ana])
        #expect(phone.told.first == "sending" && phone.told.last?.hasPrefix("saved Léa Tom") == true)
        #expect(await made(model) != nil)
        #expect(phone.server.peopleWrites.count == 1)
    }

    @Test func peopleNotSavedStayInTheDraftAndGoBeforeThePebble() async throws {
        let phone = phone()
        let lea = UUID(), ana = UUID()
        phone.server.known = [lea: "Léa", ana: "Ana"]
        phone.server.souls[phone.moment] = [.init(id: lea, name: "Léa")]
        var draft = answered()
        draft.pendingSoulIds = [ana]
        try waiting(draft, on: phone)
        phone.server.peopleFaults = [.neverArrived, .neverArrived]
        let model = await phone.open(people: [lea])
        #expect(phone.told == ["sending", "unsure"])
        #expect(phone.file?.pendingSoulIds == [ana])
        #expect(await made(model) == nil, "the pebble waits for them")
        #expect(phone.server.completions.isEmpty)
        #expect(model.failure != nil && phone.file?.pendingSoulIds == [ana])
        var there: [String] = []
        phone.server.onComplete = { there = (phone.server.souls[phone.moment] ?? []).map(\.name) }
        #expect(await made(model) != nil)
        #expect(there == ["Léa", "Ana"])
    }

    @Test func aLostAnswerAboutPeopleIsAskedAgain() async throws {
        let phone = phone()
        let ana = UUID()
        phone.server.known = [ana: "Ana"]
        var draft = answered()
        draft.pendingSoulIds = [ana]
        try waiting(draft, on: phone)
        phone.server.peopleFaults = [.lostAnswer]
        let model = await phone.open()
        #expect(phone.file?.pendingSoulIds == [ana])
        #expect(await made(model) != nil)
        #expect(phone.server.peopleWrites == [[ana], [ana]])
    }

    @Test func peopleWithoutARead() async throws {
        let phone = phone()
        let ana = UUID()
        phone.server.known = [ana: "Ana"]
        var draft = answered()
        draft.pendingSoulIds = [ana]
        try waiting(draft, on: phone)
        phone.server.readsFail = true
        let model = await phone.open(people: nil)
        #expect(phone.server.peopleWrites.isEmpty, "a set nobody read is never replaced")
        #expect(model.peopleShown == [ana])
        #expect(phone.file?.pendingSoulIds == [ana])
    }

    @Test func aPersonDeletedSinceStopsNobodyElse() async throws {
        let phone = phone()
        let gone = UUID(), ana = UUID()
        phone.server.known = [ana: "Ana"]
        var draft = answered()
        draft.pendingSoulIds = [gone, ana]
        try waiting(draft, on: phone)
        let model = await phone.open()
        #expect(phone.server.souls[phone.moment]?.map(\.name) == ["Ana"])
        #expect(phone.file == answered())
        #expect(await made(model) != nil)
    }

    @Test func aRefusalThatCannotBeCheckedDropsNobody() async throws {
        let phone = phone()
        let ana = UUID()
        phone.server.known = [ana: "Ana"]
        var draft = answered()
        draft.pendingSoulIds = [ana]
        try waiting(draft, on: phone)
        phone.server.onPeople = { phone.server.readsFail = true }
        phone.server.peopleFaults = [.refused("soul_not_owned")]
        _ = await phone.open()
        #expect(phone.file?.pendingSoulIds == [ana])
    }

    /// ✕ while the people are on their way, and someone taken off in the meantime on the page behind.
    @Test func peopleWrittenAfterTheFlowClosedLeaveTheFileAlone() async throws {
        let phone = phone()
        let ana = UUID(), owner = try #require(phone.account)
        phone.server.known = [ana: "Ana"]
        var draft = CompleteDraft()
        draft.intensity = 2
        draft.pendingSoulIds = [ana]
        try waiting(draft, on: phone)
        let model = phone.launch()
        phone.server.onPeople = {
            model.beginClosing()
            // The next flow is already further.
            draft.positiveness = 1
            phone.store.save(draft, momentId: phone.moment, ownerId: owner)
        }
        await phone.open(model)
        #expect(phone.file?.positiveness == 1)
        #expect(phone.file?.pendingSoulIds == [])
    }

    /// The first read is slow, and the pebble is made meanwhile: its older answer is not the last word.
    @Test func aSlowReadDoesNotUndoWhoWasWritten() async throws {
        let phone = phone()
        let ana = UUID()
        phone.server.known = [ana: "Ana"]
        var draft = answered()
        draft.pendingSoulIds = [ana]
        try waiting(draft, on: phone)
        let model = phone.launch()
        var result: CompletionResult?
        phone.server.duringPeopleRead = {
            phone.server.duringPeopleRead = {}
            phone.wait()
            result = await self.made(model)
        }
        await phone.open(model, people: nil)
        #expect(result != nil)
        #expect(phone.server.souls[phone.moment]?.map(\.name) == ["Ana"])
        #expect(model.peopleShown == [ana])
    }

    @Test func thePeopleUnknownToThePageAreRead() async {
        let phone = phone()
        let lea = UUID()
        phone.server.souls[phone.moment] = [.init(id: lea, name: "Léa")]
        let model = await phone.open(people: nil)
        #expect(model.peopleShown == [lea])
        #expect(phone.server.peopleWrites.isEmpty)
    }
}
