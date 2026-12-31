import Foundation
import Observation
import os

/// The held card's page state (#1146 §State model), the page's `@State`. It
/// loads the moment from `v_moments_full` in the page's `.task` and reloads it
/// in place after an edit, a pebble delete or a completion, so the page never
/// swaps to a spinner and back. The fetch and the delete are passed in as
/// closures, as `PathModel`'s are, so the tests need no Supabase.
///
/// Every change made here calls the opener's `onChanged` and bumps
/// `MomentsRevision` from the opener's tab (stack C's contract, which this model
/// took over from the old detail sheet).
@Observable @MainActor
final class HeldCardModel {
    enum Phase: Equatable { case loading, failed, loaded }
    enum DeleteOutcome: Equatable { case closes, reloads, failed, ignored }

    /// D6: a pebble appeared on a moment that was bare. `unsealed` is the last
    /// detail without a pebble: the page draws the bare page from it until the
    /// print starts, and the print swaps from its object (part C2, Decision 7).
    struct Completion: Equatable {
        let pebbleId: UUID
        let unsealed: MomentDetail
    }

    /// The moment and its completion as one value, so a refresh publishes the
    /// swap and the cue in one assignment (Android's lesson: an event raced the swap).
    struct Loaded: Equatable {
        let detail: MomentDetail
        let completion: Completion?
    }

    private(set) var phase: Phase = .loading
    private(set) var loaded: Loaded?
    /// True while the latest load's fetch is in flight. The print waits on it, so
    /// a card-choice save's reload lands before the card prints (no model swap mid-print).
    private(set) var isLoading = false
    /// True while the Complete flow's card save is in flight: ✕ can dismiss the
    /// cover before the save returns, and the print must not start in the
    /// proposal and swap mid-print. The save's reload clears it when it ends,
    /// whatever its outcome; a failed or cancelled save clears it at once.
    private(set) var printHeld = false
    /// "Your pebble" is announced once after a print, then this goes false.
    private(set) var announcing = false

    /// As read, but for who sees it: that is what is known now.
    var detail: MomentDetail? {
        guard var detail = loaded?.detail else { return nil }
        detail.sharing = sharing(of: detail)
        return detail
    }
    var completion: Completion? { loaded?.completion }
    private(set) var isDeleting = false
    /// Set before the close a delete triggers, so that close never flies (E4).
    private(set) var leaving = false

    /// The load generation at which the people were last put in doubt; nil when they are known.
    private var doubtedAt: Int?
    @ObservationIgnored private var isWritingPeople = false
    @ObservationIgnored private var isReadingPeople = false
    @ObservationIgnored private var isCheckingSharing = false
    /// Resumed when no load is in flight any more.
    @ObservationIgnored private var waiting: [CheckedContinuation<Void, Never>] = []

