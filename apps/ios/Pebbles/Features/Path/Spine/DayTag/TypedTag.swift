import SwiftUI
import UIKit

/// A strip of paper fed through the typewriter, then cut out with scissors:
/// Courier Prime struck harder on some keys than others, each a hair off the
/// line, the ink spreading a little into the paper and the ribbon worn where
/// the paper's tooth shows through. The strip has the shared paper grain,
/// a lit top edge, its cut edge and lies a little askew.
struct TypedTag: View {
    let words: String
    let marks: DayTagMarks
    let font: UIFont
    let accessible: Bool

    @Environment(\.colorScheme) private var scheme

    static let shadows = [
        ObjectShadowLayer(opacity: 0.4, radius: ObjectShadowLayer.contactRadius, y: 0.5),
        ObjectShadowLayer(opacity: 0.45, radius: 1.2, y: 1.0),
        ObjectShadowLayer(opacity: 0.35, radius: 3.5, x: 0.5, y: 2.8, inset: 1)
    ]

    var body: some View {
        let size = font.pointSize
        let tracking = DayTagFace.typed.trackingEm * size
        let keys = words.map(String.init)
        let drifts = marks.drifts(count: keys.count, amplitude: 0.03 * size, salt: 2)
        let inks = marks.inks(count: keys.count, low: 0.72)
        let padding = EdgeInsets(top: 0.42 * size, leading: 0.95 * size, bottom: 0.38 * size, trailing: 0.95 * size)
        let shape = CutTapeShape(cuts: marks.cuts(slant: 0.16 * size))
        let tilt = accessible ? 0 : marks.tilt(range: 1.2)
        let width = DayTagFace.width(words, font: font, tracking: tracking) + padding.leading + padding.trailing
        let height = font.lineHeight + padding.top + padding.bottom
        HStack(spacing: tracking) {
            ForEach(keys.indices, id: \.self) { index in
                TypedKey(key: keys[index], font: font, ink: DayTagPalette.ribbonBlack)
                    .opacity(inks[index])
                    .offset(y: drifts[index])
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
