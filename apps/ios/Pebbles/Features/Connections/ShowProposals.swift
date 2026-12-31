import Foundation

/// "Show this moment to Tom too?" (F15), for one person just noted.
struct ShowProposal: Hashable {
    let soulId: UUID
    let connection: Connection

    /// As the connection is named: they are who would see it.
    var name: String { connection.displayName }
}

/// Whom to offer to show a moment to, and what "Show" does, pure
/// (`apps/web/lib/sharing/proposals.ts`). Nothing here shares.
enum ShowProposals {
    enum Acceptance: Equatable {
        case share(MomentSharing)
        /// The photo is theirs to decide about first.
        case openSheet(picked: UUID)
        case alreadySeen
        case notConnected
    }

    /// For the people just added, in the order of adding. The moment as the page
    /// knows it: someone taken off since, or who sees it already, is not asked about.
    static func list(added: [UUID], links: [SoulLink], connections: [Connection],
                     moment: MomentDetail) -> [ShowProposal] {
        guard let sharing = moment.sharing else { return [] }
        let noted = Set(moment.people.map(\.id))
        return added.filter(noted.contains).compactMap { soulId in
            guard let id = links.first(where: { $0.id == soulId })?.connectionId,
                  let connection = connections.first(where: { $0.id == id }),
                  canShow(moment, sharing, to: id) else { return nil }
            return ShowProposal(soulId: soulId, connection: connection)
        }
    }

    /// What Show does, from the moment and the connections as they are at the tap.
    static func accept(_ connectionId: UUID, sharing: MomentSharing, moment: MomentDetail,
                       connections: [Connection]) -> Acceptance {
        // Anyone with the link, connected or not.
        guard sharing.level != .public else { return .alreadySeen }
        let known = Set(connections.map(\.id))
        guard known.contains(connectionId) else { return .notConnected }
        guard sharing.level != .connections, !sharing.connectionIds.contains(connectionId) else { return .alreadySeen }
        let mustAsk = sharing.level == .secret && !moment.snaps.isEmpty
        // The photo made private meanwhile, with nothing else to see: theirs to decide too.
        guard !mustAsk, canShow(moment, sharing, to: connectionId) else { return .openSheet(picked: connectionId) }
        // Someone removed since is left out: the server would refuse the whole choice.
        return .share(MomentSharing(level: .people,
                                    connectionIds: sharing.connectionIds.intersection(known).union([connectionId]),
                                    photosShared: sharing.photosShared))
    }

    /// Whether they would see something they cannot see yet. A voice is never
    /// theirs to hear, and a photo kept private at the last answer stays so.
    private static func canShow(_ moment: MomentDetail, _ sharing: MomentSharing, to connectionId: UUID) -> Bool {
        guard sharing.level == .secret || sharing.level == .people,
              !sharing.connectionIds.contains(connectionId) else { return false }
        let hasText = [moment.name, moment.description].contains {
            !($0 ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
        return hasText || (!moment.snaps.isEmpty && (sharing.level == .secret || sharing.photosShared))
    }
}
