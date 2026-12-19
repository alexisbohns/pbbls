import Foundation

/// A block printed on the opened page below the card.
enum PageBlock: Hashable {
    case date, note, voice, privacy
    /// A bare moment's last block: where it becomes a pebble (part C2).
    case place
    /// The pebble's collections, laid flat (the pebble block, part 2).
    case collections
}

/// Which blocks the opened page prints, top to bottom: the date row first, the
/// note when there are words, the voice when there is one, then the privacy
/// for a pebble or the place for a bare moment, and last a pebble's
/// collections when it is in any.
enum PageBlocks {
    static func shown(words: String?, hasVoice: Bool, isPebble: Bool = true,
                      hasCollections: Bool = false) -> [PageBlock] {
        var blocks: [PageBlock] = [.date]
        if let words, !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { blocks.append(.note) }
        if hasVoice { blocks.append(.voice) }
        blocks.append(isPebble ? .privacy : .place)
        if isPebble && hasCollections { blocks.append(.collections) }
        return blocks
    }
}
