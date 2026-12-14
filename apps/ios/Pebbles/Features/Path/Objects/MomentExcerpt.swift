import Foundation

/// The start of a moment's note, as `path_moments.excerpt` cuts it: the
/// database's `private.excerpt` rule, so the opened page (which reads the
/// whole description) builds the excerpt the Path row carries.
enum MomentExcerpt {
    /// Every run of whitespace (newlines included) collapses to one space and
    /// the ends are trimmed; nil when nothing is left. Longer than `limit`: the
    /// first `limit + 1` characters cut before their last space (so a word
    /// ending exactly at the limit is kept) and trimmed, or the first `limit`
    /// characters when they hold no space. Counts `Character`s, so a grapheme
    /// is never split (stricter than SQL's code points).
    static func make(_ description: String?, limit: Int = 160) -> String? {
        guard let description, limit > 0 else { return nil }
        let collapsed = description.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        guard !collapsed.isEmpty else { return nil }
        guard collapsed.count > limit else { return collapsed }
        let head = collapsed.prefix(limit + 1)
        guard let space = head.lastIndex(of: " ") else { return String(collapsed.prefix(limit)) }
        return String(head[..<space]).trimmingCharacters(in: .whitespaces)
    }
}
