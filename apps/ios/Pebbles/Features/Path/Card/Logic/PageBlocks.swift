import Foundation

/// A block printed on the opened page below the card.
enum PageBlock: Hashable {
    case date, note, voice, privacy
    /// The pebble's collections, laid flat (the pebble block, part 2).
    case collections
}

/// Which blocks the opened page prints, top to bottom: the date row first, the
/// note when there are words, the voice when there is one, then for a pebble
/// its privacy and last its collections when it is in any. A bare moment has
/// neither: its empty pebble block and its call sit below these blocks.
enum PageBlocks {
    static func shown(words: String?, hasVoice: Bool, isPebble: Bool = true,
                      hasCollections: Bool = false) -> [PageBlock] {
        var blocks: [PageBlock] = [.date]
        if let words, !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { blocks.append(.note) }
        if hasVoice { blocks.append(.voice) }
        guard isPebble else { return blocks }
        blocks.append(.privacy)
        if hasCollections { blocks.append(.collections) }
        return blocks
    }
}
