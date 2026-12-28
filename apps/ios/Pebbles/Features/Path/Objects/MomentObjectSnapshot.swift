import CoreGraphics
import Foundation

/// Everything a moment object draws that is content (spec "The contract"). It
/// is built from a summary only, so the Path (a `path_moments` row) and the
/// opened page (`MomentSummary(detail:)`) build the same value.
///
/// A moment with no pebble still gets a snapshot: the Spine draws every bare
/// moment as its proposal's object, unsealed. It carries intensity 2 and
/// positiveness 0 (`neutralMedium`), no emotion, no glyph, no souls, and
/// `hasPebble` false: the unsealed object. `emotion` alone cannot say so,
/// since a pebble whose emotion did not decode wears the brand ramp, not the
/// neutral one.
///
/// Hosts key on the moment's id, never on the snapshot: its `photoRatio`
/// changes when the probe lands, and the seed's snapshot is replaced by the
/// loaded detail's.
struct MomentObjectSnapshot: Hashable {
    /// A soul as a model may read it: who, by name. Its mark comes from the
    /// context's `soulGlyphs`, so a `path_moments` soul's `glyph_id` (which
    /// `v_moments_full` does not carry) never makes the Path's snapshot differ
    /// from the opened page's.
    struct Soul: Hashable {
        let id: UUID
        let name: String
    }

    let name: String?
    let happenedAt: Date
    let hasPhoto: Bool
    /// The first photo's storage path, as today's card draws it.
    let photoPath: String?
    /// The photo's probed ratio (width over height); nil while pending.
    private(set) var photoRatio: CGFloat?
    let excerpt: String?
    let hasVoice: Bool
    /// False for a moment with no pebble yet: the object is unsealed.
    let hasPebble: Bool
    let intensity: Int
    let positiveness: Int
    let emotion: EmotionRef?
    /// The pebble's second emotion, for the stone; nil with only one.
    let secondaryEmotion: EmotionRef?
    let glyph: PebbleGlyph?
    /// Ordered as the summary carries them.
    let souls: [Soul]
    /// What the stone is seeded from, as `SpineStone(moment:)` takes it: the
    /// pebble's id, or the moment's for a moment with no pebble. Both ids
    /// survive `MomentSummary(detail:)`, so the opened page seeds the Path's stone.
    private let stoneSeedId: UUID

    init(summary: MomentSummary, ratio: CGFloat?) {
        name = summary.name
        happenedAt = summary.happenedAt
        photoPath = summary.firstSnapPath
        hasPhoto = summary.firstSnapPath != nil
        photoRatio = ratio
        excerpt = summary.excerpt
        hasVoice = summary.hasVoice
        hasPebble = summary.pebble != nil
        intensity = summary.pebble?.intensity ?? 2
        positiveness = summary.pebble?.positiveness ?? 0
        emotion = summary.pebble?.emotion
        secondaryEmotion = summary.pebble?.secondaryEmotion
        glyph = summary.pebble?.glyph
        souls = (summary.pebble?.souls ?? []).map { Soul(id: $0.id, name: $0.name) }
        stoneSeedId = summary.pebble?.id ?? summary.id
    }
}

extension MomentObjectSnapshot {
    /// The pebble's valence; `neutralMedium` for a moment with no pebble, the
    /// unsealed object's.
    var valence: Valence { Valence.resolved(positiveness: positiveness, intensity: intensity) }

    /// The souls' ids lowercased, as `SpineMoment.soulIds` gives them.
    var soulIds: [String] { souls.map { $0.id.uuidString.lowercased() } }

    /// The same content at a photo ratio a host probed after building it (the
    /// card picker's). Every other field is kept.
    func with(ratio: CGFloat?) -> MomentObjectSnapshot {
        var copy = self
        copy.photoRatio = ratio
        return copy
    }

    /// The stone's seed, hashed when a model draws its stone, not for every
    /// snapshot (`resolve` builds one per moment and never reads it).
    var stoneSeed: UInt32 { StableHash.seed(stoneSeedId) }
}
