import SwiftUI
import UIKit

/// A piece of masking tape torn off the roll and written on with a felt pen
/// (Reenie Beanie): crêpe paper with the shared fibre grain, straight factory
/// edges along its length, both ends torn in the day's own zigzag, the ink
/// spreading a little into the crêpe. Translucent by day, so the ground shows
/// through; denser by night. It lies flat (a faint edge shade, no lift) and
/// askew. On a still day the still word follows, paler ("— calme").
struct MaskingTag: View {
    let words: String
    let still: String?
    let marks: DayTagMarks
    let font: UIFont
    let accessible: Bool

    @Environment(\.colorScheme) private var scheme

    private var text: Text {
        let face = Font(font)
        let words = Text(verbatim: words).font(face).foregroundStyle(DayTagPalette.feltInk)
        guard let still else { return words }
        let pale = Text(verbatim: (accessible ? "\n" : " ") + "— " + still)
            .font(face)
            .foregroundStyle(DayTagPalette.feltInk.opacity(0.55))
        return words + pale
    }

    var body: some View {
        let size = font.pointSize
        let night = scheme == .dark
        let depth = 0.13 * size
        let shape = TornTapeShape(leading: marks.tear(teeth: 6, depth: depth, salt: 1),
                                  trailing: marks.tear(teeth: 6, depth: depth, salt: 2))
        let tilt = accessible ? 0 : marks.tilt(range: 2)
        let lines = accessible && still != nil ? 2 : 1
        let longest = accessible || still == nil ? DayTagFace.width(words, font: font, tracking: 0)
            : DayTagFace.width(words + " — " + (still ?? ""), font: font, tracking: 0)
        let width = longest + 1.5 * size
        let height = CGFloat(lines) * font.lineHeight * 0.9
        let cast = ObjectMaterials.cast(scheme)
        ZStack {
            text.blur(radius: 0.02 * size).opacity(0.35)
            text
        }
        .multilineTextAlignment(.center)
        .fixedSize()
        .padding(.horizontal, 0.75 * size)
        .padding(.vertical, -0.06 * size)
        .background {
            shape
                .fill(LinearGradient(colors: night ? [DayTagPalette.maskingNightTop, DayTagPalette.maskingNightBottom]
                                         : [DayTagPalette.maskingTop, DayTagPalette.maskingBottom],
                                     startPoint: .top, endPoint: .bottom))
                .overlay { ObjectGrainLayer(kind: .fibre) }
                .overlay(alignment: .top) { Rectangle().fill(DayTagPalette.maskingEdge).frame(height: 0.5) }
                .overlay(alignment: .bottom) { Rectangle().fill(DayTagPalette.maskingEdge).frame(height: 0.5) }
                .clipShape(shape)
                .colorMultiply(ObjectMaterials.dim(scheme))
                .shadow(color: cast.opacity(0.25), radius: 0.6, y: 0.4)
        }
        .rotationEffect(.degrees(tilt))
        .objectRaster(room: DayTagRoom.room(width: width, height: height, degrees: tilt, shadows: [
            ObjectShadowLayer(opacity: 0.25, radius: 0.6, y: 0.4)
        ]))
    }
}
