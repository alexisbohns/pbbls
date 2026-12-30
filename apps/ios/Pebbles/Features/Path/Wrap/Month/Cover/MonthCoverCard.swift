import SwiftUI

/// The month's cover as a card of the size given: white paper, the ring of stones in raked sand, and the
/// band of cotton with the most present people across it, a little wider than the card.
struct MonthCoverCard: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups

    @Environment(\.dynamicTypeSize) private var typeSize
    /// The names' size, as far as the text size takes it.
    @ScaledMetric(relativeTo: .body) private var nameSize: CGFloat = ClothLettering.size

    private var locale: Locale { SpineStrings.appLocale }

    /// Beside the text under the band.
    private static let namesPadding: CGFloat = 16

    var body: some View {
        GeometryReader { card in
            // At the accessibility sizes the names leave the cloth.
            let onCloth = !typeSize.isAccessibilitySize
            let band = CoverBand.of(
                cover, lookups: lookups, cardWidth: card.size.width, textScale: nameSize / ClothLettering.size,
                namesOnCloth: onCloth)
            VStack(spacing: 0) {
                ring(on: card.size, hasBand: band != nil)
                if let band {
                    // The room the band and its names take from the ring.
                    under(band, onCloth: onCloth, width: card.size.width) {
                        Color.clear.frame(height: band.height)
                    }
                    .hidden()
                    Color.clear.frame(height: CoverLayout.foot)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: MonthDeckLayout.corner, style: .continuous))
            .overlay(alignment: .bottom) {
                if let band {
                    under(band, onCloth: onCloth, width: card.size.width) {
                        ClothView(piece: band.piece, names: band.names)
                    }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(Text(verbatim: WrapCopy.withPeople(names(band), locale: locale)))
                        .padding(.bottom, CoverLayout.foot)
                }
            }
        }
        .background { paper }
    }

    /// The deck's own white paper, out to the size given rather than inset in it.
    private var paper: some View {
        let inset = MonthDeckMotion.inset
        return MonthDeckPaper()
            .padding(EdgeInsets(
                top: -inset.top, leading: -inset.leading, bottom: -inset.bottom, trailing: -inset.trailing))
    }

    /// The ring, in what the band leaves of the card.
    private func ring(on card: CGSize, hasBand: Bool) -> some View {
        GeometryReader { room in
            let layout = CoverLayout.fitting(
                card, bandHeight: hasBand ? card.height - room.size.height - CoverLayout.foot : nil)
            CoverRing(wrap: wrap, cover: cover, lookups: lookups, side: layout.side)
                // Centred by its frame: an offset would not turn with a right-to-left layout.
                .frame(width: room.size.width)
                .offset(y: layout.ringTop)
        }
    }

    /// The band, or the room it takes, with the names under it when they are off the cloth.
    private func under<Cloth: View>(
        _ band: CoverBand, onCloth: Bool, width: CGFloat, @ViewBuilder cloth: () -> Cloth
    ) -> some View {
        VStack(spacing: 4) {
            cloth()
            if !onCloth {
                Text(verbatim: names(band).map(Self.unbroken).joined(separator: "\u{00A0}· "))
                    .spineType(.people)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, Self.namesPadding)
            }
        }
        // The band is wider than the card: held to the card's width, it runs as far past each side.
        .frame(width: width)
    }

    /// A name as it is written on screen: its hyphens do not break. VoiceOver is given the name as it is.
    static func unbroken(_ name: String) -> String {
        name.replacingOccurrences(of: "-", with: "\u{2011}")
    }

    private func names(_ band: CoverBand) -> [String] {
        band.people.compactMap(lookups.soulName)
    }
}
