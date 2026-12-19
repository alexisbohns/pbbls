import Testing
@testable import Pebbles

@Suite("Page blocks") struct PageBlocksTests {
    /// The final order under the object: sharing, note, voice, collections; the pebble block follows them.
    @Test func pebbleOrder() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, isPebble: true, hasCollections: true)
            == [.sharing, .note, .voice, .collections])
    }
    @Test func pebbleMinimum() {
        #expect(PageBlocks.shown(words: "  \n", hasVoice: false, isPebble: true, hasCollections: false) == [.sharing])
    }
    @Test func bareNothing() {
        #expect(PageBlocks.shown(words: nil, hasVoice: false, isPebble: false, hasCollections: false) == [])
    }
    @Test func bareHasNoSharingRow() {
        #expect(!PageBlocks.shown(words: "x", hasVoice: true, isPebble: false, hasCollections: true).contains(.sharing))
    }

    /// A bare moment's page prints no sharing row; its empty pebble block and its call sit under these blocks.
    @Test func bareWithWords() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, isPebble: false) == [.note, .voice])
    }

    /// A seed has no words and no voice yet: the same call, so the blocks grow in place after the load.
    @Test func seededBlocks() {
        #expect(PageBlocks.shown(words: nil, hasVoice: false) == [.sharing])
    }

    /// The collections line ends a pebble's rows, under the voice.
    @Test func noCollectionsNoLine() {
        #expect(!PageBlocks.shown(words: "x", hasVoice: true, hasCollections: false).contains(.collections))
        #expect(!PageBlocks.shown(words: "x", hasVoice: true).contains(.collections))
    }
}
