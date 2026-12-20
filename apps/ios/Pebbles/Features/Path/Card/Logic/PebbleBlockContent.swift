import Foundation

/// The pebble block's five cells, in reading order: the stone spans the two
/// top rows of the first column, the emotion and the domains sit beside it,
/// the polarity and the intensity make the bottom band.
enum PebbleBlockCell: CaseIterable {
    case stone, emotion, domains, polarity, intensity
}

/// What the block shows, as data: the pebble's stone (valence), emotion and
/// domains, or nothing at all on a bare moment. Pure, so the words, the
/// figures and the accessibility reading are tested without a view.
struct PebbleBlockContent: Equatable {
    /// The block lists three domains at most; a payload carrying more shows its first three.
    static let maxDomains = 3

    let valence: Valence?
    let emotion: EmotionRef?
    let domains: [DomainRef]

    /// A bare moment has no valence, so no stone: the block asks to be filled.
    var isEmpty: Bool { valence == nil }
    var polarity: ValencePolarity? { valence?.polarity }
    var intensity: ValenceSizeGroup? { valence?.sizeGroup }

    static let empty = PebbleBlockContent(valence: nil, emotion: nil, domains: [])

    static func of(_ pebble: MomentDetail.Pebble?) -> PebbleBlockContent {
        guard let pebble else { return .empty }
        return PebbleBlockContent(valence: pebble.valence, emotion: pebble.emotion,
                                  domains: Array(pebble.domains.prefix(maxDomains)))
    }
}
