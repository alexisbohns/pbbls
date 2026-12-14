import CoreGraphics
import Testing
@testable import Pebbles

/// The opened page's date row (moment objects part 1): the turn row's rule, plus
/// always stacked at an accessibility type size.
@Suite("FooterArrangement")
struct FooterArrangementTests {
    @Test("at an accessibility size the row stacks whatever the widths")
    func accessibilityStacks() {
        #expect(FooterArrangement.stacked(turnWidth: 40, available: 300, accessibilitySize: true))
        #expect(FooterArrangement.stacked(turnWidth: 151, available: 300, accessibilitySize: true))
    }

    @Test("below an accessibility size the footer's own rule decides")
    func ruleKept() {
        #expect(!FooterArrangement.stacked(turnWidth: 150, available: 300, accessibilitySize: false))
        #expect(FooterArrangement.stacked(turnWidth: 151, available: 300, accessibilitySize: false))
    }
}
