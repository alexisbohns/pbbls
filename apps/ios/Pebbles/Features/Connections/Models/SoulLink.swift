import Foundation

/// A person of the journal and the connection they are, if any (F16). Private
/// to the soul's owner. One soul per connection, and one connection per soul.
struct SoulLink: Decodable, Identifiable, Hashable {
    static let columns = "id, name, connection_id"

    let id: UUID
    let name: String
    let connectionId: UUID?

    enum CodingKeys: String, CodingKey {
        case id, name
        case connectionId = "connection_id"
    }
}

extension [SoulLink] {
    /// The other person this connection is already, or nil.
    func other(than soulId: UUID, on connectionId: UUID) -> SoulLink? {
        first { $0.connectionId == connectionId && $0.id != soulId }
    }

    /// The connection this name is, by its full name or its first word. Nil when
    /// two could be, rather than the wrong one, or when it is already taken.
    func match(name: String, among connections: [Connection]) -> Connection? {
        let wanted = Self.nameKey(name)
        guard !wanted.isEmpty else { return nil }
        let candidates = connections.filter { connection in
            let full = Self.nameKey(connection.peer.displayName ?? "")
            return full == wanted || full.split(separator: " ").first.map(String.init) == wanted
        }
        // Counted before the taken ones are left out: the other Léa is not a better guess.
        guard candidates.count == 1, let only = candidates.first,
              !contains(where: { $0.connectionId == only.id }) else { return nil }
        return only
    }

    /// Trimmed, inner spaces collapsed, without accents or case.
    private static func nameKey(_ name: String) -> String {
        name.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil)
            .split(whereSeparator: \.isWhitespace)
            .joined(separator: " ")
    }
}

/// `link_soul`'s arguments. The server has no default for `p_connection_id`,
/// so unlinking sends an explicit null: a missing key is an unknown function.
struct LinkSoulParams: Encodable {
    let pSoulId: String
    let pConnectionId: String?

    init(soulId: UUID, connectionId: UUID?) {
        pSoulId = soulId.uuidString.lowercased()
        pConnectionId = connectionId?.uuidString.lowercased()
    }

    enum CodingKeys: String, CodingKey {
        case pSoulId = "p_soul_id"
        case pConnectionId = "p_connection_id"
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(pSoulId, forKey: .pSoulId)
        try container.encode(pConnectionId, forKey: .pConnectionId)
    }
}
