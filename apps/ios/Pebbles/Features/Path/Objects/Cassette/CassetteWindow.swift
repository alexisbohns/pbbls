import SwiftUI

/// The cassette's window (#1751, board i5): the label's cut showing the
/// shell's plastic, its smoked glass (the magnéto's ramp, its depth under the
/// upper lip, a lit foot, two glare bands) and the two reels behind it,
/// still. Drawn inside the object's raster; the reels are one canvas.
struct CassetteWindow: View {
    let width: CGFloat
    /// The drive's ink: the pebble's spot.
    let hub: Color

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        window(u: width / 100)
    }

    private func window(u: CGFloat) -> some View {
        let size = CGSize(width: CassetteLayout.window.width * u, height: CassetteLayout.window.height * u)
        let cut = RoundedRectangle(cornerRadius: CassetteLayout.windowCorner * u, style: .circular)
        let glassShape = RoundedRectangle(cornerRadius: CassetteLayout.glassCorner * u, style: .circular)
        let inset = CassetteLayout.glassInset * u
        let glassSize = CGSize(width: size.width - 2 * inset, height: size.height - 2 * inset)
        return ZStack {
            // The shell's plastic, seen through the label's cut: lit from above, shaded at its upper lip.
            cut.fill(LinearGradient(colors: [CassettePalette.shellBottom, CassettePalette.shellMiddle],
                                    startPoint: .top, endPoint: .bottom))
            cut.strokeBorder(LinearGradient(colors: [CassettePalette.recessShade, CassettePalette.recessLight],
                                            startPoint: .top, endPoint: .bottom), lineWidth: max(0.3 * u, 0.5))
            glass(u: u, size: glassSize, shape: glassShape)
                .frame(width: glassSize.width, height: glassSize.height)
                .clipShape(glassShape)
                .background {
                    ZStack {
                        glassShape.fill(CassettePalette.recessLight).offset(y: 0.25 * u)
                        glassShape.fill(CassettePalette.recessShade).offset(y: -0.25 * u)
                    }
                }
        }
        .frame(width: size.width, height: size.height)
        .colorMultiply(ObjectMaterials.dim(scheme))
    }

    private func glass(u: CGFloat, size: CGSize, shape: RoundedRectangle) -> some View {
        let glare = CassettePalette.glare
        return ZStack {
            Rectangle().fill(EllipticalGradient(stops: [
                .init(color: CassettePalette.glassCentre, location: 0),
                .init(color: CassettePalette.glassMiddle, location: 0.7),
                .init(color: CassettePalette.glassEdge, location: 1)
            ], center: UnitPoint(x: 0.5, y: 0.2), startRadiusFraction: 0, endRadiusFraction: 0.75))
            CassetteReels(u: u, hub: hub)
            CassettePalette.smoke
            // The glass's depth under its upper lip, its lit foot, the two glare bands and a top sheen.
            LinearGradient(stops: [
                .init(color: CassettePalette.glassDepth, location: 0),
                .init(color: CassettePalette.glassDepth.opacity(0), location: 0.3)
            ], startPoint: .top, endPoint: .bottom)
            LinearGradient(stops: [
                .init(color: CassettePalette.glassFoot.opacity(0), location: 0.82),
                .init(color: CassettePalette.glassFoot, location: 1)
            ], startPoint: .top, endPoint: .bottom)
            LinearGradient(stops: [
                .init(color: glare.opacity(0), location: 0.18),
                .init(color: glare.opacity(0.16), location: 0.26),
                .init(color: glare.opacity(0), location: 0.36),
                .init(color: glare.opacity(0), location: 0.62),
                .init(color: glare.opacity(0.09), location: 0.66),
                .init(color: glare.opacity(0), location: 0.72)
            ], startPoint: UnitPoint(x: 0, y: 0.3), endPoint: UnitPoint(x: 1, y: 0.7))
            shape.strokeBorder(glare.opacity(0.06), lineWidth: max(0.15 * u, 0.4))
        }
    }
}

