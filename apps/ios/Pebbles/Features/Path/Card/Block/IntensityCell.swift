import SwiftUI

/// The block's intensity cell: its label and value, and on the trailing side,
/// at the cell's foot, the three figures on their ground line: a flat pebble
/// (a day), a menhir (a week), a dolmen (a month). At accessibility sizes the
/// figures stand under the words, so no word breaks for their room.
struct IntensityCell: View {
    let content: PebbleBlockContent
    let ink: Color
    let pulp: PulpPalette

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if typeSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 8) {
                BlockCellText(cell: .intensity, content: content, valueInk: pulp.color(pulp.ink), pulp: pulp)
                IntensityFigures(chosen: content.intensity, ink: ink, pulp: pulp)
                    .accessibilityHidden(true)
            }
            .blockCell(.intensity, content, pulp: pulp)
        } else {
            beside
        }
    }

    private var beside: some View {
        HStack(alignment: .top, spacing: 8) {
            BlockCellText(cell: .intensity, content: content, valueInk: pulp.color(pulp.ink), pulp: pulp)
            Spacer(minLength: 0)
            IntensityFigures(chosen: content.intensity, ink: ink, pulp: pulp)
                .frame(maxHeight: .infinity, alignment: .bottom)
                .accessibilityHidden(true)
        }
        .blockCell(.intensity, content, pulp: pulp)
    }
}

/// The intensity figures, built from the Path rail's stones (`FlatStone`, as
/// `CairnMark` and `DolmenMark` draw them), standing on a 1 pt pressed ground
/// line, `figureGap` apart. The chosen figure is in the emotion's ink; the
/// others are blind, pressed into the pulp: a shade fill 0.5 pt down and along,
/// under a lip fill.
struct IntensityFigures: View {
    let chosen: ValenceSizeGroup?
    let ink: Color
    let pulp: PulpPalette

    private static let pebble = CGSize(width: 16, height: 7)
    private static let menhir = CGSize(width: 8, height: 19)
    private static let ground: CGFloat = 1
    private static let press: CGFloat = 0.5

    /// `DolmenMark`'s stones, in its own points: two uprights stood on end, a capstone sunk onto them.
    private enum Dolmen {
        static let uprightLength: CGFloat = 20
        static let uprightThickness: CGFloat = 11
        static let uprightSpread: CGFloat = 13
        static let cap = CGSize(width: 29, height: 10)
        static let capSink: CGFloat = 3
        static let natural = CGSize(width: max(cap.width, uprightSpread + uprightThickness),
                                    height: uprightLength + cap.height - capSink)
    }

    private static var widths: [CGFloat] {
        [pebble.width, menhir.width, PebbleBlockLayout.figureBox.width]
    }

    private static var size: CGSize {
        let width = widths.reduce(0, +) + CGFloat(widths.count - 1) * PebbleBlockLayout.figureGap
        return CGSize(width: width, height: PebbleBlockLayout.figureBox.height + 2 * ground)
    }

    var body: some View {
        Canvas { context, size in
            guard let stone = FlatStone.medium else { return }
            let groundY = size.height - 2 * Self.ground
            // The ground, pressed: its shaded wall, then its lit edge under it.
            context.fill(Path(CGRect(x: 0, y: groundY, width: size.width, height: Self.ground)),
                         with: .color(pulp.color(pulp.shade)))
            context.fill(Path(CGRect(x: 0, y: groundY + Self.ground, width: size.width, height: Self.ground)),
                         with: .color(pulp.color(pulp.lip)))
            var x: CGFloat = 0
            for (index, group) in BlockFigures.intensityRow.enumerated() {
                let width = Self.widths[index]
                let draw = { (target: GraphicsContext, color: Color) in
                    Self.figure(group, stone: stone, left: x, width: width, groundY: groundY, color: color, in: target)
                }
                if BlockFigures.inks(group, chosen: chosen) {
                    draw(context, ink)
                } else {
                    var shade = context
                    shade.translateBy(x: Self.press, y: Self.press)
                    draw(shade, pulp.color(pulp.shade))
                    draw(context, pulp.color(pulp.lip))
                }
                x += width + PebbleBlockLayout.figureGap
            }
        }
        .frame(width: Self.size.width, height: Self.size.height)
    }

    // A figure is placed by its slot and the ground, and drawn in one colour: the parameters are its layout.
    // swiftlint:disable:next function_parameter_count
    private static func figure(_ group: ValenceSizeGroup, stone: FlatStone, left: CGFloat, width: CGFloat,
                               groundY: CGFloat, color: Color, in context: GraphicsContext) {
        switch group {
        case .small:
            context.drawFlatStone(stone, in: CGRect(x: left, y: groundY - pebble.height,
                                                    width: pebble.width, height: pebble.height), color: color)
        case .medium:
            upright(stone, centre: CGPoint(x: left + width / 2, y: groundY - menhir.height / 2),
                    length: menhir.height, thickness: menhir.width, color: color, in: context)
        case .large:
            let box = PebbleBlockLayout.figureBox
            let scale = min(box.width / Dolmen.natural.width, box.height / Dolmen.natural.height)
            let length = Dolmen.uprightLength * scale
            let centreX = left + width / 2
            for side in [-1.0, 1.0] {
                upright(stone, centre: CGPoint(x: centreX + side * Dolmen.uprightSpread * scale / 2,
                                               y: groundY - length / 2),
                        length: length, thickness: Dolmen.uprightThickness * scale, color: color, in: context)
            }
            let cap = CGSize(width: Dolmen.cap.width * scale, height: Dolmen.cap.height * scale)
            context.drawFlatStone(stone, in: CGRect(x: centreX - cap.width / 2,
                                                    y: groundY - length - cap.height + Dolmen.capSink * scale,
                                                    width: cap.width, height: cap.height), color: color)
        }
    }

    // A stone stood on end, as `DolmenMark` turns its uprights: drawn lying, turned a quarter about its centre.
    // swiftlint:disable:next function_parameter_count
    private static func upright(_ stone: FlatStone, centre: CGPoint, length: CGFloat, thickness: CGFloat,
                                color: Color, in context: GraphicsContext) {
        var turned = context
        turned.translateBy(x: centre.x, y: centre.y)
        turned.rotate(by: .degrees(90))
        turned.drawFlatStone(stone, in: CGRect(x: -length / 2, y: -thickness / 2, width: length, height: thickness),
                             color: color)
    }
}

#if DEBUG
#Preview("Light") {
    PebbleBlockPreview.page(.light, IntensityCell(
        content: PebbleBlockPreview.content, ink: PebbleBlockPreview.ink(.light),
        pulp: .light).frame(width: 160, height: 64))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, IntensityCell(
        content: PebbleBlockPreview.content, ink: PebbleBlockPreview.ink(.dark),
        pulp: .dark).frame(width: 160, height: 64))
}
#endif
