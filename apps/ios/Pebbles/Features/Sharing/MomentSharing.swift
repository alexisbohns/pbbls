import Foundation

/// Who can read a moment (`moments.audience`, #1849). `people` is the
/// connections named in `moment_audience`.
enum MomentAudience: String, CaseIterable, Identifiable, Hashable {
    case secret, people, connections, `public`

    var id: String { rawValue }

    /// The choice's name. `private` and `secret` never appear in the interface.
    /// "Only you" has its own key: the sheet's locked rows use the same English
    /// words, and other ones in French.
    var label: LocalizedStringResource {
        switch self {
        case .secret: return LocalizedStringResource("audience.secret", defaultValue: "Only you")
        case .people: return "Some people"
        case .connections: return "My connections"
        case .public: return "Public"
        }
    }

    var glyph: PbblsGlyph {
        switch self {
        case .secret: return .lock
        case .people: return .person
        case .connections: return .people
        case .public: return .globe
        }
    }

    /// The levels at which someone else can see a photo: all but Only you.
    var canCarryPhoto: Bool { self != .secret }
}

/// A moment's sharing as its owner reads and sets it: the level, the named
/// connections and whether its photos follow. Written only by
/// `set_moment_audience`.
struct MomentSharing: Hashable {
    let level: MomentAudience
    /// Empty at every level but `people`.
    let connectionIds: Set<UUID>
    /// Never true at `secret`.
    let photosShared: Bool

    static let onlyMe = MomentSharing(level: .secret)

    /// `people` with nobody left (their connections were removed) is read by
    /// nobody, so it is Only you here.
    init(level: MomentAudience, connectionIds: Set<UUID> = [], photosShared: Bool = false) {
        let effective: MomentAudience = level == .people && connectionIds.isEmpty ? .secret : level
        self.level = effective
        self.connectionIds = effective == .people ? connectionIds : []
        self.photosShared = effective.canCarryPhoto && photosShared
    }

    var isShared: Bool { level != .secret }

    /// This connection is among those who see the moment.
    func reaches(_ connectionId: UUID) -> Bool {
        switch level {
        case .secret: false
        case .people: connectionIds.contains(connectionId)
        case .connections, .public: true
        }
    }

    /// "Only you", "Léa and Tom", "My connections"… Names come from the caller's
    /// connections, and whoever is not among them is counted: "Léa +1". With no name
    /// at all, "Some people".
    func summary(connections: [Connection], locale: Locale = SpineStrings.appLocale) -> String {
        let names = connections.filter { connectionIds.contains($0.id) }.map(\.displayName)
        guard level == .people, let first = names.first else {
            var label = level.label
            label.locale = locale
            return String(localized: label)
        }
        let people = connectionIds.count
        if people == 1 { return first }
        if people == 2, names.count == 2 { return names.formatted(.list(type: .and).locale(locale)) }
        let said = names.prefix(2)
        return "\(said.joined(separator: ", ")) +\(people - said.count)"
    }
}

extension Connection {
    var displayName: String {
        let name = peer.displayName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return name.isEmpty ? String(localized: "Someone") : name
    }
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
