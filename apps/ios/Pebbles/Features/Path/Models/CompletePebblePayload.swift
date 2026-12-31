import Foundation

/// The `payload` of `complete_pebble(payload jsonb)` (spec §3): the caller's
/// one pebble on `momentId`, inserted or updated. Keys other than
/// `moment_id` are omitted when nil (absent means "keep"; Edit pebble omits
/// the sets the user left as prefilled, #1099). iOS never sends
/// `soul_ids` or `new_souls`: people belong to the moment and go through
/// `set_moment_souls` (#1871). Nor `new_collections` or `cards` (A2), nor `visibility`: who sees
/// the moment is `set_moment_audience`'s (#1849), and a stale edit must never
/// share again what was withdrawn on another device.
struct CompletePebblePayload: Encodable, Equatable {
    let momentId: UUID
    /// The whole answer, main first: `complete_pebble` replaces both.
    var emotionIds: [UUID]?
    var intensity: Int?
    var positiveness: Int?
    var domainIds: [UUID]?
    var collectionIds: [UUID]?
    /// The card model's slug. Nil omits the key, and `complete_pebble` keeps
    /// the stored skin (absent or null means keep).
    var skin: String?

    init(momentId: UUID) {
        self.momentId = momentId
    }

    private enum CodingKeys: String, CodingKey {
        case intensity, positiveness, skin
        case momentId = "moment_id"
        case emotionIds = "emotion_ids"
        case domainIds = "domain_ids"
        case collectionIds = "collection_ids"
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        func lower(_ ids: [UUID]?) -> [String]? { ids?.map { $0.uuidString.lowercased() } }
        try container.encode(momentId.uuidString.lowercased(), forKey: .momentId)
        try container.encodeIfPresent(lower(emotionIds), forKey: .emotionIds)
        try container.encodeIfPresent(intensity, forKey: .intensity)
        try container.encodeIfPresent(positiveness, forKey: .positiveness)
        try container.encodeIfPresent(lower(domainIds), forKey: .domainIds)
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
              !draft.emotionIds.isEmpty, !domainIds.isEmpty else { return nil }
        self.init(momentId: momentId)
        self.emotionIds = draft.emotionIds
        self.intensity = valence.intensity
        self.positiveness = valence.positiveness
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
        // Without a prefill nothing was cleared here, so no collection is no key: the pebble may
        // have been made, and filed, on another device meanwhile.
        if (draft.prefill?.collectionId ?? nil) == draft.collectionId {
            self.collectionIds = nil
        } else {
            self.collectionIds = draft.collectionId.map { [$0] } ?? []
        }
    }
}
