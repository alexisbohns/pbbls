import Foundation

/// The start of a moment's note, as `path_moments.excerpt` cuts it: the
/// database's `private.excerpt` rule, so the opened page (which reads the
/// whole description) builds the excerpt the Path row carries.
enum MomentExcerpt {
    /// The whitespace the rule knows, as the SQL class does: space, tab, line
    /// feed, carriage return, form feed and vertical tab. Anything else (a
    /// no-break space included) is an ordinary character.
    private static let whitespace: Set<Unicode.Scalar> = [" ", "\t", "\n", "\r", "\u{0C}", "\u{0B}"]

    /// Every run of those six characters collapses to one space and the ends
    /// are trimmed; nil when nothing is left. Counted in Unicode scalars, as
    /// Postgres counts code points: longer than `limit`, the first `limit + 1`
    /// scalars cut before their last space (so a word ending exactly at the
    /// limit is kept) and trimmed, or the first `limit` scalars when they hold
    /// no space. That last cut may split a multi-scalar grapheme, as `left()`
    /// does on the database.
    static func make(_ description: String?, limit: Int = 160) -> String? {
        guard let description, limit > 0 else { return nil }
        var collapsed: [Unicode.Scalar] = []
        var pendingSpace = false
        for scalar in description.unicodeScalars {
            if whitespace.contains(scalar) {
                pendingSpace = !collapsed.isEmpty
            } else {
                if pendingSpace { collapsed.append(" ") }
                pendingSpace = false
                collapsed.append(scalar)
            }
        }
        guard !collapsed.isEmpty else { return nil }
        guard collapsed.count > limit else { return string(collapsed[...]) }
        let head = collapsed.prefix(limit + 1)
        guard let space = head.lastIndex(of: " ") else { return string(collapsed.prefix(limit)) }
        // `collapsed` holds no run of spaces and does not start with one, so the cut needs no trim.
        return string(head[..<space])
    }

    private static func string(_ scalars: ArraySlice<Unicode.Scalar>) -> String {
        var view = String.UnicodeScalarView()
        view.append(contentsOf: scalars)
        return String(view)
    }
}
