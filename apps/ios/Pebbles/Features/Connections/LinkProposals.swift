import Foundation

/// "Is Inès also your connection?" (F16).
struct LinkQuestion: Equatable {
    let soulId: UUID
    let name: String
    let connection: Connection
}

/// Whom to ask about while noting who was there, pure
/// (`apps/web/lib/sharing/proposals.ts`).
enum LinkProposals {
    /// Picked since the choice started, the latest first. `connections` is nil while
    /// they are not known: then nothing is asked.
    static func question(before: [UUID], staged: [UUID], links: [SoulLink], connections: [Connection]?,
                         isDeclined: (_ soulId: UUID, _ connectionId: UUID) -> Bool) -> LinkQuestion? {
        guard let connections else { return nil }
        for id in staged.reversed() where !before.contains(id) {
            guard let soul = links.first(where: { $0.id == id }), links.connection(of: id, among: connections) == nil,
                  let match = links.match(name: soul.name, among: connections), !isDeclined(id, match.id)
            else { continue }
            return LinkQuestion(soulId: id, name: soul.name, connection: match)
        }
        return nil
    }
}

extension [SoulLink] {
    /// The connection this person is; one missing from the list is no link any more.
    func connection(of soulId: UUID, among connections: [Connection]) -> Connection? {
        guard let id = first(where: { $0.id == soulId })?.connectionId else { return nil }
        return connections.first { $0.id == id }
    }
}