    @ObservationIgnored let momentId: UUID
    /// Only the latest load applies: a save's reload and a pebble delete's can
    /// run at once, and the slower fetch must not land last.
    @ObservationIgnored private var loadGeneration = 0
    @ObservationIgnored private let origin: AppTab
    private let pendings: PendingShares?
    /// Nil when the page around this model asks by itself, as with `pendings`.
    let oneMore: ShowToOneMore?
    @ObservationIgnored private let onChanged: @MainActor () -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "held-card")

    /// `pendings`: what the app knows of who sees the moment; nil when the page
    /// around this model keeps that itself (the kept page).
    init(momentId: UUID, origin: AppTab, pendings: PendingShares? = nil, onChanged: @escaping @MainActor () -> Void) {
        self.momentId = momentId
        self.pendings = pendings
        oneMore = pendings.map { ShowToOneMore(momentId: momentId, pendings: $0) }
        self.origin = origin
        self.onChanged = onChanged
    }

    /// The first load and every reload in place. A failed reload keeps the page
    /// it has; a cancelled load (the page left) changes nothing.
    /// `checksSharing`: the person asked who sees it (`PendingShares.land`).
    func load(checksSharing: Bool = false, _ fetch: () async throws -> MomentDetail) async {
        loadGeneration += 1
        let generation = loadGeneration
        // A load started under a hold is the save's reload: it ends the hold with `isLoading`.
        let releasesHold = printHeld
        isLoading = true
        // Only the latest generation clears it, whether it lands, throws or is cancelled.
        defer {
            if generation == loadGeneration {
                isLoading = false
                if releasesHold { printHeld = false }
                waiting.forEach { $0.resume() }
                waiting = []
            }
        }
        do {
            let fresh = try await read(isCheck: checksSharing, fetch)
            guard !Task.isCancelled, generation == loadGeneration else { return }
            apply(fresh)
            if let doubtedAt, generation > doubtedAt, !isWritingPeople { self.doubtedAt = nil }
            phase = .loaded
        } catch {
            guard !Task.isCancelled, generation == loadGeneration else { return }
            logger.error("held card load failed: \(error.localizedDescription, privacy: .private)")
            if WriteFailure(error) == .refused(.momentNotFound) { isGone = true }
            if detail == nil { phase = .failed }
        }
    }

    private func read(isCheck: Bool, _ fetch: () async throws -> MomentDetail) async throws -> MomentDetail {
        guard let pendings else { return try await fetch() }
        return try await pendings.read(momentId, isCheck: isCheck, fetch)
    }

    /// The Complete flow's card save started: the print waits for its reload.
    func holdPrint() {
        printHeld = true
    }

    /// The card save failed or was cancelled: no reload follows, so the print may start.
    func releasePrint() {
        printHeld = false
    }

    /// A pebble on a moment that was bare is a completion; it survives later
    /// refreshes until shown, and clears if the pebble disappears.
    private func apply(_ fresh: MomentDetail) {
        var completion = loaded?.completion
        if let pebble = fresh.pebble {
            if let bare = loaded?.detail, bare.pebble == nil {
                completion = Completion(pebbleId: pebble.id, unsealed: bare)
            }
        } else {
            completion = nil
        }
        loaded = Loaded(detail: fresh, completion: completion)
    }

    /// The frame where the print reached its end (D6): the card is at rest on the page.
    func printEnded() {
        completionShown()
        announcing = true
    }

    /// A restore found a print under way: land at rest on the page, without it.
    func cutShort() {
        completionShown()
    }

    func announced() {
        announcing = false
    }

    private func completionShown() {
        if let loaded, loaded.completion != nil {
            self.loaded = Loaded(detail: loaded.detail, completion: nil)
        }
    }

    /// A read found the moment deleted: the page closes.
    private(set) var isGone = false

    // MARK: Who was there

    /// What a tap on "Who was there?", or on who sees it, leads to.
    enum Asking: Equatable {
        /// The chooser opens, on this moment.
        case ask(MomentDetail)
        /// What it asks is in doubt and could not be read: it stays closed.
        case unreadable
        /// Another tap, or a newer load, is reading already.
        case busy
    }

    /// The people on the page may be old: a write of them was sent and its answer
    /// lost, or has yet to come. The chooser would show someone already taken off as
    /// chosen, and close on it as a success.
    var peopleInDoubt: Bool { doubtedAt != nil }

    /// The people are being written: until `doubtPeople` or `peopleSaved` says how it
    /// ended, no read settles who is there.
    func peopleWriteStarted() {
        isWritingPeople = true
        doubtedAt = loadGeneration
    }

    /// The write is over and its answer unknown here. Only a load begun after this
    /// ends the doubt: one under way may have read the moment before the write.
    func doubtPeople() {
        isWritingPeople = false
        doubtedAt = loadGeneration
    }

    /// May the chooser open, and on whom. In doubt, the moment is read first.
    func peopleToAsk(_ fetch: () async throws -> MomentDetail) async -> Asking {
        guard !isReadingPeople else { return .busy }
        if peopleInDoubt {
            guard !isWritingPeople else { return .unreadable }
            isReadingPeople = true
            await load(fetch)
            isReadingPeople = false
        }
        if !peopleInDoubt, let detail { return .ask(detail) }
        return isLoading ? .busy : .unreadable
    }

    /// What the Complete flow is given: people in doubt are unknown to it, so it
    /// reads them.
    var completingContent: CompletingContent {
        detail.map { CompletingContent(detail: $0, peopleInDoubt: peopleInDoubt) }
            ?? CompletingContent(description: nil, photoPath: nil, hasVoice: false)
    }

    /// Who was there, as just written: the page says it at once, whatever the reload does.
    func peopleSaved(_ people: [MomentDetail.SoulRef]) {
        guard let loaded else { return }
        var detail = loaded.detail
        detail.souls = people.sorted { $0.name.localizedCompare($1.name) == .orderedAscending }
        self.loaded = Loaded(detail: detail, completion: loaded.completion)
        isWritingPeople = false
        doubtedAt = nil
        oneMore?.peopleSaved(people.map(\.id))
    }

    // MARK: Who sees it

    /// A sharing was sent and its answer lost: nobody is named until the moment is read.
    var isAudienceInDoubt: Bool { pendings?.isUnchecked(momentId) == true }

    /// Who sees the moment, for any copy of it the page draws: the one under the
    /// print dates from before the pebble. A seed is as old as the Path's last read:
    /// it is not believed when something else is known, nor the reverse.
    func sharing(of shown: MomentDetail) -> MomentSharing? {
        guard let pendings else { return shown.sharing }
        let now = pendings.sharing(for: momentId, otherwise: shown.sharing)
        return loaded == nil && now != shown.sharing ? nil : now
    }

    /// The sheet saved: the page says it at once, whatever the reload does.
    func sharingSaved(_ sharing: MomentSharing) {
        pendings?.saved(sharing, for: momentId)
    }

    /// The sheet's save was not answered.
    func sharingUnsure(_ asked: MomentSharing) {
        pendings?.set(.init(sharing: asked, failure: .unchecked, names: []), for: momentId)
    }

    /// May the sheet open, and on what. In doubt, the tap is the check: a read under
    /// way is waited for, then the moment is read again unless that was enough.
    func audienceToAsk(_ fetch: () async throws -> MomentDetail) async -> Asking {
        if isAudienceInDoubt {
            guard !isCheckingSharing else { return .busy }
            isCheckingSharing = true
            defer { isCheckingSharing = false }
            if isLoading { await withCheckedContinuation { waiting.append($0) } }
            if isAudienceInDoubt { await load(checksSharing: true, fetch) }
        }
        guard !isAudienceInDoubt, let detail else { return isLoading ? .busy : .unreadable }
        return .ask(detail)
    }

    // MARK: One person more (F15)

    /// It is being shown to someone: the page can neither be left nor changed.
    var isShowing: Bool { oneMore?.isRunning == true }

    /// "Show this moment to Tom too?", for someone just noted here.
    var showQuestion: ShowProposal? { detail.flatMap { oneMore?.question(on: $0) } }

    /// "Who was there?" noted these people.
    func offerToShow(_ added: [UUID], _ store: ShowToOneMore.Store) async {
        await oneMore?.offer(added, learning(store))
    }

    /// Show, on the question a tap named.
    func showToOneMore(_ proposal: ShowProposal, _ store: ShowToOneMore.Store) async -> ShowToOneMore.Outcome {
        guard let oneMore, let detail else { return .nothing }
        return await oneMore.show(proposal, on: detail, learning(store))
    }

    func retryOneMore(_ store: ShowToOneMore.Store) async -> ShowToOneMore.Outcome {
        await oneMore?.retry(learning(store)) ?? .nothing
    }

    /// `store`, whose read also tells `PendingShares` who sees the moment.
    private func learning(_ store: ShowToOneMore.Store) -> ShowToOneMore.Store {
        var learning = store
        learning.read = { [self] in try await read(isCheck: false, store.read) }
        return learning
    }

    /// A save, a delete or a completion: the opener reloads its list, and the
    /// other tabs catch up through `MomentsRevision`.
    func changed(_ revision: MomentsRevision) {
        onChanged()
        revision.bump(from: origin)
    }

    /// Runs `perform` (`MomentDeletion.perform`). Deleting the moment closes the
    /// page, `leaving` set first; deleting the pebble reloads it as a bare
    /// moment. A second confirm while one runs is ignored.
    func delete(_ option: MomentDeleteOption, target: MomentDeleteTarget, revision: MomentsRevision,
                perform: (MomentDeleteOption, MomentDeleteTarget) async throws -> Void) async -> DeleteOutcome {
        guard !isDeleting else { return .ignored }
        isDeleting = true
        defer { isDeleting = false }
        do {
            try await perform(option, target)
        } catch {
            logger.error("held card delete failed: \(error.localizedDescription, privacy: .private)")
            return .failed
        }
        if target.closesReadPage(after: option) {
            leaving = true
            changed(revision)
            return .closes
        }
        changed(revision)
        return .reloads
    }
}
