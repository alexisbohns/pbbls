import SwiftUI

/// A wax seal's poured edge: `lobes` radii in `[0.9 r, r]`, one per spoke,
/// from a seeded generator, so each domain keeps its own seal on every device
/// and run. The spokes lean up to `lean` of their spacing off even, from a
/// second stream of the same seed, so the edge pours rather than turns. The
/// outline is a smooth closed curve through the spokes' midpoints, each
/// spoke's tip its control point.
enum WaxSealGeometry {
    static let lobes = 11
    /// The shortest radius, as a share of the longest.
    static let inner: CGFloat = 0.9
    /// How far a spoke may lean off its even angle, as a share of the spacing.
    static let lean = 0.3

    static func radii(seed: UInt64, radius: CGFloat) -> [CGFloat] {
        var random = SplitMix64(seed: seed)
        return (0..<lobes).map { _ in
            radius * (inner + (1 - inner) * CGFloat(random.nextUnit()))
        }
    }

    static func outline(seed: UInt64, in rect: CGRect) -> Path {
        let centre = CGPoint(x: rect.midX, y: rect.midY)
        let radii = radii(seed: seed, radius: min(rect.width, rect.height) / 2)
        var leans = SplitMix64(seed: seed ^ 0xA5A5_A5A5_A5A5_A5A5)
        let spacing = 2 * Double.pi / Double(lobes)
        let tips = radii.enumerated().map { index, radius in
            let lean = (2 * leans.nextUnit() - 1) * lean * spacing
            let angle = spacing * Double(index) + lean - Double.pi / 2
            return CGPoint(x: centre.x + radius * CGFloat(cos(angle)), y: centre.y + radius * CGFloat(sin(angle)))
        }
        func middle(_ first: CGPoint, _ second: CGPoint) -> CGPoint {
            CGPoint(x: (first.x + second.x) / 2, y: (first.y + second.y) / 2)
        }
        var path = Path()
        guard let last = tips.last, let first = tips.first else { return path }
        path.move(to: middle(last, first))
        for (index, tip) in tips.enumerated() {
            path.addQuadCurve(to: middle(tip, tips[(index + 1) % tips.count]), control: tip)
        }
        path.closeSubpath()
        return path
    }
}
