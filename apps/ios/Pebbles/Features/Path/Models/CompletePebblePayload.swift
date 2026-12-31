import Foundation

/// The `payload` of `complete_pebble(payload jsonb)` (spec §3): the caller's
/// one pebble on `momentId`, inserted or updated. Keys other than
/// `moment_id` are omitted when nil (absent means "keep"; Edit pebble sends
/// only what changed, #1099, F24). iOS never sends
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
    /// The whole pebble from the flow, or from Edit pebble only what changed (A2, F24): `complete_pebble`
    /// keeps what has no key, so what the edit did not touch survives, even changed on another device.
    /// `again`: sent already in a save nobody answered, so the server may hold it, changed here or not.
    /// Nil until the draft is complete, so a caller cannot send a half pebble.
    init?(momentId: UUID, draft: CompleteDraft, again: Set<CompleteDraft.Answer> = []) {
        guard draft.isComplete, let valence = draft.valence else { return nil }
        let sent = draft.prefill == nil ? Set(CompleteDraft.Answer.allCases) : draft.changed.union(again)
        self.init(momentId: momentId)
        if sent.contains(.intensity) { intensity = valence.intensity }
        if sent.contains(.positiveness) { positiveness = valence.positiveness }
        if sent.contains(.emotions) { emotionIds = draft.emotionIds }
        if sent.contains(.domains) { domainIds = draft.domainIds }
        guard sent.contains(.collection) else { return }
        let picked = draft.collectionId.map { [$0] }
        if let prefill = draft.prefill {
            // Put back, it is the whole set again. None left clears it.
            collectionIds = draft.collectionId == prefill.collectionIds.first ? prefill.collectionIds : picked ?? []
        } else {
            // Without a prefill nothing was cleared here, so no collection is no key: the pebble may
            // have been made, and filed, on another device meanwhile.
            collectionIds = picked
        }
    }

    /// The answers it carries.
    var answers: Set<CompleteDraft.Answer> {
        Set(CompleteDraft.Answer.allCases.filter { answer in
            switch answer {
            case .intensity: intensity != nil
            case .positiveness: positiveness != nil
            case .emotions: emotionIds != nil
            case .domains: domainIds != nil
            case .collection: collectionIds != nil
            }
        })
    }
}
