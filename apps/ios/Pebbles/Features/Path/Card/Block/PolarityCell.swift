import SwiftUI

/// The block's polarity cell: its label and value, and on the trailing side
/// the three polarity curves stacked, positive on top. At accessibility sizes
/// the curves stand under the words, so no word breaks for their room.
struct PolarityCell: View {
    let content: PebbleBlockContent
    let ink: Color
    let pulp: PulpPalette

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if typeSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 8) {
                BlockCellText(cell: .polarity, content: content, valueInk: pulp.color(pulp.ink), pulp: pulp)
                PolarityCurves(chosen: content.polarity, ink: ink, pulp: pulp)
                    .accessibilityHidden(true)
            }
            .blockCell(.polarity, content, pulp: pulp)
        } else {
            beside
        }
    }

    private var beside: some View {
        // The curves stand beside the words but out of the layout: their stack (45 pt) is a
        // point taller than the band's room, so they centre on the cell instead of growing it.
        HStack(alignment: .top, spacing: 8) {
            BlockCellText(cell: .polarity, content: content, valueInk: pulp.color(pulp.ink), pulp: pulp)
            Spacer(minLength: PebbleBlockLayout.curve.width)
        }
        .blockCell(.polarity, content, pulp: pulp)
        .overlay(alignment: .trailing) {
            PolarityCurves(chosen: content.polarity, ink: ink, pulp: pulp)
                .padding(.trailing, PebbleBlockLayout.cellPadding)
                .accessibilityHidden(true)
        }
    }
}

/// The three polarity curves, `curvePitch` apart, top to bottom: a smooth bell
/// (positive), a flat line with a centre dot (neutral), a sharp V (negative).
/// The chosen curve is in the emotion's ink; the others are blind, pressed
/// into the pulp: a shade stroke 0.5 pt down and along, under a lip stroke.
struct PolarityCurves: View {
    let chosen: ValencePolarity?
    let ink: Color
    let pulp: PulpPalette

    private static let lineWidth: CGFloat = 1.6
    private static let press: CGFloat = 0.5
    private static let dot: CGFloat = 2.2

    private static var size: CGSize {
        let curve = PebbleBlockLayout.curve
        let count = CGFloat(BlockFigures.polarityStack.count)
        return CGSize(width: curve.width, height: (count - 1) * PebbleBlockLayout.curvePitch + curve.height)
    }

    var body: some View {
        Canvas { context, _ in
            for (index, polarity) in BlockFigures.polarityStack.enumerated() {
                let box = CGRect(origin: CGPoint(x: 0, y: CGFloat(index) * PebbleBlockLayout.curvePitch),
                                 size: PebbleBlockLayout.curve)
                let (line, dot) = Self.curve(polarity, in: box)
                if BlockFigures.inks(polarity, chosen: chosen) {
                    draw(line, dot: dot, color: ink, in: context)
                } else {
                    var shade = context
                    shade.translateBy(x: Self.press, y: Self.press)
                    draw(line, dot: dot, color: pulp.color(pulp.shade), in: shade)
                    draw(line, dot: dot, color: pulp.color(pulp.lip), in: context)
                }
            }
        }
        .frame(width: Self.size.width, height: Self.size.height)
    }

    private func draw(_ line: Path, dot: Path?, color: Color, in context: GraphicsContext) {
        context.stroke(line, with: .color(color),
                       style: StrokeStyle(lineWidth: Self.lineWidth, lineCap: .round, lineJoin: .round))
        if let dot { context.fill(dot, with: .color(color)) }
    }

    /// The curve's line, and the neutral's dot.
    private static func curve(_ polarity: ValencePolarity, in box: CGRect) -> (Path, Path?) {
        let inset = lineWidth
        let left = box.minX + inset / 2
        let right = box.maxX - inset / 2
        let width = right - left
        let top = box.minY + inset
        let bottom = box.maxY - inset
        var path = Path()
        switch polarity {
        case .highlight:
            // A smooth bell on a flat foot.
            let foot = bottom - 0.15 * (bottom - top)
            path.move(to: CGPoint(x: left, y: foot))
            path.addLine(to: CGPoint(x: left + 0.12 * width, y: foot))
            path.addCurve(to: CGPoint(x: box.midX, y: top),
                          control1: CGPoint(x: left + 0.3 * width, y: foot),
                          control2: CGPoint(x: left + 0.34 * width, y: top))
            path.addCurve(to: CGPoint(x: right - 0.12 * width, y: foot),
                          control1: CGPoint(x: right - 0.34 * width, y: top),
                          control2: CGPoint(x: right - 0.3 * width, y: foot))
            path.addLine(to: CGPoint(x: right, y: foot))
            return (path, nil)
        case .neutral:
            path.move(to: CGPoint(x: left, y: box.midY))
            path.addLine(to: CGPoint(x: right, y: box.midY))
            let dot = Path(ellipseIn: CGRect(x: box.midX - Self.dot, y: box.midY - Self.dot,
                                             width: 2 * Self.dot, height: 2 * Self.dot))
            return (path, dot)
        case .lowlight:
            // A flat line that drops to a sharp V.
            let shoulder = top + 0.15 * (bottom - top)
            path.move(to: CGPoint(x: left, y: shoulder))
            path.addLine(to: CGPoint(x: box.midX - 0.17 * width, y: shoulder))
            path.addLine(to: CGPoint(x: box.midX, y: bottom))
            path.addLine(to: CGPoint(x: box.midX + 0.17 * width, y: shoulder))
            path.addLine(to: CGPoint(x: right, y: shoulder))
            return (path, nil)
        }
    }
}

#if DEBUG
#Preview("Light") {
    PebbleBlockPreview.page(.light, PolarityCell(
        content: PebbleBlockPreview.content, ink: PebbleBlockPreview.ink(.light),
        pulp: .light).frame(width: 160, height: 64))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, PolarityCell(
        content: PebbleBlockPreview.content, ink: PebbleBlockPreview.ink(.dark),
        pulp: .dark).frame(width: 160, height: 64))
}
#endif
