import CoreGraphics
import Metal
import Testing
@testable import Pebbles

/// What only a drawn picture can tell of the three stitches: the shader alone counts them.
@Suite("Cloth stitches", .enabled(if: MTLCreateSystemDefaultDevice() != nil))
struct ClothStitchTests {
    private static let density = 3
    private static let centre = 40.0
    private static let middle = 50.0

    /// By day, one mark in the middle of a small cloth.
    private func picture(_ strokes: [GlyphStroke], side: Double, stitch: ClothBand.Stitch) async throws -> ClothPixels {
        let mark = ClothBand.Mark(x: Self.middle, side: side, stitch: stitch, strokes: strokes)
        let band = ClothBand(width: 100, height: 80, centre: Self.centre, ends: false, marks: [mark], names: nil)
        let job = ClothJob(piece: .band(band), names: [], density: Double(Self.density), night: false)
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        return try ClothPixels(try await engine.paint(job))
    }

    /// The thread is clearly blue, shaded or not; a pixel half on the cream cotton is not.
    private func isThread(_ pixel: [Int]) -> Bool { pixel[2] - pixel[0] > 25 }

    /// A line as long as its mark is across, cut in stitches along its middle row.
    @Test("a line in back stitch holds a whole number of stitches, and never ends on a gap",
          arguments: [(6.0, 1), (12.0, 2), (17.0, 3), (26.0, 5)])
    func wholeStitches(length: Double, stitches: Int) async throws {
        let pixels = try await picture(
            [GlyphStroke(d: "M0,100 L200,100", width: 6)], side: length, stitch: .back)
        let row = Int((Self.centre + ClothFlatRules.cottonPad) * Double(Self.density))
        let thread = (0..<pixels.width).map { isThread(pixels[$0, row]) }
        let starts = thread.indices.filter { thread[$0] && !thread[$0 - 1] }
        #expect(starts.count == stitches, "\(length) points: \(starts.count) stitches")
        let left = (Self.middle + ClothFlatRules.cottonPad - length / 2) * Double(Self.density)
        let first = try #require(thread.firstIndex(of: true)), last = try #require(thread.lastIndex(of: true))
        #expect(Double(first) <= left + 1)
        #expect(Double(last) >= left + length * Double(Self.density) - 2)
    }

    @Test("a dot is sewn in all three", arguments: ClothBand.Stitch.allCases)
    func dots(stitch: ClothBand.Stitch) async throws {
        let pixels = try await picture(try ClothGolden.hard("point"), side: 48, stitch: stitch)
        var sewn = 0
        for row in 0..<pixels.height {
            for column in 0..<pixels.width where isThread(pixels[column, row]) { sewn += 1 }
        }
        #expect(sewn >= 20, "\(sewn) pixels of thread")
        // Its middle is thread, not a hole.
        let middle = (Int((Self.middle + 12) * Double(Self.density)), Int((Self.centre + 12) * Double(Self.density)))
        #expect(isThread(pixels[middle.0, middle.1]))
    }
}
