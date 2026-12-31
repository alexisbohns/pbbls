import Foundation
import Observation

/// What a completion produced, for the success screen (A4).
struct CompletionResult: Equatable {
    let pebbleId: UUID
    let karmaDelta: Int?
    let glyph: PebbleGlyph?
    /// The card model the pebble holds after the first call: the proposal it
    /// sent, or the skin the pebble already had. A `var` with a nil default,
    /// so the memberwise initialiser keeps its three-argument form.
    var skin: String?
    /// Who can read the moment, as read before the write; completing it changes
    /// nothing there. Nil when it could not be read.
    var sharing: MomentSharing?
}

/// The Complete flow's state machine. Views own no flow state: a tap that
/// does not go through a method here changes nothing, and every method here
/// fires its haptic (M58 D4). The haptic is injected so tests can record it.
@Observable
@MainActor
final class CompleteFlowModel {

    var draft = CompleteDraft()
    private let people = MomentPeopleWriter()
    /// The people a restored draft put on the strip.
    private var offered: [UUID] = []
    /// Everyone chosen or taken off here: a draft restored late does not undo it.
    private var decided: Set<UUID> = []
    /// The strip as the chooser showed it when it opened.
    private var shownToChooser: [UUID]?
    /// The waiting draft was read, or there was none. Until then nothing may be
    /// written over it.
    private(set) var hasRestored = false
    /// Who the moment holds, as last read or written; nil until that is known.
    var momentPeople: [UUID]? { people.start }
    /// The last write of the people failed, perhaps only its answer.
    var peopleUnsure: Bool { people.isUnsure }
    private(set) var step: CompleteStep = .valence
    private(set) var completed: CompletionResult?
    private(set) var isCompleting = false
    private(set) var completeError: String?
    /// ✕ was pressed and the flow is leaving: the step stops taking taps for the dismissal, so a
    /// late Continue cannot start the ceremony's second act on the way out.
    private(set) var isClosing = false
    /// An achievement check owed for the pebble just made. The success step's ceremony plays first,
    /// so the unlock card lands on the rested page, not over Act 1 (#1691); the view takes it once.
    private(set) var achievementCheckPending = false
    /// The success step's phase: the ceremony, then the card. Forward only.
    private(set) var successPhase: SuccessPhase = .ceremony
    /// The card picker's state, created at success. Never part of the draft or its autosave.
    private(set) var cardChoice: CardChoiceModel?
    /// Words were saved from the ceremony: the card phase rereads the moment once.
    private(set) var contentStale = false

    private let haptic: @MainActor (TapHaptic) -> Void

    init(haptic: @escaping @MainActor (TapHaptic) -> Void = { TapHaptics.play($0) }) {
        self.haptic = haptic
    }

    // MARK: Answers

    /// Exhaustive with no `default`: the one place that says what answered means.
    func hasAnswer(for step: CompleteStep) -> Bool {
        switch step {
        case .success: return true
        case .valence: return draft.valence != nil
        case .emotion: return draft.emotionId != nil
        case .life:    return !draft.domainIds.isEmpty
        }
    }

    var isAnswered: Bool { hasAnswer(for: step) }

    // MARK: Navigation

    func advance() {
        guard step != .success else { return }
        guard isAnswered else {
            haptic(.warning)
            return
        }
        guard let next = step.next, next != .success else { return }
        haptic(.advance)
        step = next
    }

    func back() {
        guard step != .success, let previous = step.previous else { return }
        haptic(.advance)
        step = previous
    }

    /// Jump without gating or feedback: restore and tests only.
    func go(to step: CompleteStep) {
        self.step = step
    }

    // MARK: Selection

    private func commitAndAdvance(_ mutate: (inout CompleteDraft) -> Void) {
        haptic(.selection)
        mutate(&draft)
        if let next = step.next, next != .success { step = next }
    }

    func select(valence: Valence) {
        haptic(.selection)
        draft.valence = valence
    }

    func select(emotionId: UUID) { commitAndAdvance { $0.emotionId = emotionId } }

    /// Domains toggle in tap order, `CompleteDraft.domainCap` at most (D10);
    /// a tap past the cap is refused with a warning.
    func toggleDomain(_ id: UUID) {
        if let index = draft.domainIds.firstIndex(of: id) {
            haptic(.selection)
            draft.domainIds.remove(at: index)
        } else if draft.domainIds.count < CompleteDraft.domainCap {
            haptic(.selection)
            draft.domainIds.append(id)
        } else {
            haptic(.warning)
        }
    }

