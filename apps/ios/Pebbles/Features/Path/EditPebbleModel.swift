import Foundation
import Observation
import os

/// What editing one moment's pebble asks of the server. Tests stand in for it.
@MainActor
struct EditPebbleServer {
    /// The moment as it is now, or `moment_not_found`.
    let moment: () async throws -> MomentDetail
    let complete: (CompletePebblePayload) async throws -> UUID
    let karma: (UUID) async throws -> Int
}

/// Edit pebble's state (spec F24): the sentence filled in, its collection, and the one write that
/// saves what changed. Nothing is kept on disk. The haptic, the clock and the pause are injected so
/// tests own them.
@Observable
@MainActor
final class EditPebbleModel: Identifiable {
    /// Removed on another device while it was edited here.
    enum Gone { case moment, pebble }

    /// The sheet may leave.
    enum Outcome: Equatable {
        /// There was nothing to save.
        case unchanged
        /// `karma`: what the edit earned; nil when that could not be read.
        case written(karma: Int?)
    }

    /// The moment's name, and who was there.
    let name: String?
    let people: [UUID]
    private(set) var sentence: SentenceState
    var draft: CompleteDraft { sentence.draft }
    /// The question pressed on the page: Back from it returns there.
    private(set) var openedAt = SentenceQuestion.duration
    /// The sentence is up, over the page.
    private(set) var isOpen = false
    /// Stays true after a success: the sheet is on its way out.
    private(set) var isSaving = false
    private(set) var failure: SentenceFailure?
    private(set) var gone: Gone?
    /// "Discard changes?" is up.
    var asksToLeave = false

    /// Something would be lost by leaving. What an unanswered save sent counts even once put back:
    /// the server may hold it.
    var isDirty: Bool { !draft.changed.union(doubted).isEmpty }
    var canSave: Bool { isDirty && draft.isComplete && !isSaving && gone == nil }
    /// The sheet does not follow a pull down.
    var holdsSheet: Bool { isSaving || (isDirty && gone == nil) }
    /// The page behind may show an old pebble, though nothing was said to be saved.
    var isBehind: Bool { gone == .pebble || !doubted.isEmpty }

    /// Leaving surely saves nothing. After a save nobody answered, the server may hold the changes.
    var leavingSavesNothing: Bool { doubted.isEmpty }

    /// What was sent in a save nobody answered.
    private var doubted: Set<CompleteDraft.Answer> = []
    /// Before the first try: trying again still says what the edit earned.
    @ObservationIgnored private var karmaBefore: Int?
    @ObservationIgnored private var taps = SentenceTaps()

