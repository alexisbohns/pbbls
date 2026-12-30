import SwiftUI

/// The month's cover as a card of the size given: white paper, the ring of stones in raked sand, and the
/// band of cotton with the most present people across it, a little wider than the card.
struct MonthCoverCard: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups

    /// The names' size, as far as the text size takes it.
    @ScaledMetric(relativeTo: .body) private var nameSize: CGFloat = CoverBand.nameSize

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        GeometryReader { card in
            let band = CoverBand.of(
                cover, lookups: lookups, cardWidth: card.size.width, textScale: nameSize / CoverBand.nameSize)
            let layout = CoverLayout.fitting(card.size, bandHeight: band.map { CGFloat($0.height) })
            CoverRing(wrap: wrap, cover: cover, lookups: lookups, side: layout.side)
                .padding(.top, layout.ringTop)
                .frame(width: card.size.width, height: card.size.height, alignment: .top)
                .clipShape(RoundedRectangle(cornerRadius: MonthDeckLayout.corner, style: .continuous))
                .overlay(alignment: .bottom) {
                    if let band { cotton(band, width: card.size.width) }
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

    /// The names stay on the cloth at every text size; held, they show large as the system does it.
    private func cotton(_ band: CoverBand, width: CGFloat) -> some View {
        let people = Text(verbatim: WrapCopy.withPeople(band.people.compactMap(lookups.soulName), locale: locale))
        return ClothView(piece: band.piece, names: band.names, awaited: .nothing)
            // The band is wider than the card: held to the card's width, it runs as far past each side.
            .frame(width: width)
            .contentShape(Rectangle())
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(people)
            .accessibilityShowsLargeContentViewer { people }
            .padding(.bottom, CoverLayout.foot)
    }
}
