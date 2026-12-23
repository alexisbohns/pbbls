import Foundation

/// A block printed on the opened page below the card.
enum PageBlock: Hashable {
    /// The note, who can see the moment, its voice.
    case note, sharing, voice
    /// The pebble's collections, laid flat.
    case collections
}

/// Which blocks the opened page prints, top to bottom: the note when
/// there are words, who can see the moment once that is known, the voice when
/// there is one, and last a pebble's collections when it is in any. The sharing
/// row stands under everything it speaks for (the card and the note) and over
/// what stays private. A bare moment has no collections; its empty pebble block
/// and its call sit below these blocks.
enum PageBlocks {
    static func shown(words: String?, hasVoice: Bool, hasSharing: Bool = true,
                      hasCollections: Bool = false) -> [PageBlock] {
        var blocks: [PageBlock] = []
        if let words, !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { blocks.append(.note) }
        if hasSharing { blocks.append(.sharing) }
        if hasVoice { blocks.append(.voice) }
        if hasCollections { blocks.append(.collections) }
        return blocks
    }
}
