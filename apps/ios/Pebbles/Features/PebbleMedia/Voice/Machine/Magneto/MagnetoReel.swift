import SwiftUI

/// One reel of the magnéto, a1's `#a1-reel` symbol: a cream flange with three
/// rounded windows onto the tape, a bevelled lip round each window, and a
/// berry hub with three drive tabs. Drawn in the symbol's own units (a 92-unit
/// box centred on the spindle) scaled to the frame.
struct MagnetoReel: View {
    private static let box: CGFloat = 92
    private static let thirds: [Double] = [0, 120, 240]

    var body: some View {
        Canvas { context, size in
            context.translateBy(x: size.width / 2, y: size.height / 2)
            context.scaleBy(x: size.width / Self.box, y: size.height / Self.box)
            drawFlange(in: &context)
            drawHub(in: &context)
        }
    }

    // MARK: - Flange

    /// One spoke window: a ring sector 48° wide between radii 22 and 35.
    private static let window: Path = {
        var path = Path()
        path.move(to: point(radius: 35, degrees: -114))
        path.addRelativeArc(center: .zero, radius: 35, startAngle: .degrees(-114), delta: .degrees(48))
        path.addLine(to: point(radius: 22, degrees: -66))
        path.addRelativeArc(center: .zero, radius: 22, startAngle: .degrees(-66), delta: .degrees(-48))
        path.closeSubpath()
        return path
    }()

    private static let windows: Path = {
        var path = Path()
        for degrees in thirds {
            path.addPath(window, transform: CGAffineTransform(rotationAngle: degrees * .pi / 180))
        }
        return path
    }()

    /// The flange with its windows cut out, grown by a round 4-unit margin, and
    /// the spindle hole.
    private static let flange: Path = {
        let cuts = windows.union(windows.strokedPath(StrokeStyle(lineWidth: 8, lineJoin: .round)))
        return circle(44).subtracting(cuts).subtracting(circle(4))
    }()

    private func drawFlange(in context: inout GraphicsContext) {
        var flange = context
        flange.clip(to: Self.flange)
        let face = Gradient(stops: [
            .init(color: MagnetoPalette.reelLight, location: 0),
            .init(color: MagnetoPalette.reelMiddle, location: 0.6),
            .init(color: MagnetoPalette.reelEdge, location: 1)
        ])
        flange.fill(Self.circle(44), with: .radialGradient(
            face, center: CGPoint(x: -8.8, y: -15.84), startRadius: 0, endRadius: 66
        ))
        flange.stroke(Self.circle(42.6), with: .color(MagnetoPalette.reelRim), lineWidth: 1.2)
        flange.stroke(Self.circle(44), with: .color(MagnetoPalette.reelOutline), lineWidth: 1)
        flange.stroke(Self.windows, with: .color(MagnetoPalette.reelLip),
                      style: StrokeStyle(lineWidth: 9.6, lineJoin: .round))
    }

    // MARK: - Hub

    private func drawHub(in context: inout GraphicsContext) {
        let hub = Gradient(colors: [MagnetoPalette.hubLight, MagnetoPalette.hubDark])
        context.fill(Self.circle(12.5), with: .radialGradient(
            hub, center: CGPoint(x: -2.5, y: -3.75), startRadius: 0, endRadius: 17.5
        ))
        context.stroke(Self.circle(12.5), with: .color(MagnetoPalette.hubRing), lineWidth: 0.8)
        context.fill(Self.circle(8), with: .color(MagnetoPalette.hubWell))
        let tab = Path(roundedRect: CGRect(x: -1.6, y: -8.4, width: 3.2, height: 3.6), cornerRadius: 0.6)
        for degrees in Self.thirds {
            context.fill(tab.applying(CGAffineTransform(rotationAngle: degrees * .pi / 180)),
                         with: .color(MagnetoPalette.hubTab))
        }
        context.fill(Self.circle(2.6), with: .color(MagnetoPalette.spindle))
        context.stroke(Self.circle(2.6), with: .color(MagnetoPalette.spindleRing), lineWidth: 0.6)
        var glint = Path()
        glint.addRelativeArc(center: .zero, radius: 12, startAngle: .degrees(-149), delta: .degrees(78))
        context.stroke(glint, with: .color(MagnetoPalette.hubGlint),
                       style: StrokeStyle(lineWidth: 1.2, lineCap: .round))
    }

    // MARK: - Geometry

    private static func circle(_ radius: CGFloat) -> Path {
        Path(ellipseIn: CGRect(x: -radius, y: -radius, width: radius * 2, height: radius * 2))
    }

    private static func point(radius: CGFloat, degrees: Double) -> CGPoint {
        let radians = CGFloat(degrees) * .pi / 180
        return CGPoint(x: radius * cos(radians), y: radius * sin(radians))
    }
}
