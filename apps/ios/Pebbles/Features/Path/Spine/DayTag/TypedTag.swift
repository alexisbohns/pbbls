import SwiftUI
import UIKit

/// A strip of paper fed through the typewriter, then cut out with scissors:
/// Courier Prime struck harder on some keys than others, each a hair off the
/// line, the ink spreading a little into the paper and the ribbon worn where
/// the paper's tooth shows through. On a still day the still word follows in
/// the ribbon's red half ("— calme"). The strip has the shared paper grain,
/// a lit top edge, its cut edge and lies a little askew.
struct TypedTag: View {
    let words: String
    let still: String?
    let marks: DayTagMarks
    let font: UIFont
    let accessible: Bool

    @Environment(\.colorScheme) private var scheme

    static let shadows = [
        ObjectShadowLayer(opacity: 0.4, radius: ObjectShadowLayer.contactRadius, y: 0.5),
        ObjectShadowLayer(opacity: 0.45, radius: 1.2, y: 1.0),
        ObjectShadowLayer(opacity: 0.35, radius: 3.5, x: 0.5, y: 2.8, inset: 1)
    ]

    private struct Key {
        let letter: String
        let red: Bool
    }

    /// The keys struck, line by line: the still word on the same line, or its own at the accessibility sizes.
    private var lines: [[Key]] {
        let black = words.map { Key(letter: String($0), red: false) }
        guard let still else { return [black] }
        let red = ("— " + still).map { Key(letter: String($0), red: true) }
        return accessible ? [black, red] : [black + [Key(letter: " ", red: false)] + red]
    }

    var body: some View {
        let size = font.pointSize
        let tracking = DayTagFace.typed.trackingEm * size
        let lines = self.lines
        let count = lines.reduce(0) { $0 + $1.count }
        let drifts = marks.drifts(count: count, amplitude: 0.03 * size, salt: 2)
        let inks = marks.inks(count: count, low: 0.72)
        let padding = EdgeInsets(top: 0.42 * size, leading: 0.95 * size, bottom: 0.38 * size, trailing: 0.95 * size)
        let shape = CutTapeShape(cuts: marks.cuts(slant: 0.16 * size))
        let tilt = accessible ? 0 : marks.tilt(range: 1.2)
        let longest = lines.map { line in line.map(\.letter).joined() }
            .map { DayTagFace.width($0, font: font, tracking: tracking) }.max() ?? 0
        let width = longest + padding.leading + padding.trailing
        let height = CGFloat(lines.count) * font.lineHeight + padding.top + padding.bottom
        VStack(alignment: .leading, spacing: 0) {
            ForEach(lines.indices, id: \.self) { row in
                let offset = lines[..<row].reduce(0) { $0 + $1.count }
                HStack(spacing: tracking) {
                    ForEach(lines[row].indices, id: \.self) { index in
                        TypedKey(key: lines[row][index].letter, font: font,
                                 ink: lines[row][index].red ? DayTagPalette.ribbonRed : DayTagPalette.ribbonBlack)
                            .opacity(inks[offset + index])
                            .offset(y: drifts[offset + index])
                    }
                }
            }
        }
        // The worn ribbon: the paper's tooth shows through the ink, and only there.
        .overlay {
            if let tooth = ObjectGrain.image(.paper) {
                tooth.resizable(resizingMode: .tile)
                    .foregroundStyle(DayTagPalette.stripTop)
                    .opacity(0.6)
                    .blendMode(.sourceAtop)
            }
        }
        .compositingGroup()
        .padding(padding)
        .background { strip(shape) }
        .rotationEffect(.degrees(tilt))
        .objectRaster(room: DayTagRoom.room(width: width, height: height, degrees: tilt, shadows: Self.shadows))
    }

    private func strip(_ shape: CutTapeShape) -> some View {
        shape
            .fill(LinearGradient(colors: [DayTagPalette.stripTop, DayTagPalette.stripBottom],
                                 startPoint: .top, endPoint: .bottom))
            .overlay { ObjectGrainLayer(kind: .paper) }
            .overlay(alignment: .top) {
                Rectangle().fill(DayTagPalette.stripLight).frame(height: 0.5)
            }
            .clipShape(shape)
            .colorMultiply(ObjectMaterials.dim(scheme))
            .overlay { shape.stroke(DayTagPalette.stripEdge, lineWidth: 0.5) }
            .background {
                objectCastShadows(shape, fill: DayTagPalette.stripBottom, layers: Self.shadows, u: 1,
                                  scheme: scheme)
            }
    }
}

/// One struck key: the ink, and the ink that spread into the paper round it.
private struct TypedKey: View {
    let key: String
    let font: UIFont
    let ink: Color

    var body: some View {
        let face = Font(font)
        ZStack {
            Text(verbatim: key).font(face)
                .foregroundStyle(ink.opacity(0.4))
                .blur(radius: 0.025 * font.pointSize)
            Text(verbatim: key).font(face)
                .foregroundStyle(ink)
        }
        .fixedSize()
    }
}
