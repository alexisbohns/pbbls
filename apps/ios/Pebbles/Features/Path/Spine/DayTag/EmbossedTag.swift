import SwiftUI
import UIKit

/// The label maker's tape: Space Mono Bold capitals pressed up through black
/// plastic, whitened where the die stretched it, each in the die's faint
/// square, a hair off the line. The tape has a gloss along its top, a rolled
/// edge at its foot, the plastic's tooth, ends cut by the maker's scissors,
/// and lies a little askew. At night a lit rim keeps it off the dark ground.
/// The still word sits beside it (`DayTagBeside`).
struct EmbossedTag: View {
    let words: String
    let still: String?
    let marks: DayTagMarks
    let font: UIFont
    let accessible: Bool

    @Environment(\.colorScheme) private var scheme

    /// Contact, near and deep: a strip of plastic a hair off the page.
    static let shadows = [
        ObjectShadowLayer(opacity: 0.5, radius: ObjectShadowLayer.contactRadius, y: 0.6),
        ObjectShadowLayer(opacity: 0.55, radius: 1.6, x: 0.3, y: 1.4),
        ObjectShadowLayer(opacity: 0.45, radius: 4.5, x: 0.8, y: 3.6, inset: 1.2)
    ]

    var body: some View {
        let size = font.pointSize
        let tracking = DayTagFace.embossed.trackingEm * size
        let letters = words.map(String.init)
        let drifts = marks.drifts(count: letters.count, amplitude: 0.045 * size, salt: 1)
        let padding = EdgeInsets(top: 0.34 * size, leading: 0.8 * size, bottom: 0.3 * size, trailing: 0.8 * size)
        let shape = CutTapeShape(cuts: marks.cuts(slant: 0.2 * size))
        let tilt = accessible ? 0 : marks.tilt(range: 1.6)
        let width = DayTagFace.width(words, font: font, tracking: tracking) + padding.leading + padding.trailing
        let height = font.lineHeight + padding.top + padding.bottom
        DayTagBeside(still: still, accessible: accessible) {
            HStack(spacing: tracking) {
                ForEach(letters.indices, id: \.self) { index in
                    EmbossedLetter(letter: letters[index], font: font)
                        .offset(y: drifts[index])
                }
            }
            .padding(padding)
            .background { tape(shape, size: size) }
            .rotationEffect(.degrees(tilt))
        }
        .objectRaster(room: DayTagRoom.room(width: width, height: height, degrees: tilt, shadows: Self.shadows))
    }

    private func tape(_ shape: CutTapeShape, size: CGFloat) -> some View {
        ZStack {
            shape.fill(LinearGradient(stops: DayTagPalette.tapeStops, startPoint: .top, endPoint: .bottom))
            // The plastic's tooth: the shared plastic tile, light on black.
            if let tooth = ObjectGrain.image(.plastic) {
                tooth.resizable(resizingMode: .tile)
                    .foregroundStyle(DayTagPalette.tapeTooth)
                    .opacity(0.07)
            }
            // The gloss along the top third.
            LinearGradient(colors: [DayTagPalette.tapeGloss, DayTagPalette.tapeGloss.opacity(0)],
                           startPoint: .top, endPoint: UnitPoint(x: 0.5, y: 0.45))
        }
        .overlay(alignment: .top) {
            Rectangle().fill(DayTagPalette.tapeEdgeLight).frame(height: 0.5)
        }
        .overlay(alignment: .bottom) {
            Rectangle().fill(DayTagPalette.tapeEdgeDark).frame(height: max(0.04 * size, 0.6))
        }
        .clipShape(shape)
        .overlay {
            if scheme == .dark { shape.stroke(DayTagPalette.tapeNightRim, lineWidth: 0.7) }
        }
        .background {
            objectCastShadows(shape, fill: DayTagPalette.tapeBody, layers: Self.shadows, u: 1, scheme: scheme)
        }
    }
}

/// One raised letter: the whitened face, its lit edge above and before, its
/// shade below and after, the haze of stretched plastic, in the die's square.
private struct EmbossedLetter: View {
    let letter: String
    let font: UIFont

    var body: some View {
        let size = font.pointSize
        let face = Font(font)
        ZStack {
            Text(verbatim: letter).font(face)
                .foregroundStyle(DayTagPalette.letterHaze)
                .blur(radius: 0.07 * size)
            Text(verbatim: letter).font(face)
                .foregroundStyle(DayTagPalette.letterShade)
                .offset(x: 0.045 * size, y: 0.06 * size)
            Text(verbatim: letter).font(face)
                .foregroundStyle(DayTagPalette.letterLight)
                .offset(x: -0.03 * size, y: -0.04 * size)
            Text(verbatim: letter).font(face)
                .foregroundStyle(LinearGradient(colors: [DayTagPalette.letterTop, DayTagPalette.letterBottom],
                                                startPoint: .top, endPoint: .bottom))
        }
        .fixedSize()
        .background {
            RoundedRectangle(cornerRadius: 0.06 * size)
                .fill(DayTagPalette.diePlate)
                .padding(.vertical, -0.08 * size)
                .padding(.horizontal, -0.02 * size)
        }
    }
}
