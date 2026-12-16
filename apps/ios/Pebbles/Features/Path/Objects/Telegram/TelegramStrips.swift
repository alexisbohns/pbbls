import CoreGraphics
import Foundation
import UIKit

/// The telegram's message (#1751, boards h7 and k2): the title, then the start
/// of the note, in capitals, "STOP" at each sentence's end, pasted on the form
/// as strips of tape. Pure, so the tests pin the words and the breaks with a
/// measure of their own; the view measures with the strip's `UIFont`, once
/// per message and width (`layout`, memoised), never per frame.
enum TelegramStrips {
    /// The marks that end a sentence: a run of them becomes " STOP".
    private static let enders: Set<Character> = [".", "!", "?", "…", "؟"]
    /// Closing marks that may follow a sentence's end before the space ("oui.»").
    private static let closers: Set<Character> = ["\"", "'", "»", "”", "’", ")", "]"]
    static let stop = "STOP"
    static let ellipsis = "…"

    /// "IL A DIT OUI STOP RENDEZ-VOUS DIMANCHE STOP ÇA STOP STOP": the name,
    /// then STOP, then the excerpt. A run of `.`, `!`, `?` or `…` that ends a
    /// sentence (followed by a space or the end, closing quotes aside) becomes
    /// " STOP"; one inside a word ("3.5", "U.S", "(etc.),") is kept, with the
    /// closing marks after it ("U.S.'s", "(ETC.), OK"). An excerpt the
    /// database cut mid-sentence takes no trailing STOP. Uppercased with
    /// `locale` (a script without case is left as it is), whitespace
    /// collapsed; empty when there is nothing to say.
    static func message(name: String?, excerpt: String?, locale: Locale) -> String {
        var parts: [String] = []
        if let name = stopped(name), !name.text.isEmpty {
            parts.append(name.endsWithStop ? name.text : name.text + " " + stop)
        }
        if let words = stopped(excerpt), !words.text.isEmpty {
            parts.append(words.text)
        }
        return parts.joined(separator: " ").uppercased(with: locale)
    }

    /// `text` with its sentence ends as STOP and its whitespace collapsed; nil for nothing.
    private static func stopped(_ text: String?) -> (text: String, endsWithStop: Bool)? {
        guard let text else { return nil }
        let characters = Array(text)
        var out = ""
        var index = 0
        var endsWithStop = false
        while index < characters.count {
            let character = characters[index]
            guard enders.contains(character) else {
                out.append(character)
                if !character.isWhitespace { endsWithStop = false }
                index += 1
                continue
            }
            var end = index
            while end < characters.count, enders.contains(characters[end]) { end += 1 }
            var after = end
            while after < characters.count, closers.contains(characters[after]) { after += 1 }
            let atSentenceEnd = after == characters.count || characters[after].isWhitespace
            if atSentenceEnd {
                out.append(contentsOf: characters[end..<after])
                out += " " + stop + " "
                endsWithStop = true
                index = after
            } else {
                // Inside a sentence: keep the marks; what follows them (a closer, an apostrophe) is read next.
                out.append(contentsOf: characters[index..<end])
                endsWithStop = false
                index = end
            }
        }
        let collapsed = out.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return collapsed.isEmpty ? nil : (collapsed, endsWithStop)
    }

    /// The message cut into strips, one per entry of `widths`: greedy on
    /// words; a word wider than a whole strip is broken between grapheme
    /// clusters (an emoji is never split). When the message does not fit, the
    /// last strip ends with "…" and still fits its width.
    static func lines(_ message: String, widths: [CGFloat], measure: (String) -> CGFloat) -> [String] {
        guard !widths.isEmpty else { return [] }
        var words = message.split(separator: " ").map(String.init)
        guard !words.isEmpty else { return [] }
        var lines: [String] = []
        for width in widths {
            guard !words.isEmpty else { break }
            var line = ""
            while let word = words.first {
                let candidate = line.isEmpty ? word : line + " " + word
                if measure(candidate) <= width {
                    line = candidate
                    words.removeFirst()
                } else if line.isEmpty {
                    let (head, rest) = split(word, width: width, measure: measure)
                    line = head
                    // A single grapheme wider than the strip leaves no rest: the word is done, no empty strip.
                    if rest.isEmpty { words.removeFirst() } else { words[0] = rest }
                    break
                } else {
                    break
                }
            }
            lines.append(line)
        }
        if !words.isEmpty, let width = widths.last, var last = lines.popLast() {
            last = ellipsised(last, width: width, measure: measure)
            lines.append(last)
        }
        return lines
    }

    /// The longest head of `word` that fits `width`, at least one character, and the rest.
    private static func split(_ word: String, width: CGFloat, measure: (String) -> CGFloat) -> (String, String) {
        var head = ""
        for character in word {
            let next = head + String(character)
            if !head.isEmpty && measure(next) > width { break }
            head = next
        }
        return (head, String(word.dropFirst(head.count)))
    }

    /// `line` shortened until it fits `width` with "…" after it: whole words
    /// first while more than one is left, then characters.
    private static func ellipsised(_ line: String, width: CGFloat, measure: (String) -> CGFloat) -> String {
        var line = line
        while !line.isEmpty, measure(line + ellipsis) > width {
            if let space = line.lastIndex(of: " ") {
                line = String(line[..<space])
            } else {
                line.removeLast()
            }
        }
        return line + ellipsis
    }

    /// The words box: the excerpt's whitespace-separated words.
    static func wordCount(_ excerpt: String?) -> Int {
        excerpt?.split(whereSeparator: \.isWhitespace).count ?? 0
    }

    // MARK: - The view's layout, memoised

    /// The strip's width in object units before its tape's padding: lines 3
    /// and 4 are shorter, leaving the postmark its corner.
    static let stripWidths: [CGFloat] = [84, 84, 58, 58]
    /// The tape's padding either side of the words, in object units.
    static let tapePadding: CGFloat = 1.8

    private static let lock = NSLock()
    private static var memo: [MemoKey: [String]] = [:]
    /// Enough for every telegram on a screen at two widths; cleared, not evicted, past it.
    private static let memoLimit = 64

    private struct MemoKey: Hashable {
        let message: String
        let size: CGFloat
        let tracking: CGFloat
    }

    /// The strips at object unit `u`, measured with `font` and `tracking`
    /// (the strip's own): computed once per message and size, then remembered.
    static func layout(_ message: String, u: CGFloat, font: UIFont, tracking: CGFloat) -> [String] {
        let key = MemoKey(message: message, size: font.pointSize, tracking: tracking)
        lock.lock()
        if let known = memo[key] {
            lock.unlock()
            return known
        }
        lock.unlock()
        let attributes: [NSAttributedString.Key: Any] = [.font: font, .kern: tracking]
        let widths = stripWidths.map { $0 * u - 2 * tapePadding * u }
        let lines = lines(message, widths: widths) { text in
            ceil((text as NSString).size(withAttributes: attributes).width)
        }
        lock.lock()
        if memo.count >= memoLimit { memo.removeAll() }
        memo[key] = lines
        lock.unlock()
        return lines
    }
}
