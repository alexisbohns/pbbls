import Foundation

/// A block printed on the opened page below the card.
enum PageBlock: Hashable {
    case date, note, voice, privacy
}

/// Which blocks the opened page prints, top to bottom: the date row first and
/// the privacy last, the note when there are words, the voice when there is one.
enum PageBlocks {
    static func shown(words: String?, hasVoice: Bool) -> [PageBlock] {
        var blocks: [PageBlock] = [.date]
        if let words, !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { blocks.append(.note) }
        if hasVoice { blocks.append(.voice) }
        blocks.append(.privacy)
        return blocks
    }
}
