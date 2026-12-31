import Foundation
import Observation
import SwiftUI
import os

/// What a completion produced, for the success screen (A4).
struct CompletionResult: Equatable {
    let pebbleId: UUID
    let karmaDelta: Int?
    let glyph: PebbleGlyph?
    /// The card model the pebble holds after the first call: the proposal it
    /// sent, or the skin the pebble already had. A `var` with a nil default,
    /// so the memberwise initialiser keeps its three-argument form.
    var skin: String?
    /// Who can read the moment, as known before the write; completing it changes
    /// nothing there.
    var seen = PendingShares.Seen()
}

/// The Complete flow's state machine: the sentence and its draft, the write that
/// makes the pebble, then the success screen's phases. Views own no flow state,
/// and every method that a tap reaches fires its haptic (M58 D4). The haptic, the
/// clock and the pause are injected so tests own them.
@Observable
@MainActor
final class CompleteFlowModel {
    /// One tap is one answer: a second one this soon is the same (F17).
    static let settling: Duration = .milliseconds(300)

    private(set) var sentence = SentenceState()
    var draft: CompleteDraft { sentence.draft }
    private(set) var step: CompleteStep = .sentence
    private(set) var completed: CompletionResult?
    private(set) var isCompleting = false
    private(set) var failure: SentenceFailure?
    /// Who the moment holds, as last read or written, and those still waiting to join them.
    private(set) var peopleShown: [UUID] = []
    /// ✕ was pressed and the flow is leaving: the step stops taking taps for the dismissal, so a
    /// late Continue cannot start the ceremony's second act on the way out.
    private(set) var isClosing = false
    /// An achievement check owed for the pebble just made. The success step's ceremony plays first,
    /// so the unlock card lands on the rested page, not over Act 1 (#1691); the view takes it once.
    private(set) var achievementCheckPending = false
    /// The success step's phase: the ceremony, then the card. Forward only.
    private(set) var successPhase: SuccessPhase = .ceremony
    /// The card picker's state, created at success. Never part of the draft.
    private(set) var cardChoice: CardChoiceModel?
    /// Words were saved from the ceremony: the card phase rereads the moment once.
    private(set) var contentStale = false

    /// The waiting draft was read, or there was none. Until then nothing may be written over it.
    @ObservationIgnored private var hasRestored = false
    /// The server has the pebble: no draft may come back.
    @ObservationIgnored private var isMade = false
    @ObservationIgnored private var isAnswering = false
    @ObservationIgnored private var restsUntil: ContinuousClock.Instant?
    @ObservationIgnored private var lastToggle: (id: UUID, at: ContinuousClock.Instant)?
    /// The karma of the moment's pebble before the first try: a retry of a write that landed still
    /// says what it earned (R13).
    @ObservationIgnored private var karmaBefore: Int?
    @ObservationIgnored private var people = MomentPeopleWriter()
    @ObservationIgnored private var peopleWrite: Task<Void, Error>?
    @ObservationIgnored private var lastRead: [MomentDetail.SoulRef] = []
    @ObservationIgnored private var server: PebbleServer?
    @ObservationIgnored private var drafts: CompleteDraftKeeper?
    @ObservationIgnored private var listener = PeopleListener()

