import CoreGraphics
import Foundation

/// Everything a moment object draws that is content (spec "The contract"). It
/// is built from a summary only, so the Path (a `path_moments` row) and the
/// opened page (`MomentSummary(detail:)`) build the same value.
///
/// A moment with no pebble still gets a snapshot: the Spine draws a card for a
/// bare moment with a photo. It reads as the Spine's blank card does today:
/// intensity 2 and positiveness 0 (`neutralMedium`), no emotion, no glyph, no
/// souls, and `hasPebble` false: the blank card. `emotion` alone cannot say
/// so, since a pebble whose emotion did not decode wears the brand ramp, not
/// the blank one, as the Spine draws it today.
struct MomentObjectSnapshot: Hashable {
    let name: String?
    let happenedAt: Date
    let hasPhoto: Bool
    /// The first photo's storage path, as today's card draws it.
    let photoPath: String?
    /// The photo's probed ratio (width over height); nil while pending.
    let photoRatio: CGFloat?
    let excerpt: String?
    let hasVoice: Bool
    /// False for a moment with no pebble yet: the blank card.
    let hasPebble: Bool
    let intensity: Int
    let positiveness: Int
    let emotion: EmotionRef?
    let glyph: PebbleGlyph?
    /// Ordered as the summary carries them. A `path_moments` soul may carry a
    /// `glyphId` that a detail's soul does not; models take the marks from the
    /// context's `soulGlyphs`, never from here.
    let souls: [PathSoul]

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
        glyph = summary.pebble?.glyph
        souls = summary.pebble?.souls ?? []
    }
}

extension MomentObjectSnapshot {
    /// The pebble's valence; `neutralMedium` for a moment with no pebble, as
    /// the Spine draws a blank card.
    var valence: Valence { Valence.resolved(positiveness: positiveness, intensity: intensity) }

    /// The souls' ids lowercased, as `SpineMoment.soulIds` gives them.
    var soulIds: [String] { souls.map { $0.id.uuidString.lowercased() } }
}