/// The two reels behind the glass, still: the wound tape (more on the supply
/// side), a cream hub and the drive in the pebble's colour with its six
/// teeth. One canvas, in the glass's own frame; nothing turns.
private struct CassetteReels: View {
    let u: CGFloat
    let hub: Color

    var body: some View {
        Canvas { context, size in
            let centre = CGPoint(x: size.width / 2, y: size.height / 2)
            let offset = CassetteLayout.reelOffset * u
            draw(in: &context, at: CGPoint(x: centre.x - offset, y: centre.y),
                 pack: CassetteLayout.supplyPack / 2 * u)
            draw(in: &context, at: CGPoint(x: centre.x + offset, y: centre.y),
                 pack: CassetteLayout.takeUpPack / 2 * u)
        }
        .allowsHitTesting(false)
    }

    private func disc(_ centre: CGPoint, _ radius: CGFloat) -> Path {
        Path(ellipseIn: CGRect(x: centre.x - radius, y: centre.y - radius, width: radius * 2, height: radius * 2))
    }

    private func draw(in context: inout GraphicsContext, at c: CGPoint, pack: CGFloat) {
        // The wound tape: a brown pack, a few faint turns, darker at its edge.
        let tape = Gradient(stops: [
            .init(color: CassettePalette.tapeLight, location: 0.3),
            .init(color: CassettePalette.tapeMiddle, location: 0.95),
            .init(color: CassettePalette.tapeEdge, location: 1)
        ])
        context.fill(disc(c, pack), with: .radialGradient(tape, center: c, startRadius: 0, endRadius: pack))
        var turn = CassetteLayout.hub / 2 * u + 0.9 * u
        while turn < pack - 0.4 * u {
            context.stroke(disc(c, turn), with: .color(CassettePalette.tapeRing), lineWidth: max(0.12 * u, 0.3))
            turn += 1.1 * u
        }
        context.stroke(disc(c, pack), with: .color(CassettePalette.tapeEdge), lineWidth: max(0.2 * u, 0.4))
        // The hub: cream, a shade under it, a ring.
        let radius = CassetteLayout.hub / 2 * u
        context.fill(disc(CGPoint(x: c.x, y: c.y + 0.35 * u), radius), with: .color(CassettePalette.hubShade))
        context.fill(disc(c, radius), with: .radialGradient(
            Gradient(colors: [CassettePalette.hubLight, CassettePalette.hubDark]),
            center: CGPoint(x: c.x - 0.25 * radius, y: c.y - 0.3 * radius), startRadius: 0, endRadius: radius * 1.3))
        context.stroke(disc(c, radius), with: .color(CassettePalette.hubRing), lineWidth: max(0.15 * u, 0.3))
        // The drive, in the pebble's colour, and its six teeth.
        let drive = CassetteLayout.hubCentre / 2 * u
        context.fill(disc(c, drive), with: .color(hub))
        context.stroke(disc(c, drive), with: .color(CassettePalette.hubShade), lineWidth: max(0.15 * u, 0.3))
        let tooth = Path(roundedRect: CGRect(x: -0.42 * u, y: -drive * 0.97, width: 0.84 * u, height: drive * 0.42),
                         cornerRadius: 0.2 * u)
        for index in 0..<6 {
            let turn = CGAffineTransform(rotationAngle: CGFloat(index) * .pi / 3)
                .concatenating(CGAffineTransform(translationX: c.x, y: c.y))
            context.fill(tooth.applying(turn), with: .color(CassettePalette.hubTooth))
        }
        var glint = Path()
        glint.addRelativeArc(center: c, radius: radius * 0.86, startAngle: .degrees(-150), delta: .degrees(70))
        context.stroke(glint, with: .color(CassettePalette.hubGlint),
                       style: StrokeStyle(lineWidth: max(0.25 * u, 0.4), lineCap: .round))
    }
}
