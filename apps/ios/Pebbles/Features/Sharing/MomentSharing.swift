import Foundation

/// Who can read a moment (`moments.audience`, #1849). `people` is the
/// connections named in `moment_audience`.
enum MomentAudience: String, CaseIterable, Identifiable, Hashable {
    case secret, people, connections, `public`

    var id: String { rawValue }

    /// The choice's name. `private` and `secret` never appear in the interface.
    var label: LocalizedStringResource {
        switch self {
        case .secret: return "Only me"
        case .people: return "Some people"
        case .connections: return "My connections"
        case .public: return "Anyone with the link"
        }
    }

    var systemImageName: String {
        switch self {
        case .secret: return "lock.fill"
        case .people: return "person.fill"
        case .connections: return "person.2.fill"
        case .public: return "globe"
        }
    }

    /// The two levels at which a photo can be shown to someone else.
    var canCarryPhoto: Bool { self == .people || self == .connections }
}

/// A moment's sharing as its owner reads and sets it: the level, the named
/// connections and whether its photos follow. Written only by
/// `set_moment_audience`.
struct MomentSharing: Hashable {
    let level: MomentAudience
    /// Empty at every level but `people`.
    let connectionIds: Set<UUID>
    /// Never true at `secret` or `public`.
    let photosShared: Bool

    static let onlyMe = MomentSharing(level: .secret)

    /// `people` with nobody left (their connections were removed) is read by
    /// nobody, so it is Only me here.
    init(level: MomentAudience, connectionIds: Set<UUID> = [], photosShared: Bool = false) {
        let effective: MomentAudience = level == .people && connectionIds.isEmpty ? .secret : level
        self.level = effective
        self.connectionIds = effective == .people ? connectionIds : []
        self.photosShared = effective.canCarryPhoto && photosShared
    }

    var isShared: Bool { level != .secret }

    /// "Only me", "Léa and Tom", "My connections"… Names come from the caller's
    /// connections; until they are known, "Some people".
    func summary(connections: [Connection], locale: Locale = SpineStrings.appLocale) -> String {
        let names = connections.filter { connectionIds.contains($0.id) }.map(\.displayName)
        guard level == .people, let first = names.first else {
            var label = level.label
            label.locale = locale
            return String(localized: label)
        }
        if names.count == 1 { return first }
        if names.count == 2 { return names.formatted(.list(type: .and).locale(locale)) }
        return "\(first), \(names[1]) +\(names.count - 2)"
    }
}

extension Connection {
    var displayName: String { peer.displayName ?? String(localized: "Someone") }
}

/// `set_moment_audience`'s arguments. `p_connection_ids` is sent for `people`
/// only: the server refuses ids at any other level.
struct SetMomentAudienceParams: Encodable {
    let pMomentId: String
    let pAudience: String
    let pConnectionIds: [String]?
    let pSharePhotos: Bool

    init(momentId: UUID, sharing: MomentSharing) {
        pMomentId = momentId.uuidString.lowercased()
        pAudience = sharing.level.rawValue
        pConnectionIds = sharing.level == .people
            ? sharing.connectionIds.map { $0.uuidString.lowercased() }.sorted() : nil
        pSharePhotos = sharing.photosShared
    }

    enum CodingKeys: String, CodingKey {
        case pMomentId = "p_moment_id"
        case pAudience = "p_audience"
        case pConnectionIds = "p_connection_ids"
        case pSharePhotos = "p_share_photos"
    }
}
