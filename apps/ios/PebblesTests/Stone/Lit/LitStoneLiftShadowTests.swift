import CoreGraphics
import Foundation
import SwiftUI
import Testing
@testable import Pebbles

/// The lift shadow (#1691): a second, far shadow that grows as the stone lifts.
/// Read as pixels, like `LitStonePainterTests`.
@MainActor
@Suite("Lit stone lift shadow")
struct LitStoneLiftShadowTests {

    // MARK: - Fixtures

    private static func hex(_ value: UInt32, alpha: Double = 1) -> Color {
        Color(.sRGB,
              red: Double((value >> 16) & 0xFF) / 255,
              green: Double((value >> 8) & 0xFF) / 255,
              blue: Double(value & 0xFF) / 255,
              opacity: alpha)
    }

    /// Android's `river`-style palette, as `LitStonePainterTests`' pride.
    private static let pride = StonePalette(
        primary: hex(0x7B5E99), secondary: hex(0xAE91CC), light: hex(0xF2EFF5),
        surface: hex(0x7B5E99, alpha: 0.1), dark: hex(0x2A2138), shaded: hex(0x4A3A5C)
    )

    private static func spec(flat: Bool = false) -> LitStoneSpec {
        LitStoneSpec(size: .medium, polarity: .neutral, palette: pride, glyph: nil,
                     seed: 0x5EED, night: false, flat: flat)
    }

    private static func box(width: CGFloat) -> CGSize {
        let outline = LitStoneGeometry.outlineBox(.medium)
        return CGSize(width: width, height: width * outline.height / outline.width)
    }

    private static let scale: CGFloat = 3
    /// Room for any shadow the tests paint, on every side, in points.
    private static let margin: CGFloat = 120

    private struct Pixels {
        let bytes: [UInt8]
        let width: Int
        let height: Int
        let originX: Int
        let originY: Int

        func alpha(_ x: Int, _ y: Int) -> Int { Int(bytes[(y * width + x) * 4 + 3]) }

        /// How many pixels carry any alpha.
        var inked: Int { stride(from: 3, to: bytes.count, by: 4).reduce(0) { $0 + (bytes[$1] > 0 ? 1 : 0) } }
    }

    /// Whatever `draw` paints, in a canvas of the box plus `margin` on every side, read as RGBA.
    private static func render(box: CGSize, draw: @escaping (inout GraphicsContext) -> Void) throws -> Pixels {
        let canvas = CGSize(width: box.width + 2 * margin, height: box.height + 2 * margin)
        let view = Canvas { context, _ in
            var context = context
            context.translateBy(x: margin, y: margin)
            draw(&context)
        }
        .frame(width: canvas.width, height: canvas.height)
        let renderer = ImageRenderer(content: view)
        renderer.scale = scale
        let image = try #require(renderer.cgImage)
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let drew = bytes.withUnsafeMutableBytes { buffer -> Bool in
            guard let bitmap = CGContext(
                data: buffer.baseAddress, width: image.width, height: image.height,
                bitsPerComponent: 8, bytesPerRow: image.width * 4,
                space: CGColorSpace(name: CGColorSpace.sRGB)!,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return false }
            bitmap.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
            return true
        }
        #expect(drew)
        return Pixels(bytes: bytes, width: image.width, height: image.height,
                      originX: Int(margin * scale), originY: Int(margin * scale))
    }

    // MARK: - The lift shadow

    private static func lifted(_ spec: LitStoneSpec, box: CGSize, lift: Double) throws -> Pixels {
        try render(box: box) {
            LitStonePainter.paintLiftShadow(spec, in: &$0, box: box, lift: lift)
        }
    }

    @Test("the lift shadow paints nothing at rest, and below and right of the body when lifted")
    func liftShadow() throws {
        let box = Self.box(width: 158)
        let rest = try Self.lifted(Self.spec(), box: box, lift: 0)
        #expect(rest.inked == 0)

        let up = try Self.lifted(Self.spec(), box: box, lift: 1)
        #expect(up.inked > 0)
        // Past the box's right edge and past its bottom edge: where the shadow falls.
        let rightEdge = up.originX + Int((box.width * Self.scale).rounded())
        let bottomEdge = up.originY + Int((box.height * Self.scale).rounded())
        var right = 0, below = 0
        for y in 0..<up.height {
            for x in 0..<up.width {
                guard up.alpha(x, y) > 0 else { continue }
                if x >= rightEdge { right += 1 }
                if y >= bottomEdge { below += 1 }
            }
        }
        #expect(right > 0, "nothing right of the box")
        #expect(below > 0, "nothing below the box")
    }

    @Test("the lift shadow deepens with the lift, and a flat stone casts none")
    func liftShadowGrows() throws {
        let box = Self.box(width: 158)
        func total(_ pixels: Pixels) -> Int { stride(from: 3, to: pixels.bytes.count, by: 4).reduce(0) { $0 + Int(pixels.bytes[$1]) } }
        let half = try Self.lifted(Self.spec(), box: box, lift: 0.5)
        let whole = try Self.lifted(Self.spec(), box: box, lift: 1)
        #expect(total(half) > 0)
        #expect(total(whole) > total(half))
        let flat = try Self.lifted(Self.spec(flat: true), box: box, lift: 1)
        #expect(flat.inked == 0)
    }

    @Test("the lift shadow fits the margin the view gives it")
    func liftShadowFitsItsMargin() throws {
        let box = Self.box(width: 158)
        let margin = LitStonePainter.liftShadowMargin(size: .medium, box: box)
        let up = try Self.lifted(Self.spec(), box: box, lift: 1)
        // Alpha at lift 1 has faded out at the edge of the margin, on every side.
        let left = up.originX - Int(ceil(margin.leading) * Self.scale)
        let top = up.originY - Int(ceil(margin.top) * Self.scale)
        let right = up.originX + Int((box.width * Self.scale).rounded()) + Int(ceil(margin.trailing) * Self.scale)
        let bottom = up.originY + Int((box.height * Self.scale).rounded()) + Int(ceil(margin.bottom) * Self.scale)
        var past = 0
        for y in 0..<up.height {
            for x in 0..<up.width where (x < left || x >= right || y < top || y >= bottom) {
                past = max(past, up.alpha(x, y))
            }
        }
        #expect(past <= 1, "alpha \(past) past the margin")
    }
}
