import SwiftUI

/// The cassette's moulded body (#1751, board i5), drawn under the label: the
/// shell in the magnéto's cream plastic (its ramp, the shared plastic grain,
/// a lit top and leading side, a shaded foot and trailing side, the moulded
/// step round it, the two-step edge under it and its cast shadow), the four
/// corner screws, and the foot's raised trapezoid with its capstan and guide
/// holes, the head slot and the fifth screw. Pinned left to right by
/// `CassetteObject`; drawn inside its raster. Measures in `CassetteLayout`.
struct CassetteBody: View {
    let width: CGFloat

    @Environment(\.colorScheme) private var scheme

    /// The magnéto's long fall under the shell. The two-step edge's contact
    /// (a material with its own shade, 0.9u down, falling 1.4u more, blurred
    /// 0.45u) stays inside the fall's reach, so the room is the fall's.
    static let shadows = [ObjectShadowLayer(opacity: 1, radius: 3.5, y: 4.7, inset: 3)]

    var body: some View {
        let u = width / 100
        let height = width / CassetteLayout.aspect
        ZStack(alignment: .topLeading) {
            shell(u: u)
            foot(u: u, height: height)
            screws(u: u, height: height)
        }
        .frame(width: width, height: height, alignment: .topLeading)
    }

    // MARK: - The shell

    private func shell(u: CGFloat) -> some View {
        let shape = CassetteShell()
        let rim = RoundedRectangle(cornerRadius: CassetteLayout.rimCorner * u, style: .circular)
        let line = max(0.22 * u, 0.4)
        return ZStack {
            // The moulded body, lit from above: the magnéto's ramp and its glints.
            shape.fill(LinearGradient(stops: [
                .init(color: CassettePalette.shellTop, location: 0),
                .init(color: CassettePalette.shellMiddle, location: 0.46),
                .init(color: CassettePalette.shellBottom, location: 1)
            ], startPoint: .top, endPoint: .bottom))
            ObjectGrainLayer(kind: .plastic)
            // The shell rounds away below and at the trailing side; the leading side and the top catch the light.
            LinearGradient(stops: [
                .init(color: CassettePalette.shade.opacity(0), location: 0.5),
                .init(color: CassettePalette.shade.opacity(0.6), location: 0.8),
                .init(color: CassettePalette.shadeDeep, location: 1)
            ], startPoint: .top, endPoint: .bottom)
            LinearGradient(stops: [
                .init(color: CassettePalette.sideGlint, location: 0),
                .init(color: CassettePalette.sideGlint.opacity(0), location: 0.05),
                .init(color: CassettePalette.shade.opacity(0), location: 0.95),
                .init(color: CassettePalette.shade.opacity(0.5), location: 1)
            ], startPoint: .leading, endPoint: .trailing)
            shape.strokeBorder(LinearGradient(stops: [
                .init(color: CassettePalette.glint, location: 0),
                .init(color: CassettePalette.glint.opacity(0), location: 0.12),
                .init(color: CassettePalette.shade.opacity(0), location: 0.85),
                .init(color: CassettePalette.shadeRim, location: 1)
            ], startPoint: .top, endPoint: .bottom), lineWidth: max(0.45 * u, 0.6))
            // The moulded step round the shell: its upper lip in shade, its lower lip lit.
            rim.strokeBorder(CassettePalette.recessShade, lineWidth: line)
                .padding(CassetteLayout.rimInset * u)
                .offset(y: -0.12 * u)
            rim.strokeBorder(CassettePalette.recessLight.opacity(0.8), lineWidth: line)
                .padding(CassetteLayout.rimInset * u)
                .offset(y: 0.12 * u)
        }
        .clipShape(shape)
        .background {
            // The two-step edge under the body, the contact and the long fall (the magnéto's).
            ZStack {
                objectCastShadows(shape, fill: CassettePalette.shellBottom, layers: Self.shadows, u: u,
                                  scheme: scheme)
                shape.fill(CassettePalette.edgeFar)
                    .shadow(color: CassettePalette.contact, radius: 0.45 * u, y: 1.4 * u)
                    .offset(y: 0.9 * u)
                shape.fill(CassettePalette.edgeNear).offset(y: 0.3 * u)
            }
        }
        .colorMultiply(ObjectMaterials.dim(scheme))
        .frame(width: width, height: width / CassetteLayout.aspect)
    }

