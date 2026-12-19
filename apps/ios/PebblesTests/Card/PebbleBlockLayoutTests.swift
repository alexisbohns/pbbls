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
    func stoneFitsItsOval(size: ValenceSizeGroup) {
        for available in [320.0, 393, 440] as [CGFloat] {
            let column = PebbleBlockLayout.column(boxWidth: PebbleBlockLayout.boxWidth(available: available))
            let stone = PebbleBlockLayout.stoneSize(size, column: column)
            let oval = PebbleBlockLayout.oval(column: column)
            #expect(stone.width <= oval.width)
            #expect(stone.height <= oval.height + 0.001)
        }
    }

    @Test func ovalIsWiderThanTallAndFitsItsCell() {
        let column = PebbleBlockLayout.column(boxWidth: 342)
        let oval = PebbleBlockLayout.oval(column: column)
        #expect(abs(oval.width - 0.92 * column) < 0.001)
        #expect(abs(oval.height - 0.84 * oval.width) < 0.001)
        #expect(oval.width < column)
        #expect(oval.height <= PebbleBlockLayout.stoneCellHeight - 2 * PebbleBlockLayout.cellPadding)
    }

    @Test func mockMetrics() {
        #expect(PebbleBlockLayout.hollowRadius == 12)
        #expect(PebbleBlockLayout.boxRadius == 16)
        #expect(PebbleBlockLayout.bandHeight == 64)
    }

    @Test func sizesKeepTheirOrder() {
        let column = PebbleBlockLayout.column(boxWidth: PebbleBlockLayout.boxWidth(available: 393))
        let small = PebbleBlockLayout.stoneSize(.small, column: column)
        let medium = PebbleBlockLayout.stoneSize(.medium, column: column)
        let large = PebbleBlockLayout.stoneSize(.large, column: column)
        #expect(small.height < medium.height)
        #expect(medium.height < large.height)
    }

    /// On the mock's box the oval binds before the column share: the large stone fills its rest height.
    @Test func largeStoneOnTheMocksBox() {
        let column = PebbleBlockLayout.column(boxWidth: 342)
        let stone = PebbleBlockLayout.stoneSize(.large, column: column)
        #expect(stone.width <= PebbleBlockLayout.largeStoneShare * column)
        let rest = PebbleBlockLayout.stoneInOval * PebbleBlockLayout.oval(column: column).height
        #expect(abs(stone.height - rest) < 0.001)
    }
}
