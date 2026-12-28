import SwiftUI

/// A moment's card model (spec "The contract"), like a voice machine skin: it
/// draws a snapshot at a width and nothing else. No state machine, no `Task`,
/// no service. The hosts (the Spine, the held card) own the flight, the frame
/// registry, the ratio's probe and ease, and the turn. The same view draws the
/// Path size and the opened size, by scale.
protocol MomentObject: View {
    /// A stable slug, stored in `pebbles.skin`: `classic`, `instant`, `old-print`,
    /// `tag`, `telegram`, `cassette`.
    static var slug: String { get }
    /// The model's name as the picker and the lab show it.
    static var displayName: LocalizedStringResource { get }
    /// True for a model drawn on the white card shell (`SpineCardShell`), as
    /// today's card is; a model that brings its own ground (paper, a print, a
    /// tag) is drawn bare by the hosts. Defaults to false.
    static var wearsCardShell: Bool { get }
    /// What a moment must have for this model to draw it.
    static var needs: MomentObjectNeeds { get }
    /// The material grains the model draws (`ObjectGrainLayer`), so the Path
    /// makes only those tiles, and none for a Path of today's cards. Defaults
    /// to none.
    static var grains: [ObjectGrain] { get }
    /// The natural aspect, width over height, for this snapshot and its photo ratio.
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat
    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext)
}

extension MomentObject {
    static var wearsCardShell: Bool { false }
    static var grains: [ObjectGrain] { [] }
}

/// What a model requires of a moment: a photo (required, forbidden or either),
/// words (an excerpt) and a voice.
struct MomentObjectNeeds: Equatable {
    enum Presence: Equatable {
        case required, forbidden, either
    }

    let photo: Presence
    let words: Bool
    let voice: Bool

    func met(by snapshot: MomentObjectSnapshot) -> Bool {
        let photoMet: Bool
        switch photo {
        case .required: photoMet = snapshot.hasPhoto
        case .forbidden: photoMet = !snapshot.hasPhoto
        case .either: photoMet = true
        }
        return photoMet && (!words || snapshot.excerpt != nil) && (!voice || snapshot.hasVoice)
    }
}

/// What today's card takes beyond the snapshot that is not the moment's
/// content: the page's soul names, marks and order, how many souls are named
/// in full, and the held card's VoiceOver reading and title focus.
struct MomentObjectContext {
    /// The emotion's palette; nil for a bare moment or an unknown emotion.
    let palette: EmotionPalette?
    /// The emotions' families for the pebble's stone, the main one first.
    let families: [String]
    let soulNames: [String: String]
    let soulGlyphs: [String: [GlyphStroke]]
    /// The persons-of-the-week order, so the strip names people as the page does.
    let soulOrder: [String]
    /// Up to this many souls are named in full: 3 on the Spine, 8 on the held card.
    var namedInFull = 3
    /// The held card's recto: VoiceOver reads the face in the card's order.
    var accessible = false
    /// The held card's VoiceOver landing on the title; nil on the Spine.
    var titleFocus: AccessibilityFocusState<CardFocus?>.Binding?
    /// Which form the host draws: the Path's card or the opened page's.
    var form: MomentObjectForm = .path
    /// How far the pebble's mark has landed (`PebbleMarkLanding`): 0 absent,
    /// 1 laid. Only the completion's print moves it; everywhere else it is
    /// laid, and a moment with no pebble draws no mark whatever it says.
    var markLanding: Double = 1
}

/// The two places a model is drawn. Today's card scales its units and marks
/// differently on each (the Path caps them, the opened page shows a slip in
/// place of a missing photo and the player in place of the voice mark); a
/// later model needs the same distinction for sizing.
enum MomentObjectForm: Equatable {
    case path, opened
}
