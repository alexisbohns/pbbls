import Foundation

/// The `payload` of `complete_pebble(payload jsonb)` (spec §3): the caller's
/// one pebble on `momentId`, inserted or updated. Keys other than
/// `moment_id` are omitted when nil (absent means "keep"; Edit pebble omits
/// the sets the user left as prefilled, #1099). iOS never sends
/// `new_souls`, `new_collections` or `cards` (A2).
struct CompletePebblePayload: Encodable, Equatable {
    let momentId: UUID
    var emotionId: UUID?
    var intensity: Int?
    var positiveness: Int?
    var visibility: Visibility?
    var domainIds: [UUID]?
    var soulIds: [UUID]?
    var collectionIds: [UUID]?
    /// The card model's slug. Nil omits the key, and `complete_pebble` keeps
    /// the stored skin (absent or null means keep).
    var skin: String?

    init(momentId: UUID) {
        self.momentId = momentId
    }

    private enum CodingKeys: String, CodingKey {
        case intensity, positiveness, visibility, skin
        case momentId = "moment_id"
        case emotionId = "emotion_id"
        case domainIds = "domain_ids"
        case soulIds = "soul_ids"
        case collectionIds = "collection_ids"
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        func lower(_ ids: [UUID]?) -> [String]? { ids?.map { $0.uuidString.lowercased() } }
        try container.encode(momentId.uuidString.lowercased(), forKey: .momentId)
        try container.encodeIfPresent(emotionId.map { $0.uuidString.lowercased() }, forKey: .emotionId)
        try container.encodeIfPresent(intensity, forKey: .intensity)
        try container.encodeIfPresent(positiveness, forKey: .positiveness)
        try container.encodeIfPresent(visibility?.rawValue, forKey: .visibility)
        try container.encodeIfPresent(lower(domainIds), forKey: .domainIds)
        try container.encodeIfPresent(lower(soulIds), forKey: .soulIds)
        try container.encodeIfPresent(lower(collectionIds), forKey: .collectionIds)
        try container.encodeIfPresent(skin, forKey: .skin)
    }
}

extension CompletePebblePayload {
    /// A full completion from the flow or Edit pebble (A2). Nil until the
    /// draft is complete, so a caller cannot send a half pebble.
    init?(momentId: UUID, draft: CompleteDraft) {
        let domainIds = draft.domainIds
        guard draft.isComplete, let valence = draft.valence,
              let emotionId = draft.emotionId, !domainIds.isEmpty else { return nil }
        self.init(momentId: momentId)
        self.emotionId = emotionId
        self.intensity = valence.intensity
        self.positiveness = valence.positiveness
        self.visibility = draft.visibility
        self.soulIds = draft.soulIds
        // #1099 D8: a set Edit pebble left as prefilled is omitted, and absent
        // means keep: `complete_pebble` replaces a set only when its key is
        // present. A pre-split pebble keeps every domain and collection through
        // an edit of its emotion; touching the field replaces it with the picks.
        // The explicit unwrap matters: a fresh draft has no prefill, and
        // `nil == nil` would read as "untouched".
        if let prefill = draft.prefill, prefill.domainIds == domainIds {
            self.domainIds = nil
        } else {
            self.domainIds = domainIds
        }
        if let prefill = draft.prefill, prefill.collectionId == draft.collectionId {
            self.collectionIds = nil
        } else {
            self.collectionIds = draft.collectionId.map { [$0] } ?? []
        }
    }
}