    @ObservationIgnored private let momentId: UUID
    @ObservationIgnored private let pebbleId: UUID
    @ObservationIgnored private let server: EditPebbleServer
    @ObservationIgnored private let haptic: @MainActor (TapHaptic) -> Void
    @ObservationIgnored private let now: () -> ContinuousClock.Instant
    @ObservationIgnored private let pause: () async -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "edit-pebble")

    /// Nil for a moment with no pebble.
    init?(detail: MomentDetail, server: EditPebbleServer,
          haptic: @escaping @MainActor (TapHaptic) -> Void = { TapHaptics.play($0) },
          now: @escaping () -> ContinuousClock.Instant = { .now },
          pause: @escaping () async -> Void = { try? await Task.sleep(for: SentenceTaps.settling) }) {
        guard let pebble = detail.pebble else { return nil }
        momentId = detail.id
        pebbleId = pebble.id
        name = detail.name
        people = detail.people.map(\.id)
        self.server = server
        self.haptic = haptic
        self.now = now
        self.pause = pause
        sentence = SentenceState(draft: CompleteDraft(from: pebble))
    }

    // MARK: The sentence

    /// Nothing answers while an answer settles, a question has just come, or a save runs.
    private var takesTaps: Bool { !isSaving && taps.areTaken(at: now()) }

    func open(at question: SentenceQuestion) {
        guard !isSaving else { return }
        haptic(.advance)
        openedAt = question
        sentence.reduce(.open(question))
        isOpen = true
        taps.rest(from: now())
    }

    /// One answer of the first two questions: seen, then the question leaves.
    func answer(_ action: SentenceState.Action) async {
        guard takesTaps, sentence.takes(action) else { return }
        haptic(.selection)
        sentence.reduce(action)
        taps.isAnswering = true
        await pause()
        taps.isAnswering = false
        guard isOpen else { return }
        taps.move(&sentence, .accept, at: now())
    }

    /// Everything else a tap or a swipe does to the sentence.
    func send(_ action: SentenceState.Action) {
        guard takesTaps, let felt = taps.send(action, to: &sentence, at: now()) else { return }
        haptic(felt)
    }

    /// The list's sheet was pulled down: it is gone, whatever the clock says.
    func closeAll() {
        guard sentence.showsAll else { return }
        taps.move(&sentence, .closeAll, at: now())
    }

    func goBack() {
        guard takesTaps else { return }
        if sentence.question == openedAt { closeSentence() } else { send(.back) }
    }

    /// Back to the page. The answers are kept there.
    func closeSentence() {
        guard !isSaving else { return }
        isOpen = false
    }

    // MARK: The page

    func file(in collection: UUID?) {
        guard !isSaving else { return }
        sentence.draft.collectionId = collection
    }

    /// True: the sheet may leave. A change is asked about first, and a save is waited for.
    func leave() -> Bool {
        guard holdsSheet else { return true }
        asksToLeave = !isSaving
        return false
    }

    // MARK: Saving

    private struct PebbleGone: Error {}

    /// The one write, of what changed. Nil: it did not happen, or one is under way, and the answers
    /// are as they were.
    func save() async -> Outcome? {
        guard takesTaps, gone == nil, draft.isComplete else { return nil }
        guard isDirty else { return .unchanged }
        guard let payload = CompletePebblePayload(momentId: momentId, draft: draft, again: doubted) else { return nil }
        isSaving = true
        failure = nil
        do {
            if karmaBefore == nil { karmaBefore = await karma() }
            // Last before the write: without a pebble there, `complete_pebble` would make a new one.
            guard try await server.moment().pebble?.id == pebbleId else { throw PebbleGone() }
            try await write(payload)
            let before = karmaBefore
            return .written(karma: await karma().flatMap { after in before.map { after - $0 } })
        } catch {
            logger.error("saving the pebble failed: \(error.localizedDescription, privacy: .private)")
            haptic(.warning)
            failure = Self.isPebbleGone(error) ? .pebbleGone : SentenceFailure(error)
            if failure == .pebbleGone { gone = .pebble }
            if WriteFailure(error) == .refused(.momentNotFound) { gone = .moment }
            isSaving = false
            return nil
        }
    }

    private func write(_ payload: CompletePebblePayload) async throws {
        do {
            let written = try await server.complete(payload)
            if written != pebbleId { logger.warning("the pebble was removed during the save, and made again by it") }
        } catch where WriteFailure(error) == .unanswered {
            doubted.formUnion(payload.answers)
            // Perhaps only the answer was lost: a pebble that says what was sent was saved.
            guard let pebble = await pebbleNow(), pebble.id == pebbleId, pebble.holds(payload) else { throw error }
        }
    }

    /// The server only asks for what a new pebble needs when there is none to update.
    private static func isPebbleGone(_ error: Error) -> Bool {
        if error is PebbleGone { return true }
        switch WriteFailure(error) {
        case .refused(.pebbleNeedsEmotion), .refused(.pebbleNeedsValence), .refused(.pebbleNeedsDomain): return true
        default: return false
        }
    }

    private func pebbleNow() async -> MomentDetail.Pebble? {
        do {
            return try await server.moment().pebble
        } catch {
            logger.warning("the check after a lost answer failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    /// Nil when it can't be read: no number rather than a wrong one.
    private func karma() async -> Int? {
        do {
            return try await server.karma(pebbleId)
        } catch {
            logger.warning("karma read failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }
}
