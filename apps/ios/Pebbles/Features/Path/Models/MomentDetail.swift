import Foundation

/// One row of `v_moments_full` (spec §4): the moment, its snaps, and
/// `pebble` = the CALLER's own pebble on it, or nil (uncompleted, or a
/// connection's moment). Read model of the read page and both edit sheets.
struct MomentDetail: Identifiable, Decodable, Hashable {

    struct Snap: Identifiable, Decodable, Hashable {
        let id: UUID
        let storagePath: String
        let sortOrder: Int

        private enum CodingKeys: String, CodingKey {
            case id
            case storagePath = "storage_path"
            case sortOrder = "sort_order"
        }
    }

    /// `v_moments_full.souls[]` and its copy `pebble.souls[]` are `{id, name}` only. The read page
    /// takes each soul's glyph from `ReferenceDataService.souls` (A6).
    struct SoulRef: Identifiable, Decodable, Hashable {
        let id: UUID
        let name: String
    }

    struct CollectionRef: Identifiable, Decodable, Hashable {
        let id: UUID
        let name: String
        let glyphId: UUID?

        private enum CodingKeys: String, CodingKey {
            case id, name
            case glyphId = "glyph_id"
        }
    }

    struct Pebble: Identifiable, Decodable, Hashable {
        let id: UUID
        let intensity: Int
        let positiveness: Int
        let visibility: Visibility
        let emotion: EmotionRef
        let glyph: PebbleGlyph?
        let domains: [DomainRef]
        let souls: [SoulRef]
        let collections: [CollectionRef]
        /// `pebble.skin`, the card model's slug, raw: nil when absent or null;
        /// an unknown slug is kept as sent.
        let skin: String?
        /// `pebble.secondary_emotion`: nil on a pebble with one emotion, and on
        /// a payload from before the column (#1876). `emotion` stays the main one.
        var secondaryEmotion: EmotionRef?

        var valence: Valence { Valence.resolved(positiveness: positiveness, intensity: intensity) }

        private enum CodingKeys: String, CodingKey {
            case id, intensity, positiveness, visibility, emotion, glyph, domains, souls, collections, skin
            case secondaryEmotion = "secondary_emotion"
        }

        init(from decoder: Decoder) throws {
            let container = try decoder.container(keyedBy: CodingKeys.self)
            id = try container.decode(UUID.self, forKey: .id)
            intensity = try container.decode(Int.self, forKey: .intensity)
            positiveness = try container.decode(Int.self, forKey: .positiveness)
            visibility = try container.decode(Visibility.self, forKey: .visibility)
            emotion = try container.decode(EmotionRef.self, forKey: .emotion)
            glyph = try container.decodeIfPresent(PebbleGlyph.self, forKey: .glyph)
            domains = try container.decodeIfPresent([DomainRef].self, forKey: .domains) ?? []
            souls = try container.decodeIfPresent([SoulRef].self, forKey: .souls) ?? []
            collections = try container.decodeIfPresent([CollectionRef].self, forKey: .collections) ?? []
            skin = try container.decodeIfPresent(String.self, forKey: .skin)
            secondaryEmotion = try container.decodeIfPresent(EmotionRef.self, forKey: .secondaryEmotion)
        }
    }

    /// The pebble whose karma an edit of this moment may announce: words or a
    /// voice added later earn 1 (#1944). Nil without a pebble, and on a
    /// high-distress one: the server still pays it, the app stays quiet.
    var karmaPebbleId: UUID? {
        pebble.flatMap { $0.valence.quietSuccess ? nil : $0.id }
    }

    let id: UUID
    let userId: UUID
    let name: String?
    let description: String?
    let happenedAt: Date
    let hiddenAt: Date?
    let createdAt: Date
    let updatedAt: Date
    let snaps: [Snap]
    let pebble: Pebble?
    /// The view's `souls` as sent: nil when the payload has no such key.
    /// `HeldCardModel.peopleSaved` replaces it with a set just written.
    var souls: [SoulRef]?
    /// Who was there, by name (F14). The moment's own list, even empty; the
    /// pebble's copy stands in only for a payload without the key.
    var people: [SoulRef] { souls ?? pebble?.souls ?? [] }
    /// Nil for no voice note, and for one this build cannot read: a malformed
    /// `voice` never fails the moment.
    let voice: VoiceNote?
    /// Who can read the moment. Nil on a payload without the columns and on an
    /// audience this build does not know: the page then says nothing rather
    /// than understate it.
    let sharing: MomentSharing?
    /// What the Path's summary knew that a seed's detail cannot hold (it has no
    /// description and no voice): set only by `init(seed:)`, nil on a loaded
    /// detail, so `MomentSummary(detail:)` gives the seed's snapshot the Path's
    /// excerpt and voice, and nothing of it outlives the load.
    let seeded: Seeded?

    struct Seeded: Hashable {
        let excerpt: String?
        let hasVoice: Bool
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, description, snaps, pebble, souls, voice, audience
        case userId = "user_id"
        case happenedAt = "happened_at"
        case hiddenAt = "hidden_at"
        case createdAt = "created_at"
        case updatedAt = "updated_at"
        case audienceConnectionIds = "audience_connection_ids"
        case photosShared = "photos_shared"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(UUID.self, forKey: .id)
        userId = try container.decode(UUID.self, forKey: .userId)
        name = try container.decodeIfPresent(String.self, forKey: .name)
        description = try container.decodeIfPresent(String.self, forKey: .description)
        happenedAt = try container.decodeFlexibleDate(forKey: .happenedAt)
        hiddenAt = try container.decodeFlexibleDateIfPresent(forKey: .hiddenAt)
        createdAt = try container.decodeFlexibleDate(forKey: .createdAt)
        updatedAt = try container.decodeFlexibleDate(forKey: .updatedAt)
        snaps = (try container.decodeIfPresent([Snap].self, forKey: .snaps) ?? [])
            .sorted { $0.sortOrder < $1.sortOrder }
        pebble = try container.decodeIfPresent(Pebble.self, forKey: .pebble)
        souls = try container.decodeIfPresent([SoulRef].self, forKey: .souls)
        voice = try? container.decodeIfPresent(VoiceNote.self, forKey: .voice)
        seeded = nil
        sharing = try container.decodeIfPresent(String.self, forKey: .audience)
            .flatMap(MomentAudience.init(rawValue:))
            .map { level in
                MomentSharing(level: level,
                              connectionIds: Set(try container.decodeIfPresent([UUID].self,
                                                                               forKey: .audienceConnectionIds) ?? []),
                              photosShared: try container.decodeIfPresent(Bool.self, forKey: .photosShared) ?? false)
            }
    }
}