    /// Who sees each moment, as known in the app.
    @ObservationIgnored private let shares: PendingShares
    @ObservationIgnored private let haptic: @MainActor (TapHaptic) -> Void
    @ObservationIgnored private let now: () -> ContinuousClock.Instant
    @ObservationIgnored private let pause: () async -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "complete-flow")

    init(shares: PendingShares = .shared,
         haptic: @escaping @MainActor (TapHaptic) -> Void = { TapHaptics.play($0) },
         now: @escaping () -> ContinuousClock.Instant = { .now },
         pause: @escaping () async -> Void = { try? await Task.sleep(for: CompleteFlowModel.settling) }) {
        self.shares = shares
        self.haptic = haptic
        self.now = now
        self.pause = pause
    }

    // MARK: Opening

    /// The waiting draft comes back, then its people join the moment's. `known`: who the moment
    /// holds, nil when the page behind does not know.
    func open(people known: [UUID]?, drafts: CompleteDraftKeeper, server: PebbleServer,
              listener: PeopleListener? = nil) async {
        guard self.server == nil else { return }
        self.server = server
        self.drafts = drafts
        if let listener { self.listener = listener }
        if let known { people.start(from: known) }
        keep()
        rest()
        do {
            if people.start == nil {
                let read = try await readPeople(server)
                // Written meanwhile, by a pebble made before this answer: that is the newer one.
                if people.start == nil { people.start(from: read) }
            }
            showPeople()
            try await settlePeople()
        } catch {
            // They wait in the draft, and are written before the pebble is made.
            logger.error("the draft's people were not saved: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// Once, as soon as the file can be read. A sentence still untouched reopens where the draft
    /// was left; one already started keeps its answers and its question, and takes what it lacks.
    /// The draft's people always join: they are never dropped unwritten.
    private func restore() {
        guard !hasRestored, let drafts else { return }
        let reading = drafts.read()
        guard reading != .notYet else { return }
        hasRestored = true
        guard case .draft(let waiting) = reading else { return }
        if draft.isEmpty, sentence.question == .duration {
            // At once: the first question must not be seen leaving as the page opens.
            withTransaction(\.disablesAnimations, true) { sentence = SentenceState(reopening: waiting) }
        } else {
            sentence.draft.fill(from: waiting)
        }
        dropPending(people.start ?? [])
        showPeople()
    }

    // MARK: Taps

    /// Nothing answers while an answer settles, a question has just come, or the pebble is being made.
    private var takesTaps: Bool {
        guard step == .sentence, !isCompleting, !isClosing, !isAnswering else { return false }
        return restsUntil.map { now() >= $0 } ?? true
    }

    private func rest() { restsUntil = now() + Self.settling }

    /// One answer of the first two questions: seen, then the question leaves.
    func answer(_ action: SentenceState.Action) async {
        guard takesTaps, sentence.takes(action) else { return }
        haptic(.selection)
        sentence.reduce(action)
        keep()
        isAnswering = true
        await pause()
        isAnswering = false
        guard step == .sentence, !isClosing else { return }
        move { $0.reduce(.accept) }
    }

    /// Everything else a tap or a swipe does to the sentence.
    func send(_ action: SentenceState.Action) {
        guard takesTaps else { return }
        if case .emotion(let id) = action, !isFirstTap(on: id) { return }
        if case .domain(let id) = action, !isFirstTap(on: id) { return }
        let before = sentence
        move { $0.reduce(action) }
        if sentence == before { haptic(.warning) } else {
            haptic(sentence.draft == before.draft ? .advance : .selection)
        }
    }

    /// The list's sheet was pulled down: it is gone, whatever the clock says.
    func closeAll() {
        guard sentence.showsAll else { return }
        move { $0.reduce(.closeAll) }
    }

    /// True when there is no question before this one: the flow is to be left.
    func goBack() -> Bool {
        guard takesTaps else { return false }
        if sentence.question.previous == nil { return true }
        send(.back)
        return false
    }

    private func move(_ change: (inout SentenceState) -> Void) {
        let before = sentence
        change(&sentence)
        if sentence.question != before.question || sentence.showsAll != before.showsAll { rest() }
        if sentence.draft != before.draft { keep() }
    }

    /// A double tap on one cell is one tap; two cells may follow each other fast.
    private func isFirstTap(on id: UUID) -> Bool {
        let instant = now()
        if let lastToggle, lastToggle.id == id, instant < lastToggle.at + Self.settling { return false }
        lastToggle = (id, instant)
        return true
    }

    /// Writes the draft: at each answer, and once more on every way out.
    func keep() {
        guard step == .sentence, !isMade else { return }
        restore()
        // The keeper writes nothing over a file it has not read.
        drafts?.save(draft)
    }

    // MARK: Who was there

    private func readPeople(_ server: PebbleServer) async throws -> [UUID] {
        lastRead = try await server.people()
        return lastRead.map(\.id)
    }

    private func showPeople() {
        let shown = MomentPeople.merged(people.start ?? [], adding: draft.pendingSoulIds)
        // The domains offered follow it: a tap already on its way is not for the new ones.
        if shown.isEmpty != peopleShown.isEmpty, sentence.question == .domain { rest() }
        peopleShown = shown
    }

    private func dropPending(_ ids: [UUID]) {
        guard draft.pendingSoulIds.contains(where: ids.contains) else { return }
        sentence.draft.pendingSoulIds.removeAll(where: ids.contains)
        // In the file itself: the flow may be closed by now, and the file someone else's to change.
        drafts?.forget(Set(ids))
    }

    /// Writes the people an older draft holds, one write at a time.
    private func settlePeople() async throws {
        if let peopleWrite { _ = try? await peopleWrite.value }
        guard !draft.pendingSoulIds.isEmpty, let server else { return }
        // Its own task: the page leaving cancels the one that asked, not the write.
        let write = Task { try await self.writePeople(server) }
        peopleWrite = write
        defer { peopleWrite = nil }
        try await write.value
    }

    private func writePeople(_ server: PebbleServer) async throws {
        let pending = draft.pendingSoulIds
        do {
            let written = try await people.write(
                MomentPeople.merged(people.start ?? [], adding: pending),
                read: { try await readPeople(server) },
                send: {
                    listener.sending()
                    try await server.setPeople($0)
                })
            dropPending(pending)
            if let written { listener.saved(MomentPeople.named(written, in: lastRead)) }
            showPeople()
        } catch {
            if people.isUnsure { listener.unsure() }
            guard knownMomentWriteError(error) == .soulNotOwned, let owned = await server.souls() else { throw error }
            let gone = pending.filter { !owned.contains($0) }
            guard !gone.isEmpty else { throw error }
            // Deleted on another device: there is nobody left to note. The others still go.
            logger.info("\(gone.count, privacy: .public) people of the draft no longer exist")
            dropPending(gone)
            showPeople()
            if !draft.pendingSoulIds.isEmpty { try await writePeople(server) }
        }
    }

    // MARK: Making the pebble

    private struct Before {
        var karma: Int?
        var skin = CompleteSkin.Existing.unknown
        var seen: PendingShares.Seen
    }

    /// The one write of the four answers. Nil: it did not happen, or a write is under way, and the
    /// sentence is as it was. After a result the caller hands it to `succeed`.
    func make(proposal: () -> String) async -> CompletionResult? {
        guard takesTaps, sentence.question == .domain, let server else { return nil }
        isCompleting = true
        failure = nil
        keep()
        let before = await readBefore(server)
        karmaBefore = karmaBefore ?? before.karma
        do {
            // First: a pebble takes the moment's people as it is made.
            try await settlePeople()
            let proposed = proposal()
            let pebbleId = try await complete(
                skin: CompleteSkin.firstCall(proposal: proposed, existing: before.skin), server)
            isMade = true
            drafts?.clear()
            let karma = await tolerant("karma") { try await server.karma(pebbleId) }
            let glyph = await tolerant("glyph") { try await server.glyph(pebbleId) }
            return CompletionResult(
                pebbleId: pebbleId, karmaDelta: karma.flatMap { after in karmaBefore.map { after - $0 } },
                glyph: glyph ?? nil, skin: CompleteSkin.kept(proposal: proposed, existing: before.skin),
                seen: before.seen)
        } catch {
            logger.error("completing the pebble failed: \(error.localizedDescription, privacy: .private)")
            haptic(.warning)
            isCompleting = false
            failure = SentenceFailure(error)
            return nil
        }
    }

    private func complete(skin: String?, _ server: PebbleServer) async throws -> UUID {
        guard let momentId = drafts?.momentId,
              var payload = CompletePebblePayload(momentId: momentId, draft: draft) else {
            throw IncompleteSentence()
        }
        payload.skin = skin
        do {
            return try await server.complete(payload)
        } catch where knownMomentWriteError(error) == .collectionNotOwned && draft.collectionId != nil {
            // An older draft's, deleted since. The end screen asks for one again.
            sentence.draft.collectionId = nil
            keep()
            return try await complete(skin: skin, server)
        } catch where WriteFailure(error) == .unanswered {
            // Perhaps only the answer was lost: a pebble that says all this is the one asked for.
            guard let pebble = await readMoment(server)?.pebble, pebble.holds(payload) else { throw error }
            return pebble.id
        }
    }

    private struct IncompleteSentence: Error {}

    /// The moment before the write: who can read it, its pebble's karma (0 when there is none, nil
    /// when it can't be read: no number rather than a wrong one) and the skin it already chose.
    private func readBefore(_ server: PebbleServer) async -> Before {
        let moment = await readMoment(server)
        let seen = drafts.map { shares.whoSees($0.momentId, after: moment) } ?? .init()
        guard let moment else { return Before(seen: seen) }
        guard let pebble = moment.pebble else { return Before(karma: 0, skin: .none, seen: seen) }
        return Before(karma: await tolerant("karma") { try await server.karma(pebble.id) },
                      skin: .pebble(skin: pebble.skin), seen: seen)
    }

    /// Nil when it could not be read. A sharing may still be on its way: no read made here says how it ended.
    private func readMoment(_ server: PebbleServer) async -> MomentDetail? {
        guard let drafts else { return nil }
        return await tolerant("moment") {
            try await shares.read(drafts.momentId, isCheck: false) { try await server.moment() }
        }
    }

    private func tolerant<Value>(_ what: String, _ read: () async throws -> Value) async -> Value? {
        do {
            return try await read()
        } catch {
            logger.warning("\(what, privacy: .public) read failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    // MARK: Closing

    /// True once for the check `succeed` left owed, then false: the ceremony settling, ✕ and the
    /// flow disappearing all ask, and only the first fires it.
    func takePendingAchievementCheck() -> Bool {
        defer { achievementCheckPending = false }
        return achievementCheckPending
    }

    /// Silent, like ✕ itself, which never asks: the answers are on this phone.
    func beginClosing() {
        isClosing = true
        keep()
    }

    // MARK: Success

    /// The success step's ceremony plays the haptic (#1691), so this one is silent. `quiet` (a
    /// high-distress pebble) stays on the signature so the ceremony and the flow agree on it.
    func succeed(with result: CompletionResult, cardChoice: CardChoiceModel, quiet: Bool = false) {
        // A quiet (high-distress) pebble stays free of any achievement moment.
        achievementCheckPending = !quiet
        isCompleting = false
        completed = result
        self.cardChoice = cardChoice
        step = .success
    }

    // MARK: Card phase

    /// The ceremony's Continue, once the page is in: on to "Its card". Silent (the picker plays its
    /// own feedback), and a no-op before a success or once there.
    func showCard() {
        guard step == .success, successPhase == .ceremony, cardChoice != nil else { return }
        successPhase = .card
    }

    /// Words saved from the ceremony's "Add a few words": the flow's snapshot no longer holds them.
    func momentEdited() {
        contentStale = true
    }

    /// The way out after the card is confirmed.
    func exit(landing: CompleteLanding, momentId: UUID) -> CompleteExit {
        switch landing {
        case .openOnPath: return .dismissAndOpen(momentId)
        case .stayOnHost: return .dismiss
        }
    }
}
