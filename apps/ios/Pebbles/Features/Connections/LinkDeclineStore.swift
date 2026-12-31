import Foundation

/// The "No" to "Is Inès also your connection?" (F16), one per person and
/// connection, for one account on this phone. Ids only, never names.
/// `SignedOutPurge` empties it.
struct LinkDeclineStore {
    static let prefix = "link-declines:"

    var defaults: UserDefaults = .standard

    func isDeclined(_ soulId: UUID, _ connectionId: UUID, ownerId: UUID) -> Bool {
        pairs(ownerId).contains(Self.pair(soulId, connectionId))
    }

    func decline(_ soulId: UUID, _ connectionId: UUID, ownerId: UUID) {
        guard !isDeclined(soulId, connectionId, ownerId: ownerId) else { return }
        defaults.set(pairs(ownerId) + [Self.pair(soulId, connectionId)], forKey: Self.key(ownerId))
    }

    /// Every account's.
    func clearAll() {
        for key in defaults.dictionaryRepresentation().keys where key.hasPrefix(Self.prefix) {
            defaults.removeObject(forKey: key)
        }
    }

    private func pairs(_ ownerId: UUID) -> [String] { defaults.stringArray(forKey: Self.key(ownerId)) ?? [] }

    private static func key(_ ownerId: UUID) -> String { prefix + ownerId.uuidString.lowercased() }

    private static func pair(_ soulId: UUID, _ connectionId: UUID) -> String {
        "\(soulId):\(connectionId)".lowercased()
    }
}
