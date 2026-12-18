import Foundation

/// A block printed on the opened page below the card.
enum PageBlock: Hashable {
    case date, note, voice, privacy
    /// A bare moment's last block: where it becomes a pebble (part C2).
    case place
}

/// Which blocks the opened page prints, top to bottom: the date row first, the
/// note when there are words, the voice when there is one, and last the
/// privacy for a pebble or the place for a bare moment.
enum PageBlocks {
    static func shown(words: String?, hasVoice: Bool, isPebble: Bool = true) -> [PageBlock] {
        var blocks: [PageBlock] = [.date]
        if let words, !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { blocks.append(.note) }
        if hasVoice { blocks.append(.voice) }
        blocks.append(isPebble ? .privacy : .place)
        return blocks
    }
}
