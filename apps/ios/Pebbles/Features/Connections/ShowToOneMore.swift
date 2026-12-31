import Foundation
import Observation
import os

/// "Show this moment to Tom too?" (F15), for the kept page and the opened one:
/// whom to ask about, one at a time, and what a tap on Show sends.
///
/// The question is for this time only. What a share left undone is held by
/// `PendingShares`, as every other sharing of the app: refused, it names the one
/// person still left out; not answered, nobody is named until a check.
@Observable
@MainActor
final class ShowToOneMore {
    struct Store {
        var links: () async throws -> [SoulLink]
        var connections: () async throws -> [Connection]
        /// The moment as the server has it, learned by `PendingShares` on the way.
        var read: () async throws -> MomentDetail
        /// `MomentShare.share`.
        var share: (MomentSharing) async -> KeepOutcome?
    }

    enum Outcome: Equatable {
        /// Nothing was shown: the model says why, when there is something to say.
        case nothing
        case shown
        /// The moment was deleted meanwhile.
        case gone
        /// The sharing sheet opens on the moment just read, with them picked.
        case sheet(MomentDetail, picked: UUID)
    }

    /// From the tap to the answer: nothing else may be sent, and the page cannot be left.
    private(set) var isRunning = false
    /// They are no longer a connection.
    private(set) var note: String?
    /// The moment could not be read, so nothing was sent.
    private(set) var problem: String?

    /// The question whose Show is being sent: it stays on the page, with its wheel.
    private var sending: ShowProposal?
    /// People noted here and not answered for yet, in the order of adding.
    private var added: [UUID] = []
    private var links: [SoulLink] = []
    private var connections: [Connection] = []
    private let momentId: UUID
    private let pendings: PendingShares
    @ObservationIgnored private let say: @MainActor (String) -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "show-to-one-more")

    init(momentId: UUID, pendings: PendingShares,
         say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) }) {
        self.say = say
        self.momentId = momentId
        self.pendings = pendings
    }

    // MARK: - What the page says

    /// The share to one more person that did not go through.
    var pending: PendingShares.Pending? {
        pendings.pending(for: momentId).flatMap { $0.adds == nil ? nil : $0 }
    }

    /// The first one to ask about; none while a sharing waits to be settled.
    func question(on moment: MomentDetail) -> ShowProposal? {
        if let sending { return sending }
        guard pending == nil, !pendings.isUnchecked(momentId) else { return nil }
        return ShowProposals.list(added: added, links: links, connections: connections, moment: moment).first
    }

    // MARK: - Who was noted

    /// A Done of "Who was there?" noted these people. Without the lists nothing is asked.
    func offer(_ souls: [UUID], _ store: Store) async {
        guard !souls.isEmpty else { return }
        if !isRunning { note = nil }
        added = added.filter { !souls.contains($0) } + souls
        do {
            async let links = store.links()
            async let connections = store.connections()
            let fresh = try await (links, connections)
            self.links = fresh.0
            self.connections = fresh.1
        } catch {
            logger.error("whom to show a moment to: \(error.localizedDescription, privacy: .private)")
            // Asked much later, by another Done, it would come from nowhere.
            settle(souls)
        }
    }

    /// Who the moment holds, as just written: whoever was taken off is not asked about.
    func peopleSaved(_ people: [UUID]) {
        added.removeAll { !people.contains($0) }
        if let pending, pending.failure == .refused, let adds = pending.adds, !people.contains(adds.soulId) {
            pendings.nothingLeftToAsk(momentId)
        }
    }

    private func settle(_ souls: [UUID]) { added.removeAll(where: souls.contains) }

    // MARK: - Answers

    func decline(_ proposal: ShowProposal) {
        guard !isRunning else { return }
        note = nil
        problem = nil
        settle([proposal.soulId])
    }

    /// Show, on the question the page draws from `moment`: a tap on one already answered does nothing.
    func show(_ proposal: ShowProposal, on moment: MomentDetail, _ store: Store) async -> Outcome {
        guard !isRunning, question(on: moment) == proposal else { return .nothing }
        sending = proposal
        defer { sending = nil }
        return await run(.init(soulId: proposal.soulId, connectionId: proposal.connection.id,
                               name: proposal.name), store)
    }

    /// Asks again for the same person, from who sees the moment by then: never the set sent before.
    func retry(_ store: Store) async -> Outcome {
        guard let pending, pending.failure == .refused, let adds = pending.adds else { return .nothing }
        return await run(adds, store)
    }

    private func run(_ person: PendingShares.Adds, _ store: Store) async -> Outcome {
        guard !isRunning else { return .nothing }
        isRunning = true
        defer { isRunning = false }
        note = nil
        problem = nil
        let outcome = await send(person, store)
        // A line the page draws, or nothing at all: they see it already.
        if outcome == .nothing, let line = problem ?? note ?? pending?.message { say(line) }
        return outcome
    }

    private func send(_ person: PendingShares.Adds, _ store: Store) async -> Outcome {
        let moment: MomentDetail, connections: [Connection]
        do {
            async let list = store.connections()
            moment = try await store.read()
            connections = try await list
        } catch {
            logger.error("reading before a share failed: \(error.localizedDescription, privacy: .private)")
            if WriteFailure(error) == .refused(.momentNotFound) { return .gone }
            problem = String(localized: "Something went wrong. Please try again.")
            return .nothing
        }
        self.connections = connections
        guard let sharing = moment.sharing else {
            problem = String(localized: "Something went wrong. Please try again.")
            return .nothing
        }
        // Taken off elsewhere: nobody is left to ask for.
        guard moment.people.contains(where: { $0.id == person.soulId }) else { return leave(person) }
        switch ShowProposals.accept(person.connectionId, sharing: sharing, moment: moment, connections: connections) {
        case .alreadySeen: return leave(person)
        case .notConnected: return leave(person, isGone: true)
        case .openSheet(let picked):
            settle([person.soulId])
            return .sheet(moment, picked: picked)
        case .share(let asked): return settle(await store.share(asked), asked: asked, for: person)
        }
    }

    /// Nothing to send, now or later.
    private func leave(_ person: PendingShares.Adds, isGone: Bool = false) -> Outcome {
        settle([person.soulId])
        if pending != nil { pendings.nothingLeftToAsk(momentId) }
        if isGone { note = String(localized: "Someone you picked is no longer a connection.") }
        return .nothing
    }

    private func settle(_ outcome: KeepOutcome?, asked: MomentSharing, for person: PendingShares.Adds) -> Outcome {
        switch outcome {
        case .kept:
            pendings.saved(asked, for: momentId)
            settle([person.soulId])
            return .shown
        case .keptShareRefused(_, let left):
            guard left.connectionIds.contains(person.connectionId) else { return leave(person, isGone: true) }
            pendings.set(.init(sharing: asked, failure: .refused, names: [person.name], adds: person), for: momentId)
        case .keptShareUnchecked:
            pendings.set(.init(sharing: asked, failure: .unchecked, names: [person.name], adds: person), for: momentId)
        case .gone:
            return .gone
        case .refused, .unanswered, nil:
            // Another share is running: this one was not sent.
            problem = String(localized: "Something went wrong. Please try again.")
            return .nothing
        }
        settle([person.soulId])
        return .nothing
    }
}
