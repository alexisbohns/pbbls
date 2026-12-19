import Testing
@testable import Pebbles

@Suite("Page blocks") struct PageBlocksTests {
    @Test func bareMinimum() { #expect(PageBlocks.shown(words: nil, hasVoice: false) == [.date, .privacy]) }
    @Test func blankWordsAreNoNote() { #expect(PageBlocks.shown(words: "  \n", hasVoice: false) == [.date, .privacy]) }
    @Test func everything() {
        #expect(PageBlocks.shown(words: "Hi", hasVoice: true) == [.date, .note, .voice, .privacy])
    }
    @Test func seededBlocks() {
        // A seed has no words and no voice yet: the same call, so the blocks grow in place after the load.
        #expect(PageBlocks.shown(words: nil, hasVoice: false).first == .date)
    }

    /// Part C2 Decision 6: a bare moment's page ends on the place, never the privacy.
    @Test func bareBlocks() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, isPebble: false) == [.date, .note, .voice, .place])
        #expect(PageBlocks.shown(words: nil, hasVoice: false, isPebble: false) == [.date, .place])
    }
    @Test func pebbleHasNoPlace() {
        for words in [nil, "", "x"] {
            for hasVoice in [false, true] {
                let blocks = PageBlocks.shown(words: words, hasVoice: hasVoice, isPebble: true)
                #expect(!blocks.contains(.place))
                #expect(blocks == PageBlocks.shown(words: words, hasVoice: hasVoice))
            }
        }
    }

    /// Part 2 of the pebble block: the collections line ends a pebble's page, under the privacy.
    @Test func collectionsLast() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, hasCollections: true)
            == [.date, .note, .voice, .privacy, .collections])
    }
    @Test func noCollectionsNoLine() {
        #expect(!PageBlocks.shown(words: "x", hasVoice: true, hasCollections: false).contains(.collections))
        #expect(!PageBlocks.shown(words: "x", hasVoice: true).contains(.collections))
    }
}
