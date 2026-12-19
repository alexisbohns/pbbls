import CoreGraphics
import Testing
@testable import Pebbles

@Suite("Pebble block layout") struct PebbleBlockLayoutTests {
    @Test func columns() { #expect(PebbleBlockLayout.column(boxWidth: 342) == 160.5) }

    @Test func stoneCell() { #expect(PebbleBlockLayout.stoneCellHeight == 179) }

    @Test func boxTakesThePageColumn() {
        #expect(PebbleBlockLayout.boxWidth(available: 393) == CardLayout.cardWidth(available: 393))
    }

    @Test(arguments: ValenceSizeGroup.allCases)
    func stoneFitsItsHollowWithRings(size: ValenceSizeGroup) {
        let column = PebbleBlockLayout.column(boxWidth: PebbleBlockLayout.boxWidth(available: 393))
        let stone = PebbleBlockLayout.stoneSize(size, column: column)
        #expect(stone.width <= column - 2 * PebbleBlockLayout.cellPadding)
        #expect(stone.height + 0.6 * stone.width
            <= PebbleBlockLayout.stoneCellHeight - 2 * PebbleBlockLayout.cellPadding)
    }

    @Test func sizesKeepTheirOrder() {
        let column = PebbleBlockLayout.column(boxWidth: PebbleBlockLayout.boxWidth(available: 393))
        let small = PebbleBlockLayout.stoneSize(.small, column: column)
        let medium = PebbleBlockLayout.stoneSize(.medium, column: column)
        let large = PebbleBlockLayout.stoneSize(.large, column: column)
        #expect(small.width < medium.width)
        #expect(medium.width < large.width)
    }

    @Test func largeStoneOnTheMocksBox() {
        let column = PebbleBlockLayout.column(boxWidth: 342)
        #expect(abs(PebbleBlockLayout.stoneSize(.large, column: column).width - 0.55 * column) < 0.001)
    }
}
