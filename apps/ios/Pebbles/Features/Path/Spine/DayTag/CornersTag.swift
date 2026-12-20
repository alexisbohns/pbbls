import SwiftUI
import UIKit

/// A small card written by hand in the app's own hand (Caveat), held on the
/// page by four black paper photo corners, as in an album with black pages
/// and tissue. The card has the shared paper grain and lies flat and square;
/// each corner is a pocket of black paper whose mouth catches the light and
/// casts a hairline shade on the card. On a still day the still word follows
/// on the card, a shade paler. At night the corners lighten to hold on the ground.
struct CornersTag: View {
    let words: String
    let still: String?
    let font: UIFont
    let accessible: Bool

    @Environment(\.colorScheme) private var scheme

    static let shadows = [
        ObjectShadowLayer(opacity: 0.35, radius: ObjectShadowLayer.contactRadius, y: 0.4),
        ObjectShadowLayer(opacity: 0.3, radius: 1.2, y: 0.9)
    ]

    private var text: Text {
        let face = Font(font)
        let words = Text(verbatim: words).font(face).foregroundStyle(DayTagPalette.penInk)
        guard let still else { return words }
        let pale = Text(verbatim: (accessible ? "\n" : " ") + still)
            .font(Font(font.withSize(0.78 * font.pointSize)))
            .foregroundStyle(DayTagPalette.penPale)
        return words + pale
    }

    var body: some View {
        let size = font.pointSize
        let leg = 0.56 * size
        let outset = 0.12 * size
        let card = RoundedRectangle(cornerRadius: 1)
        text
            .multilineTextAlignment(.center)
            .fixedSize()
            .padding(.horizontal, 0.8 * size)
            .padding(.top, 0.12 * size)
            .padding(.bottom, 0.2 * size)
            .background {
                card.fill(LinearGradient(colors: [DayTagPalette.cardTop, DayTagPalette.cardBottom],
                                         startPoint: .top, endPoint: .bottom))
                    .overlay { ObjectGrainLayer(kind: .paper) }
                    .clipShape(card)
                    .colorMultiply(ObjectMaterials.dim(scheme))
                    .overlay { card.stroke(DayTagPalette.cardEdge, lineWidth: 0.5) }
                    .background {
                        objectCastShadows(card, fill: DayTagPalette.cardBottom, layers: Self.shadows, u: 1,
                                          scheme: scheme)
                    }
            }
            .overlay(alignment: .topLeading) { corner(.topLeading, leg: leg).offset(x: -outset, y: -outset) }
            .overlay(alignment: .topTrailing) { corner(.topTrailing, leg: leg).offset(x: outset, y: -outset) }
            .overlay(alignment: .bottomTrailing) { corner(.bottomTrailing, leg: leg).offset(x: outset, y: outset) }
            .overlay(alignment: .bottomLeading) { corner(.bottomLeading, leg: leg).offset(x: -outset, y: outset) }
            .objectRaster(room: ObjectShadowLayer.room(
                for: Self.shadows, u: 1,
                extra: EdgeInsets(top: outset + 1, leading: outset + 1, bottom: outset + 1, trailing: outset + 1)))
    }

    private func corner(_ corner: PhotoCornerShape.Corner, leg: CGFloat) -> some View {
        let night = scheme == .dark
        let top = night ? DayTagPalette.cornerNightTop : DayTagPalette.cornerTop
        let bottom = night ? DayTagPalette.cornerNightBottom : DayTagPalette.cornerBottom
        return PhotoCornerShape(corner: corner)
            .fill(LinearGradient(colors: [top, bottom], startPoint: .topLeading, endPoint: .bottomTrailing))
            .overlay {
                PhotoCornerShape(corner: corner, mouthOnly: true)
                    .stroke(DayTagPalette.cornerFold, lineWidth: 0.6)
            }
            .shadow(color: DayTagPalette.cornerShade, radius: 0.6, x: 0.2, y: 0.5)
            .frame(width: leg, height: leg)
    }
}
