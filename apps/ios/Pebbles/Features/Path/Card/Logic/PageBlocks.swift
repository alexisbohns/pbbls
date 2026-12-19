import Foundation

/// A block printed on the opened page below the card.
enum PageBlock: Hashable {
    /// Who can see the pebble: its grade, no sentence.
    case sharing, note, voice
    /// The pebble's collections, laid flat.
    case collections
}

/// Which blocks the opened page prints, top to bottom: for a pebble its
/// sharing row first, then the note when there are words, the voice when there
/// is one, and last its collections when it is in any; the pebble block follows
/// them. A bare moment has no sharing row and no collections: its note and
/// voice, then its empty pebble block and its call, which sit below these blocks.
enum PageBlocks {
    static func shown(words: String?, hasVoice: Bool, isPebble: Bool = true,
                      hasCollections: Bool = false) -> [PageBlock] {
        var blocks: [PageBlock] = isPebble ? [.sharing] : []
        if let words, !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { blocks.append(.note) }
        if hasVoice { blocks.append(.voice) }
        if isPebble, hasCollections { blocks.append(.collections) }
        return blocks
    }
}
