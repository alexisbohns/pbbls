import Foundation
import Observation
import os

/// What linking a person reads and writes, injected so it is testable.
struct SoulConnectionStore {
    var connections: () async throws -> [Connection]
    var links: () async throws -> [SoulLink]
    var link: (_ soulId: UUID, _ connectionId: UUID?) async throws -> Void
}

extension SoulConnectionStore {
    @MainActor
    init(service: ConnectionsService) {
        self.init(connections: { try await service.list() },
                  links: { try await service.soulLinks() },
                  link: { try await service.linkSoul($0, to: $1) })
    }
}

/// Which connection a person is (F16), for the row on their page and the sheet
/// it opens. Nothing is written before Link, and nothing is shared from here.
@Observable
@MainActor
final class SoulConnectionModel {
    let soulId: UUID
    private(set) var connections: [Connection] = []
    private(set) var links: [SoulLink] = []
    /// False until both lists are read, or when a first read failed.
    private(set) var isLoaded = false
    /// The row picked in the sheet, not saved yet.
    private(set) var pickedId: UUID?
    private(set) var isSaving = false
    private(set) var linkError: String?
    private(set) var unlinkError: String?

    /// Counts the writes, so a read started before one never puts its old links back.
    private var writes = 0
    private let store: SoulConnectionStore
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "soul-connection")

    init(soulId: UUID, store: SoulConnectionStore) {
        self.soulId = soulId
        self.store = store
    }

    // MARK: What stands

    /// The connection this person is; one no longer in the list is no link any more.
    var linked: Connection? {
        guard let id = links.first(where: { $0.id == soulId })?.connectionId else { return nil }
        return connections.first { $0.id == id }
    }

    /// Without a connection, or until they are read, there is nothing to ask.
    var showsRow: Bool { isLoaded && !connections.isEmpty }

    var canLink: Bool { !isSaving && pickedId != nil && pickedId != linked?.id }

    /// The other person this connection already is, who keeps it.
    func taken(_ connection: Connection) -> SoulLink? {
        links.other(than: soulId, on: connection.id)
    }

    // MARK: Changes

    /// Each opening starts on the current link, else on the connection with the same name.
    func startPicking(name: String) {
        pickedId = linked?.id ?? links.match(name: name, among: connections)?.id
        linkError = nil
        unlinkError = nil
    }

    func pick(_ connection: Connection) {
        guard !isSaving, taken(connection) == nil else { return }
        pickedId = connection.id
        linkError = nil
    }

    // MARK: Reads and writes

    /// A failed read keeps what was already on screen.
    func load() async {
        let writesBefore = writes
        do {
            async let connections = store.connections()
            async let links = store.links()
            let fresh = try await (connections, links)
            guard !Task.isCancelled else { return }
            self.connections = fresh.0
            if writes == writesBefore { self.links = fresh.1 }
            isLoaded = true
            if let picked = self.connections.first(where: { $0.id == pickedId }), taken(picked) == nil { return }
            pickedId = nil
        } catch {
            guard !Task.isCancelled else { return }
            logger.error("reading a person's link failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// True once saved. A refusal keeps the sheet open and says why.
    func link() async -> Bool {
        guard canLink, let pickedId else { return false }
        linkError = nil
        do {
            try await write(pickedId)
            return true
        } catch {
            linkError = Self.message(for: error, fallback: String(localized: "Couldn't link. Try again."))
            // The list shown was out of date: someone left, or was linked elsewhere.
            if SoulLinkRefusal(error) != nil { await load() }
            return false
        }
    }

    func unlink() async {
        guard !isSaving, linked != nil else { return }
        unlinkError = nil
        do {
            try await write(nil)
        } catch {
            unlinkError = Self.message(for: error, fallback: String(localized: "Couldn't undo this link. Try again."))
        }
    }

    private func write(_ connectionId: UUID?) async throws {
        isSaving = true
        defer { isSaving = false }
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

    private static func message(for error: Error, fallback: String) -> String {
        if let refusal = SoulLinkRefusal(error) { return refusal.message }
        return ConnectionsError.from(error) == .missingSession
            ? String(localized: "Please sign in again.") : fallback
    }
}

/// The refusals of `link_soul` that say the lists on screen are out of date.
enum SoulLinkRefusal: String, CaseIterable {
    case alreadyLinked = "connection_already_linked"
    case connectionGone = "connection_not_found"

    init?(_ error: Error) {
        let text = error.localizedDescription
        guard let found = Self.allCases.first(where: { text.contains($0.rawValue) }) else { return nil }
        self = found
    }

    var message: String {
        switch self {
        case .alreadyLinked: String(localized: "This connection is already matched with someone else.")
        case .connectionGone: String(localized: "This connection doesn't exist anymore.")
        }
    }
}