    func select(collectionId: UUID?) {
        haptic(.selection)
        draft.collectionId = collectionId
    }

    func toggleSoul(_ id: UUID) {
        guard !isCompleting else { return }
        haptic(.selection)
        decided.insert(id)
        if let index = draft.soulIds.firstIndex(of: id) {
            draft.soulIds.remove(at: index)
        } else {
            draft.soulIds.append(id)
        }
    }

    /// The chooser opens on the strip as it is now.
    func willChooseSouls() { shownToChooser = draft.soulIds }

    /// The chooser owns the order and plays the tap haptic; the draft mirrors it.
    /// Someone a late restore brought behind it stays: it never showed them.
    func setSouls(_ ids: [UUID]) {
        guard !isCompleting else { return }
        let shown = shownToChooser ?? draft.soulIds
        shownToChooser = nil
        decided.formUnion(Set(ids).symmetricDifference(shown))
        let chosen = MomentPeople.merged(ids, adding: draft.soulIds.filter { !shown.contains($0) })
        guard chosen != draft.soulIds else { return }
        draft.soulIds = chosen
    }

    // MARK: Who was there

    /// The strip starts from the moment's people, joined to those a restored
    /// draft brings. Nil: the host does not know them, and the strip only adds.
    func start(people known: [UUID]?) {
        guard momentPeople == nil, let known else { return }
        people.start(from: known)
        draft.soulIds = MomentPeople.merged(known, adding: draft.soulIds)
    }

    /// Applies the strip's changes to who the moment has now, before the pebble is
    /// made, and takes the set that results. When the moment cannot be read it
    /// throws and nothing is written, so nobody is erased. False when nothing was
    /// changed here.
    @discardableResult
    func savePeople(read: () async throws -> [UUID], write: ([UUID]) async throws -> Void) async throws -> Bool {
        guard let written = try await people.write(draft.soulIds, offered: offered, read: read, send: write) else {
            return false
        }
        draft.soulIds = written
        return true
    }

    /// The server refused someone deleted meanwhile, and `known` is a fresh list:
    /// whoever was added here and is not in it leaves the strip. The moment's own
    /// people stay, since a list without them proves nothing.
    func keepSouls(among known: [UUID]) {
        draft.soulIds.removeAll { !known.contains($0) && momentPeople?.contains($0) != true }
    }

    // MARK: Autosave and restore (A3)

    /// What the autosave writes: the answers, and of the people only those the
    /// moment does not hold yet (F23). An untouched strip is not a draft.
    var draftToAutosave: CompleteDraft {
        var copy = draft
        copy.soulIds.removeAll { momentPeople?.contains($0) == true }
        return copy
    }

    func firstGap() -> CompleteStep {
        for candidate in CompleteStep.counted where !hasAnswer(for: candidate) {
            return candidate
        }
        return .life
    }

    /// The waiting draft joins the flow, once. A flow still untouched takes it whole
    /// and lands on its first gap. One already started, because the draft could not be
    /// read before, keeps its answers and its step and takes only the draft's people,
    /// except those chosen or taken off meanwhile: they belong to the moment, and are
    /// never dropped unwritten. Nil: nothing was waiting.
    func restore(_ saved: CompleteDraft?, known: CompleteDraft.KnownIds) {
        guard !hasRestored else { return }
        hasRestored = true
        guard let saved else { return }
        offered = saved.soulIds
        guard draftToAutosave.isEmpty, step == .valence, decided.isEmpty else {
            draft.soulIds = MomentPeople.merged(draft.soulIds, adding: offered.filter { !decided.contains($0) })
            return
        }
        draft = saved.sanitized(known: known)
        draft.soulIds = MomentPeople.merged(momentPeople ?? [], adding: draft.soulIds)
        step = firstGap()
    }

    /// True once for the check `succeed` left owed, then false: the ceremony settling, ✕ and the
    /// flow disappearing all ask, and only the first fires it.
    func takePendingAchievementCheck() -> Bool {
        defer { achievementCheckPending = false }
        return achievementCheckPending
    }

    // MARK: Closing

    /// Silent, like ✕ itself: the flow is going and there is nothing to confirm.
    func beginClosing() {
        isClosing = true
    }

    // MARK: Completing

    func beginCompleting() {
        isCompleting = true
        completeError = nil
    }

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

    func fail(_ message: String) {
        haptic(.warning)
        isCompleting = false
        completeError = message
    }
}
