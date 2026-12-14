import Testing
@testable import Pebbles

/// `MomentExcerpt` mirrors the database's `private.excerpt` (migration
/// 20261214120000): the same assertions, so the opened page cuts a note where
/// `path_moments` does.
@Suite("Moment excerpt")
struct MomentExcerptTests {

    @Test("no note gives no excerpt")
    func none() {
        #expect(MomentExcerpt.make(nil) == nil)
    }

    @Test("a blank note gives no excerpt")
    func blank() {
        #expect(MomentExcerpt.make("   ") == nil)
        #expect(MomentExcerpt.make(" \n\t ") == nil)
    }

    @Test("a long sentence is cut on a word, within the limit")
    func longSentence() throws {
        let long = String(repeating: "The rails hummed all the way to Lyon and I watched the fields go by. ", count: 7)
        let collapsed = long.trimmingCharacters(in: .whitespaces)
        let excerpt = try #require(MomentExcerpt.make(long))
        #expect(excerpt.count <= 160)
        #expect(collapsed.hasPrefix(excerpt))
        #expect(collapsed.dropFirst(excerpt.count).first == " ")
    }

    @Test("a word ending exactly at the limit is kept")
    func wordAtLimit() {
        let a160 = String(repeating: "a", count: 160)
        #expect(MomentExcerpt.make(a160 + " b") == a160)
        // A cut of the first 160 at their last space would give "x".
        let a158 = String(repeating: "a", count: 158)
        #expect(MomentExcerpt.make("x " + a158 + " b") == "x " + a158)
    }

    @Test("a note with no space is cut at the limit")
    func noSpace() {
        #expect(MomentExcerpt.make(String(repeating: "x", count: 300))?.count == 160)
    }

    @Test("the limit counts Unicode scalars, as Postgres counts code points")
    func scalars() throws {
        // "🪨" and the precomposed "é" are one scalar each.
        let excerpt = try #require(MomentExcerpt.make(String(repeating: "🪨\u{E9}", count: 150)))
        #expect(excerpt.unicodeScalars.count == 160)
        #expect(excerpt.hasPrefix("🪨\u{E9}🪨\u{E9}"))
    }

    @Test("a flag is two scalars: 100 flags with no space keep the first 80")
    func flags() throws {
        let excerpt = try #require(MomentExcerpt.make(String(repeating: "🇫🇷", count: 100)))
        #expect(excerpt.unicodeScalars.count == 160)
        #expect(excerpt == String(repeating: "🇫🇷", count: 80))
    }

    @Test("a no-break space is an ordinary character: never collapsed, never trimmed")
    func noBreakSpace() {
        #expect(MomentExcerpt.make("\u{A0}a\u{A0}\u{A0}b\u{A0}") == "\u{A0}a\u{A0}\u{A0}b\u{A0}")
        #expect(MomentExcerpt.make("\u{A0}") == "\u{A0}")
    }

    @Test("form feed and vertical tab are whitespace")
    func asciiWhitespace() {
        #expect(MomentExcerpt.make("\u{0C}a\u{0B}\r\nb\t") == "a b")
    }

    @Test("whitespace collapses and trims")
    func collapses() {
        #expect(MomentExcerpt.make("  a\n\nb  ") == "a b")
    }

    @Test("a short note is kept whole")
    func short() {
        #expect(MomentExcerpt.make("Coffee with Ana before the train.") == "Coffee with Ana before the train.")
    }
}
