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

    /// Part 3 of the pebble block: a bare moment's page prints no place; the empty block and the call
    /// sit under the blocks, outside them.
    @Test func bareWithWords() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, isPebble: false) == [.date, .note, .voice])
    }
    @Test func bareWithoutWords() { #expect(PageBlocks.shown(words: nil, hasVoice: false, isPebble: false) == [.date]) }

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
