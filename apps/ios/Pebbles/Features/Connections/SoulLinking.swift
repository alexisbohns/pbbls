import Foundation
import Observation
import os

/// "Is Inès also your connection?" while noting who was there (F16). The link is
/// written at once and on its own: it shares nothing, and whatever becomes of it
/// the person and the choice stay.
@Observable
@MainActor
final class SoulLinking {
    /// The "No"s of this account on this phone.
    struct Declines {
        var isDeclined: (_ soulId: UUID, _ connectionId: UUID) -> Bool
        var decline: (_ soulId: UUID, _ connectionId: UUID) -> Void
    }

    /// Said under its question, alone when there is no longer one to ask.
    struct Failure: Equatable {
        let soulId: UUID
        let message: String
    }

    /// Someone is being linked, or created to be: nothing else may be touched or closed.
    private(set) var isSaving = false
    private(set) var failure: Failure?
    @ObservationIgnored private let say: @MainActor (String) -> Void

    /// The links made here, oldest first: Undo takes back the last one.
    private var undoable: [LinkQuestion] = []
    /// Sent, not answered, and not readable since: the link may be there.
    private var unsure: [LinkQuestion] = []
    /// Someone new is being created: not asked about meanwhile.
    private var isCreating = false
    /// Answered in this sheet.
    private var answered: Set<UUID> = []
    /// Nil until they are read: nothing is asked then.
    private var connections: [Connection]?
    private var links: [SoulLink] = []
    /// People created here, whom an older list does not have.
    @ObservationIgnored private var newcomers: [SoulLink] = []
    /// Counts the writes: a read that crossed one is done again.
    @ObservationIgnored private var writes = 0
    /// Who was there when the sheet opened.
    private let before: [UUID]
    @ObservationIgnored private let store: SoulConnectionStore
    @ObservationIgnored private let declines: Declines
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "soul-linking")

    init(before: [UUID], store: SoulConnectionStore, declines: Declines,
         say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) }) {
        self.say = say
        self.before = before
        self.store = store
        self.declines = declines
    }

    // MARK: - What the sheet shows

    /// The link Undo takes back.
    var made: LinkQuestion? { undoable.last }

    /// The failure to say now.
    func shownFailure(staged: [UUID]) -> Failure? {
        // An Undo stays on screen, and may fail, once its person is unpicked.
        failure.flatMap { staged.contains($0.soulId) || $0.soulId == made?.soulId ? $0 : nil }
    }

    /// One at a time, the latest picked first.
    func question(staged: [UUID]) -> LinkQuestion? {
        guard !isCreating else { return nil }
        return LinkProposals.question(before: before, staged: staged, links: links, connections: connections) {
            answered.contains($0) || declines.isDeclined($0, $1)
        }
    }

    /// The one connection a new name could be.
    func match(_ name: String) -> Connection? {
        connections.flatMap { links.match(name: name, among: $0) }
    }

    func isLinked(_ soulId: UUID) -> Bool {
        connections.map { links.connection(of: soulId, among: $0) != nil } ?? false
    }

    // MARK: - Reads

    /// Without the lists nothing is asked, and who was there can still be noted.
    func load() async {
        _ = try? await readLinks()
    }

    /// Logs its own failure.
    private func readLinks() async throws -> [SoulLink] {
        while true {
            let crossed = writes
            let fresh: ([Connection], [SoulLink])
            do {
                async let connections = store.connections()
                async let links = store.links()
                fresh = try await (connections, links)
            } catch {
                if !Task.isCancelled {
                    logger.error("reading the links failed: \(error.localizedDescription, privacy: .private)")
                }
                throw error
            }
            guard crossed == writes else { continue }
            self.connections = fresh.0
            let known = Set(fresh.1.map(\.id))
            self.links = fresh.1 + newcomers.filter { !known.contains($0.id) }
            foundMade()
            return self.links
        }
    }

    /// Links nobody could check are there after all: said, with Undo. One not
    /// found stays unsure, as it may still land.
    private func foundMade() {
        let made = unsure.filter { question in
            links.contains { $0.id == question.soulId && $0.connectionId == question.connection.id }
        }
        guard !made.isEmpty else { return }
        unsure.removeAll(where: made.contains)
        undoable += made
        if made.contains(where: { $0.soulId == failure?.soulId }) { failure = nil }
    }

    // MARK: - Someone new

    /// Created by name alone: the question follows, if a connection has that name.
    func created(_ soulId: UUID, name: String) {
        guard !links.contains(where: { $0.id == soulId }) else { return }
        let soul = SoulLink(id: soulId, name: name, connectionId: nil)
        newcomers.append(soul)
        links.append(soul)
    }

    /// "Add Inès and link". `create` notes them before it returns: a link that fails
    /// leaves the person noted, and the question asks to link again.
    func addAndLink(to connection: Connection, create: () async -> (id: UUID, name: String)?) async {
        await add(create) { soul in
            await self.write(.init(soulId: soul.id, name: soul.name, connection: connection))
        }
    }

    /// "Add Inès without linking": someone else by the same name, never asked about.
    func addApart(from connection: Connection, create: () async -> (id: UUID, name: String)?) async {
        await add(create) { soul in self.declines.decline(soul.id, connection.id) }
    }

    private func add(_ create: () async -> (id: UUID, name: String)?,
                     then: ((id: UUID, name: String)) async -> Void) async {
        guard !isSaving else { return }
        isSaving = true
        isCreating = true
        defer {
            isSaving = false
            isCreating = false
        }
        failure = nil
        guard let soul = await create() else { return }
        created(soul.id, name: soul.name)
        await then(soul)
    }

    // MARK: - Answers

    func link(_ question: LinkQuestion) async {
        guard !isSaving, !isLinked(question.soulId) else { return }
        isSaving = true
        defer { isSaving = false }
        await write(question)
    }

    /// After a Yes nobody could check, the links are read before the No is kept:
    /// a link found there is said, with its Undo.
    func decline(_ question: LinkQuestion) async {
        guard !isSaving else { return }
        failure = nil
        if unsure.contains(question) {
            isSaving = true
            defer { isSaving = false }
            guard let stands = try? await isStanding(question) else {
                fail(Self.unknown(question))
                return
            }
            guard !stands else { return }
            unsure.removeAll { $0 == question }
        }
        answered.insert(question.soulId)
        declines.decline(question.soulId, question.connection.id)
    }

    /// Takes back the last link made here, unless it was changed elsewhere since.
    /// Not asked about again: it was answered twice.
    func undo() async {
        guard !isSaving, let made else { return }
        isSaving = true
        defer { isSaving = false }
        failure = nil
        do {
            if try await isStanding(made) {
                try await send(made.soulId, nil)
            }
            forget(made)
        } catch {
            // Only its answer may be lost.
            if WriteFailure(error) == .unanswered, let stands = try? await isStanding(made), !stands {
                return forget(made)
            }
            fail(.init(soulId: made.soulId, message: SoulConnectionModel.message(
                for: error, fallback: String(localized: "Couldn't undo this link. Try again."))))
        }
    }

    private func forget(_ link: LinkQuestion) {
        undoable.removeAll { $0 == link }
        answered.insert(link.soulId)
    }

    private func fail(_ failure: Failure) {
        self.failure = failure
        say(failure.message)
    }

    private static func unknown(_ question: LinkQuestion) -> Failure {
        .init(soulId: question.soulId, message: String(localized: "Something went wrong. Please try again."))
    }

    private func write(_ question: LinkQuestion) async {
        failure = nil
        unsure.removeAll { $0 == question }
        do {
            try await send(question.soulId, question.connection.id)
            undoable.append(question)
        } catch {
            // Refused, the lists are out of date; not answered, the link may be there.
            if WriteFailure(error) == .unanswered {
                guard let stands = try? await isStanding(question) else {
                    unsure.append(question)
                    fail(Self.unknown(question))
                    return
                }
                if stands { return undoable.append(question) }
            }
            fail(.init(soulId: question.soulId, message: SoulConnectionModel.message(
                for: error, fallback: String(localized: "Couldn't link. Try again."))))
            if SoulLinkRefusal(error) != nil { await load() }
        }
    }

    /// Whether the person is that connection on the server now.
    private func isStanding(_ link: LinkQuestion) async throws -> Bool {
        try await readLinks().first { $0.id == link.soulId }?.connectionId == link.connection.id
    }

    private func send(_ soulId: UUID, _ connectionId: UUID?) async throws {
        do {
            try await store.link(soulId, connectionId)
        } catch {
            logger.error("link_soul failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
        writes += 1
        links = links.map {
            $0.id == soulId ? SoulLink(id: $0.id, name: $0.name, connectionId: connectionId) : $0
        }
    }
}
