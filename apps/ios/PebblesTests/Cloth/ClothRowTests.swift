import Foundation
import Testing
@testable import Pebbles

@Suite("Where a band's people stand")
struct ClothRowTests {
    /// `packages/cloth/golden/row.json`: what is asked, then what the package answers.
    private struct Band: Decodable {
        let widths: [Double], side: Double, gap: Double, end: Double, viewport: Double
        let width: Double, centres: [Double], scrolls: Bool
        /// Each person's two sides, and where the scroll rests.
        let seen: [[Double]], stops: [Double]
    }

    private static func near(_ one: [Double], _ other: [Double]) -> Bool {
        one.count == other.count && zip(one, other).allSatisfy { abs($0 - $1) < 0.001 }
    }

    @Test("the app places a band, and stops it, as the package does")
    func matchesThePackage() throws {
        let url = ClothGolden.root.appendingPathComponent("packages/cloth/golden/row.json")
        let golden = try JSONDecoder().decode([Band].self, from: Data(contentsOf: url))
        #expect(golden.contains { $0.scrolls } && golden.contains { !$0.scrolls })
        for band in golden {
            let row = ClothRow.of(
                widths: band.widths, side: band.side, gap: band.gap, end: band.end, viewport: band.viewport)
            let stops = ClothBandStops.stops(
                band.seen.map { $0[0]...$0[1] }, width: row.width, screen: band.viewport)
            let asked: Comment = "\(band.widths) on \(band.viewport)"
            #expect(Self.near([row.width], [band.width]), asked)
            #expect(Self.near(row.centres, band.centres), asked)
            #expect(row.scrolls == band.scrolls, asked)
            #expect(Self.near(stops, band.stops), asked)
        }
    }
}
