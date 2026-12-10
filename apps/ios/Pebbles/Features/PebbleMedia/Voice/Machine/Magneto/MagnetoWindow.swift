import SwiftUI

/// The magnéto's smoked-glass window: the tape path to the head, the two
/// wound packs and the two three-spoke reels turning over them. 196 × 150 pt,
/// in window coordinates as a1's markup places them.
struct MagnetoWindow: View {
    /// Pack radii from `MagnetoTape.reels`.
    let supply: CGFloat
    let takeUp: CGFloat
    let angle: Angle

    static let size = CGSize(width: 196, height: 150)
    static let supplyCentre = CGPoint(x: 52, y: 68)
    static let takeUpCentre = CGPoint(x: 144, y: 68)
    private static let reelSize: CGFloat = 88

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .circular)
        ZStack(alignment: .topLeading) {
            glass(shape)
            MagnetoTapePath(supply: supply, takeUp: takeUp)
            pack(supply, at: Self.supplyCentre)
            pack(takeUp, at: Self.takeUpCentre)
            reel(at: Self.supplyCentre)
            reel(at: Self.takeUpCentre)
            head
            screw(at: CGPoint(x: 8, y: 8))
            screw(at: CGPoint(x: Self.size.width - 15, y: 8))
            MagnetoGlare(shape: shape)
        }
        .frame(width: Self.size.width, height: Self.size.height, alignment: .topLeading)
        .clipShape(shape)
        .background {
            // The window is cut into the body: a dark lip above, a lit one below.
            ZStack {
                shape.fill(MagnetoPalette.recessLight).offset(y: 1)
                shape.fill(MagnetoPalette.recessShade).offset(y: -1)
            }
        }
    }

    /// `radial-gradient(120% 90% at 50% 20%, …)`: an ellipse 235 × 135 pt in
    /// radius, drawn as a circle stretched sideways.
    private func glass(_ shape: RoundedRectangle) -> some View {
        let centre = UnitPoint(x: 0.5, y: 0.2)
        let gradient = Gradient(stops: [
            .init(color: MagnetoPalette.glassCentre, location: 0),
            .init(color: MagnetoPalette.glassMiddle, location: 0.7),
            .init(color: MagnetoPalette.glassEdge, location: 1)
        ])
        return ZStack {
            Rectangle()
                .fill(RadialGradient(gradient: gradient, center: centre, startRadius: 0, endRadius: 135))
                .scaleEffect(x: 235.0 / 135.0, y: 1, anchor: centre)
            MagnetoInset(shape: shape, color: MagnetoPalette.glassDepth, y: 4, blur: 8)
            MagnetoInset(shape: shape, color: MagnetoPalette.glassFoot, y: -1)
        }
        .frame(width: Self.size.width, height: Self.size.height)
    }

    private func pack(_ radius: CGFloat, at centre: CGPoint) -> some View {
        MagnetoPack(radius: radius)
            .frame(width: radius * 2, height: radius * 2)
            .position(centre)
            .frame(width: Self.size.width, height: Self.size.height, alignment: .topLeading)
    }

    private func reel(at centre: CGPoint) -> some View {
        MagnetoReel()
            .frame(width: Self.reelSize, height: Self.reelSize)
            .rotationEffect(angle)
            .shadow(color: MagnetoPalette.reelShadow, radius: 1.5, y: 3)
            .position(centre)
            .frame(width: Self.size.width, height: Self.size.height, alignment: .topLeading)
    }

    /// The head at the window's foot, where the tape runs between the rollers.
    private var head: some View {
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: 3, bottomLeadingRadius: 1, bottomTrailingRadius: 1, topTrailingRadius: 3,
            style: .circular
        )
        return ZStack {
            MagnetoCast(shape: shape, color: MagnetoPalette.headShadow, y: 2, blur: 2)
            shape.fill(LinearGradient(colors: [MagnetoPalette.headTop, MagnetoPalette.headBottom],
                                      startPoint: .top, endPoint: .bottom))
            MagnetoInset(shape: shape, color: MagnetoPalette.headGlint, y: 1)
        }
        .frame(width: 22, height: 12)
        .offset(x: 87, y: 131)
    }

    private func screw(at origin: CGPoint) -> some View {
        Circle()
            .fill(RadialGradient(colors: [MagnetoPalette.screwLight, MagnetoPalette.screwDark],
                                 center: UnitPoint(x: 0.35, y: 0.35), startRadius: 0, endRadius: 6.4))
            .overlay { Circle().strokeBorder(MagnetoPalette.screwRing, lineWidth: 0.5) }
            .frame(width: 7, height: 7)
            .offset(x: origin.x, y: origin.y)
    }
}

