import SwiftUI

/// A hollow pressed into the pebble block's pulp: the hollow's colour, the
/// shade along its top and leading inner edges (the light comes from the top
/// leading corner, so the wall facing it is in shadow), the lip along the
/// bottom and trailing ones, 1 pt each, no blur. Drawn as three flat fills
/// clipped to the shape, so nothing is filtered or redrawn at rest.
struct PulpHollow: ViewModifier {
    enum Shape {
        /// A cell's rounded rectangle.
        case cell
        /// The stone's oval.
        case oval
        /// A seal's round.
        case round
    }

    let shape: Shape
    let pulp: PulpPalette

    func body(content: Content) -> some View {
        content.background { PulpRelief(shape: shape, top: pulp.shade, bottom: pulp.lip, face: pulp.hollow) }
    }
}

/// A figure cut into the pulp, lit from above as the mock's debossed figures are:
/// its top wall in shadow, its floor in the groove tone a step lower, and a lit
/// lip under its foot. Three flat copies of the figure, nothing filtered.
/// `draw` paints the figure in one colour.
enum PulpEngraving {
    /// How far the floor sits under the wall, and the lip under the floor.
    private static let floorDrop: CGFloat = 0.9
    private static let lipDrop: CGFloat = 1.6

    static func engrave(in context: GraphicsContext, pulp: PulpPalette,
                        draw: (GraphicsContext, Color) -> Void) {
        var lip = context
        lip.translateBy(x: 0, y: lipDrop)
        draw(lip, pulp.color(pulp.lip))
        draw(context, pulp.color(pulp.wall))
        var floor = context
        floor.translateBy(x: 0, y: floorDrop)
        draw(floor, pulp.color(pulp.groove))
    }
}

/// The block's raised slab: the pulp face with its fibre grain, the lip on the
/// top and leading edges and the shade on the bottom and trailing ones, 1 pt each.
/// A soft static drop shadow falls under it.
struct PulpSlab: View {
    let pulp: PulpPalette

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        PulpRelief(shape: .slab, top: pulp.lip, bottom: pulp.shade, face: pulp.face)
            .overlay { ObjectGrainLayer(kind: .fibre).clipShape(PulpShape(kind: .slab)) }
            .background {
                PulpShape(kind: .slab)
                    .fill(pulp.color(pulp.face))
                    .shadow(color: ObjectMaterials.hex(0x000000).opacity(scheme == .dark
                                ? PebbleBlockLayout.shadowOpacityDark : PebbleBlockLayout.shadowOpacityLight),
                            radius: PebbleBlockLayout.shadowRadius, y: PebbleBlockLayout.shadowY)
            }
    }
}

/// Three fills of one shape: the top leading edge's colour, the bottom
/// trailing edge's colour under it, and the face inset by the edge's width.
private struct PulpRelief: View {
    let shape: PulpShape.Kind
    let top: UInt32
    let bottom: UInt32
    let face: UInt32

    private static let edge: CGFloat = 1

    var body: some View {
        let outline = PulpShape(kind: shape)
        ZStack {
            outline.fill(ObjectMaterials.hex(bottom))
            outline.fill(ObjectMaterials.hex(top)).offset(x: -Self.edge, y: -Self.edge)
            outline.inset(by: Self.edge).fill(ObjectMaterials.hex(face))
        }
        .clipShape(outline)
        .accessibilityHidden(true)
    }
}

/// The block's shapes: the slab and the cells are rounded rectangles (the
/// mock's 16 and 12 pt corners), the stone's hollow an oval, a seal's a circle.
struct PulpShape: InsettableShape {
    enum Kind {
        case slab, cell, oval, round
    }

    let kind: Kind
    var inset: CGFloat = 0

    func path(in rect: CGRect) -> Path {
        let rect = rect.insetBy(dx: inset, dy: inset)
        switch kind {
        case .slab:
            let radius = PebbleBlockLayout.boxRadius - inset
            return RoundedRectangle(cornerRadius: max(radius, 0), style: .continuous).path(in: rect)
        case .cell:
            let radius = PebbleBlockLayout.hollowRadius - inset
            return RoundedRectangle(cornerRadius: max(radius, 0), style: .continuous).path(in: rect)
        case .oval:
            return Ellipse().path(in: rect)
        case .round:
            return Circle().path(in: rect)
        }
    }

    func inset(by amount: CGFloat) -> PulpShape {
        PulpShape(kind: kind, inset: inset + amount)
    }
}

private extension PulpShape.Kind {
    init(_ shape: PulpHollow.Shape) {
        switch shape {
        case .cell: self = .cell
        case .oval: self = .oval
        case .round: self = .round
        }
    }
}

private extension PulpRelief {
    init(shape: PulpHollow.Shape, top: UInt32, bottom: UInt32, face: UInt32) {
        self.init(shape: PulpShape.Kind(shape), top: top, bottom: bottom, face: face)
    }
}

extension View {
    /// Presses this view's frame into the pulp as a hollow of `shape`.
    func pulpHollow(_ shape: PulpHollow.Shape, pulp: PulpPalette) -> some View {
        modifier(PulpHollow(shape: shape, pulp: pulp))
    }
}
