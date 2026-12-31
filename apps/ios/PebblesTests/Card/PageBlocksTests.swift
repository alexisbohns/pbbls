import Testing
@testable import Pebbles

@Suite("Page blocks") struct PageBlocksTests {
    /// The final order under the object: note, sharing, people, voice, collections; the pebble block follows them.
    @Test func pebbleOrder() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, hasSharing: true, hasPeople: true, hasCollections: true)
            == [.note, .sharing, .people, .voice, .collections])
    }
    @Test func pebbleMinimum() {
        #expect(PageBlocks.shown(words: "  \n", hasVoice: false, hasSharing: true, hasCollections: false) == [.sharing])
    }
    @Test func unknownSharingNothing() {
        #expect(PageBlocks.shown(words: nil, hasVoice: false, hasSharing: false, hasCollections: false) == [])
    }

    /// A moment whose sharing is not known yet prints no row for it; a bare one's empty pebble block and its call sit under these blocks.
    @Test func unknownSharing() {
        #expect(PageBlocks.shown(words: "x", hasVoice: true, hasSharing: false) == [.note, .voice])
    }

    /// Who was there is not known on a bare seed: no row until the moment loads.
    @Test func unknownPeople() {
        #expect(PageBlocks.shown(words: nil, hasVoice: true, hasPeople: false) == [.sharing, .voice])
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
