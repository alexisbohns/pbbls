import SwiftUI
import os

/// One life domain's wax seal, as it sits in the pebble block (spec §The
/// pebble block): burnt-sienna wax poured with its own irregular edge, a rim
/// raised by the press, a flat face ringed by the seal's fillet, and the
/// domain's glyph pressed into it, lit softly from the top leading corner.
/// Drawn once per domain and size by `WaxSealImage`, never per frame.
struct WaxSealArt: View {
    let seed: UInt64
    let strokes: [GlyphStroke]?

    private static let sienna = ObjectMaterials.hex(0xA0522D)
    private static let rim = ObjectMaterials.hex(0xB8683F)
    private static let deep = ObjectMaterials.hex(0x7A3B1E)
    private static let sheen = ObjectMaterials.hex(0xF2C8A4)
    private static let cast = ObjectMaterials.hex(0x2E1608)

    /// The rim's width, and the light's offset on the pressed lines.
    private static let rimWidth: CGFloat = 1.5
    private static let press: CGFloat = 0.6
    /// The face's radius, the fillet's and the glyph's side, as shares of the seal.
    private static let face: CGFloat = 0.34
    private static let fillet: CGFloat = 0.29
    private static let glyph: CGFloat = 0.5

    var body: some View {
        Canvas { context, size in
            let side = min(size.width, size.height)
            let wax = CGRect(origin: .zero, size: size).insetBy(dx: 1, dy: 1)
            let outline = WaxSealGeometry.outline(seed: seed, in: wax)
            let lit = CGPoint(x: wax.minX, y: wax.minY)
            let shade = CGPoint(x: wax.maxX, y: wax.maxY)
            let centre = CGPoint(x: size.width / 2, y: size.height / 2)
            func circle(_ radius: CGFloat, offset: CGFloat = 0) -> Path {
                Path(ellipseIn: CGRect(x: centre.x - radius + offset, y: centre.y - radius + offset,
                                       width: 2 * radius, height: 2 * radius))
            }

            // The wax, its cast shadow on the pulp under it, lit from the top leading corner.
            context.drawLayer { layer in
                layer.addFilter(.shadow(color: Self.cast.opacity(0.45), radius: 0.8, x: 0.4, y: 0.7))
                layer.fill(outline, with: .linearGradient(
                    Gradient(colors: [Self.rim, Self.sienna, Self.deep]), startPoint: lit, endPoint: shade))
            }
            // The rim: its lit side lighter, its shadow side deeper.
            context.stroke(outline, with: .linearGradient(
                Gradient(stops: [.init(color: Self.rim, location: 0),
                                 .init(color: Self.sienna.opacity(0), location: 0.5),
                                 .init(color: Self.deep, location: 1)]),
                startPoint: lit, endPoint: shade), lineWidth: Self.rimWidth * 2)
            // A soft sheen on the rim's lit shoulder.
            var shoulder = context
            shoulder.clip(to: outline)
            shoulder.fill(outline, with: .radialGradient(
                Gradient(colors: [Self.sheen.opacity(0.4), Self.sheen.opacity(0)]),
                center: CGPoint(x: wax.minX + 0.3 * side, y: wax.minY + 0.24 * side),
                startRadius: 0, endRadius: 0.32 * side))

            // The flat face, pressed below the rim: its wall shaded on the lit
            // side and catching the light on the far one, soft, not a ring.
            let faceRadius = Self.face * side
            context.fill(circle(faceRadius), with: .color(Self.sienna))
            var wall = context
            wall.addFilter(.blur(radius: 0.5))
            wall.stroke(circle(faceRadius), with: .linearGradient(
                Gradient(colors: [Self.deep.opacity(0.9), Self.sienna.opacity(0), Self.rim.opacity(0.9)]),
                startPoint: lit, endPoint: shade), lineWidth: 1.2)
            // The fillet, one fine line pressed in like the glyph.
            context.stroke(circle(Self.fillet * side, offset: -Self.press / 2), with: .color(Self.rim.opacity(0.7)),
                           lineWidth: 0.4)
            context.stroke(circle(Self.fillet * side, offset: Self.press / 2), with: .color(Self.deep.opacity(0.8)),
                           lineWidth: 0.4)

            guard let strokes, !strokes.isEmpty else { return }
            let glyphSide = Self.glyph * side
            let scale = glyphSide / 200
            let origin = CGPoint(x: centre.x - glyphSide / 2, y: centre.y - glyphSide / 2)
            for (offset, ink) in [(-Self.press, Self.rim), (Self.press, Self.deep)] {
                for stroke in strokes {
                    guard let parsed = SVGPathParser.parse(stroke.d) else { continue }
                    let path = Path(parsed).applying(
                        CGAffineTransform(scaleX: scale, y: scale)
                            .concatenating(CGAffineTransform(translationX: origin.x + offset, y: origin.y + offset)))
                    context.stroke(path, with: .color(ink),
                                   style: StrokeStyle(lineWidth: max(stroke.width * scale, 1), lineCap: .round,
                                                      lineJoin: .round))
                }
            }
        }
    }
}

/// The wax seals as images, rendered once per (domain, glyph, side, scale) and kept,
/// so the block never redraws a seal's lighting. Made in a view's body, never
/// inside a `Canvas` closure. A failed render is remembered as nil and logged
/// once, the `PostmarkNoiseImage` rule.
@MainActor
enum WaxSealImage {
    private struct Key: Hashable {
        let domain: UUID
        /// The glyph is in the key: a seal drawn before the domains load has
        /// none, and must not stand in for the one drawn once they have.
        let strokes: [GlyphStroke]?
        let side: CGFloat
        let scale: CGFloat
    }

    private static var cache: [Key: Image?] = [:]
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "held-card")

    /// How many seals were rendered, for tests.
    static private(set) var renders = 0

    static func image(domain: UUID, strokes: [GlyphStroke]?, side: CGFloat, scale: CGFloat) -> Image? {
        let key = Key(domain: domain, strokes: strokes, side: side, scale: scale)
        if let cached = cache[key] { return cached }
        renders += 1
        let renderer = ImageRenderer(content: WaxSealArt(seed: UInt64(StableHash.seed(domain)), strokes: strokes)
            .frame(width: side, height: side))
        renderer.scale = scale
        guard let cgImage = renderer.cgImage else {
            logger.error("wax seal could not be rendered; the domain shows without its seal")
            cache[key] = .some(nil)
            return nil
        }
        let image = Image(decorative: cgImage, scale: scale)
        cache[key] = image
        return image
    }
}
