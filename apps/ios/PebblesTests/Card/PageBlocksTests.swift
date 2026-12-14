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
}