    private func screws(u: CGFloat, height: CGFloat) -> some View {
        let inset = CassetteLayout.screwInset * u
        let corners = [CGPoint(x: inset, y: inset), CGPoint(x: width - inset, y: inset),
                       CGPoint(x: inset, y: height - inset), CGPoint(x: width - inset, y: height - inset)]
        return ZStack(alignment: .topLeading) {
            ForEach(corners.indices, id: \.self) { index in
                Self.screw(u: u).position(corners[index])
            }
        }
        .frame(width: width, height: height, alignment: .topLeading)
        .colorMultiply(ObjectMaterials.dim(scheme))
    }

    /// A cross-slotted screw sunk in its moulded seat.
    static func screw(u: CGFloat) -> some View {
        let side = CassetteLayout.screw * u
        let slot = max(0.28 * u, 0.4)
        return ZStack {
            Circle().fill(CassettePalette.recessLight).offset(y: 0.15 * u)
            Circle().fill(CassettePalette.recessShade).offset(y: -0.15 * u)
            Circle().fill(RadialGradient(colors: [CassettePalette.screwLight, CassettePalette.screwDark],
                                         center: UnitPoint(x: 0.35, y: 0.3), startRadius: 0, endRadius: side * 0.7))
            Circle().strokeBorder(CassettePalette.screwRing, lineWidth: max(0.12 * u, 0.3))
            Rectangle().fill(CassettePalette.screwSlot).frame(width: side * 0.62, height: slot)
            Rectangle().fill(CassettePalette.screwSlot).frame(width: slot, height: side * 0.62)
        }
        .frame(width: side, height: side)
    }

    // MARK: - The foot

    private func foot(u: CGFloat, height: CGFloat) -> some View {
        let shape = CassetteFoot()
        let line = max(0.2 * u, 0.4)
        let bottom = height
        let centre = width / 2
        func hole(_ side: CGFloat) -> some View {
            ZStack {
                Circle().fill(CassettePalette.recessLight.opacity(0.7)).offset(y: 0.18 * u)
                Circle().fill(CassettePalette.hole)
            }
            .frame(width: side * u, height: side * u)
        }
        return ZStack(alignment: .topLeading) {
            // A raised panel: its top lit, its slanted sides falling into shade.
            shape.fill(CassettePalette.recessShade).offset(y: -0.2 * u)
            shape.fill(LinearGradient(colors: [CassettePalette.footTop, CassettePalette.footBottom],
                                      startPoint: .top, endPoint: .bottom))
            ObjectGrainLayer(kind: .plastic).clipShape(shape)
            shape.stroke(CassettePalette.footEdge, lineWidth: line)
            Path { path in
                let top = bottom - CassetteLayout.footHeight * u
                path.move(to: CGPoint(x: centre - (CassetteLayout.footTop / 2 - 0.4) * u, y: top + 0.25 * u))
                path.addLine(to: CGPoint(x: centre + (CassetteLayout.footTop / 2 - 0.4) * u, y: top + 0.25 * u))
            }
            .stroke(CassettePalette.recessLight, lineWidth: line)
            ForEach([-1.0, 1.0], id: \.self) { side in
                hole(CassetteLayout.capstan)
                    .position(x: centre + side * CassetteLayout.capstanX * u, y: bottom - CassetteLayout.capstanUp * u)
                hole(CassetteLayout.guideHole)
                    .position(x: centre + side * CassetteLayout.guideX * u, y: bottom - CassetteLayout.guideUp * u)
            }
            ZStack {
                RoundedRectangle(cornerRadius: 0.6 * u).fill(CassettePalette.recessLight.opacity(0.7))
                    .offset(y: 0.18 * u)
                RoundedRectangle(cornerRadius: 0.6 * u).fill(CassettePalette.hole)
            }
            .frame(width: CassetteLayout.headSlot.width * u, height: CassetteLayout.headSlot.height * u)
            .position(x: centre, y: bottom - CassetteLayout.headSlotUp * u)
            Self.screw(u: u).position(x: centre, y: bottom - CassetteLayout.footScrewUp * u)
        }
        .frame(width: width, height: height, alignment: .topLeading)
        .colorMultiply(ObjectMaterials.dim(scheme))
    }
}