/// The tape from the supply pack round the two rollers to the take-up pack,
/// leaving each pack where a1 leaves it.
private struct MagnetoTapePath: View {
    let supply: CGFloat
    let takeUp: CGFloat

    var body: some View {
        Canvas { context, _ in
            let s = MagnetoWindow.supplyCentre
            let t = MagnetoWindow.takeUpCentre
            var tape = Path()
            tape.move(to: CGPoint(x: s.x - supply * 0.55, y: s.y + supply * 0.83))
            tape.addLine(to: CGPoint(x: 78, y: 141.5))
            tape.addLine(to: CGPoint(x: 118, y: 141.5))
            tape.addLine(to: CGPoint(x: t.x + takeUp * 0.55, y: t.y + takeUp * 0.83))
            context.stroke(tape, with: .color(MagnetoPalette.tapePath), lineWidth: 2.2)
            for x in [78.0, 118.0] {
                let roller = Path(ellipseIn: CGRect(x: x - 4.5, y: 137 - 4.5, width: 9, height: 9))
                context.fill(roller, with: .color(MagnetoPalette.rollerFace))
                context.stroke(roller, with: .color(MagnetoPalette.rollerRing), lineWidth: 0.6)
            }
        }
        .frame(width: MagnetoWindow.size.width, height: MagnetoWindow.size.height)
    }
}

/// Wound tape: rings of two browns, 2.6 pt a turn, darker toward the edge.
private struct MagnetoPack: View {
    let radius: CGFloat

    var body: some View {
        Canvas { context, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2)
            func disc(_ r: CGFloat) -> Path {
                Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2))
            }
            context.fill(disc(radius), with: .color(MagnetoPalette.tapeDark))
            var r: CGFloat = 0.7
            while r < radius {
                context.stroke(disc(r), with: .color(MagnetoPalette.tapeLight), lineWidth: 1.4)
                r += 2.6
            }
            let depth = Gradient(stops: [
                .init(color: MagnetoPalette.packDepth.opacity(0), location: 0),
                .init(color: MagnetoPalette.packDepth.opacity(0.5), location: 1)
            ])
            context.fill(disc(radius), with: .radialGradient(
                depth, center: c, startRadius: max(radius - 6, 0), endRadius: radius
            ))
            context.stroke(disc(radius + 0.25), with: .color(MagnetoPalette.packEdge), lineWidth: 0.5)
        }
    }
}

/// The glass over everything: two diagonal glare bands, a top sheen and a faint rim.
private struct MagnetoGlare: View {
    let shape: RoundedRectangle

    var body: some View {
        let glare = MagnetoPalette.glare
        // `linear-gradient(112deg, …)` across 196 × 150: a 238 pt line.
        let bands = Gradient(stops: [
            .init(color: glare.opacity(0.13), location: 0),
            .init(color: glare.opacity(0.05), location: 0.34),
            .init(color: glare.opacity(0), location: 0.345),
            .init(color: glare.opacity(0), location: 0.62),
            .init(color: glare.opacity(0.05), location: 0.625),
            .init(color: glare.opacity(0), location: 0.74)
        ])
        return ZStack {
            Rectangle().fill(LinearGradient(gradient: bands,
                                            startPoint: UnitPoint(x: -0.063, y: 0.203),
                                            endPoint: UnitPoint(x: 1.063, y: 0.797)))
            Rectangle().fill(LinearGradient(stops: [
                .init(color: glare.opacity(0.10), location: 0),
                .init(color: glare.opacity(0), location: 0.22)
            ], startPoint: .top, endPoint: .bottom))
            shape.strokeBorder(glare.opacity(0.05), lineWidth: 1)
        }
        .frame(width: MagnetoWindow.size.width, height: MagnetoWindow.size.height)
        .allowsHitTesting(false)
    }
}
