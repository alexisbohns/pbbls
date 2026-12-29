import Foundation

/// One row of `path_moments()` (spec §4): a moment on the caller's Path.
/// `pebble` is nil for an uncompleted moment (D2), which draws as a blank
/// stone. Also the row shape of the soul and collection detail lists.
struct MomentSummary: Identifiable, Decodable, Hashable {

    struct PebbleSummary: Identifiable, Decodable, Hashable {
        let id: UUID
        let intensity: Int
        let positiveness: Int
        let visibility: Visibility
        let emotion: EmotionRef?
        let glyph: PebbleGlyph?
        /// Ordered by name, as the server sends them (#1121). `[]` on a row
        /// from before #1121, so an older payload still decodes.
        let souls: [PathSoul]
        /// `pebble.skin`, the card model's slug, raw: nil on a row from before
        /// the column and on a pebble that never chose one. An unknown slug
        /// is kept as sent; resolving it to a model is the reader's job.
        /// A `var`, so the memberwise initialiser takes it last with a nil
        /// default and the Spine's fixtures compile unchanged.
        var skin: String?
        /// `pebble.secondary_emotion`: nil on a pebble with one emotion, and on
        /// a row from before the column (#1876). `emotion` stays the main one.
        /// A `var` for the same reason as `skin`.
        var secondaryEmotion: EmotionRef?

        var valence: Valence { Valence.resolved(positiveness: positiveness, intensity: intensity) }

        // swiftlint:disable:next nesting
        fileprivate enum CodingKeys: String, CodingKey {
            case id, intensity, positiveness, visibility, emotion, glyph, souls, skin
            case secondaryEmotion = "secondary_emotion"
        }
    }

    let id: UUID
    let name: String?
    let happenedAt: Date
    let createdAt: Date
    let firstSnapPath: String?
    let pebble: PebbleSummary?
    /// `path_moments.has_voice`; a row from before voice notes reads `false`.
    let hasVoice: Bool
    /// `path_moments.excerpt`: the start of the note, cut on a word, or nil
    /// (no note, or a row from before the column).
    let excerpt: String?

    var isCompleted: Bool { pebble != nil }

    private enum CodingKeys: String, CodingKey {
        case id, name, pebble
        case happenedAt = "happened_at"
        case createdAt = "created_at"
        case firstSnapPath = "first_snap_path"
        case hasVoice = "has_voice"
        case excerpt
    }

    init(
        id: UUID,
        name: String?,
        happenedAt: Date,
        createdAt: Date,
        firstSnapPath: String?,
        pebble: PebbleSummary?,
        hasVoice: Bool = false,
        excerpt: String? = nil
    ) {
        self.id = id
        self.name = name
        self.happenedAt = happenedAt
        self.createdAt = createdAt
        self.firstSnapPath = firstSnapPath
        self.pebble = pebble
        self.hasVoice = hasVoice
        self.excerpt = excerpt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(UUID.self, forKey: .id)
        name = try container.decodeIfPresent(String.self, forKey: .name)
        happenedAt = try container.decodeFlexibleDate(forKey: .happenedAt)
        createdAt = try container.decodeFlexibleDate(forKey: .createdAt)
        firstSnapPath = try container.decodeIfPresent(String.self, forKey: .firstSnapPath)
        pebble = try container.decodeIfPresent(PebbleSummary.self, forKey: .pebble)
        hasVoice = try container.decodeIfPresent(Bool.self, forKey: .hasVoice) ?? false
        excerpt = try container.decodeIfPresent(String.self, forKey: .excerpt)
    }
}

// In an extension, so the struct keeps its memberwise initialiser (the Spine's
// fixture week builds pebbles with it).
extension MomentSummary.PebbleSummary {
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(UUID.self, forKey: .id)
        intensity = try container.decode(Int.self, forKey: .intensity)
        positiveness = try container.decode(Int.self, forKey: .positiveness)
        visibility = try container.decode(Visibility.self, forKey: .visibility)
        emotion = try container.decodeIfPresent(EmotionRef.self, forKey: .emotion)
        glyph = try container.decodeIfPresent(PebbleGlyph.self, forKey: .glyph)
        souls = try container.decodeIfPresent([PathSoul].self, forKey: .souls) ?? []
        skin = try container.decodeIfPresent(String.self, forKey: .skin)
        secondaryEmotion = try container.decodeIfPresent(EmotionRef.self, forKey: .secondaryEmotion)
    }
}
