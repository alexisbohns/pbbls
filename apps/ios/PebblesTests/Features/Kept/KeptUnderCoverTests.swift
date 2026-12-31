import Foundation
import Testing
@testable import Pebbles

@Suite("What a cover that keeps moments leaves to check")
struct KeptUnderCoverTests {
    @Test("achievements are checked once something was kept, unless a pebble's own flow did it")
    func needsCheck() {
        var cover = KeptUnderCover()
        #expect(!cover.needsCheck, "discarded, or never sent")
        cover.changed(nil)
        #expect(!cover.needsCheck, "nobody knows that anything was kept")
        cover.changed(UUID())
        #expect(cover.needsCheck)
        cover.pebbleMade()
        #expect(!cover.needsCheck)
        cover.changed(UUID())
        #expect(!cover.needsCheck, "a change to that same moment")
    }
}
