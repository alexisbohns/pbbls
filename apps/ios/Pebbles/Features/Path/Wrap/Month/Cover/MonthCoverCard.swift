import SwiftUI

/// The month's cover as a card of the size given: white paper, the ring of stones in raked sand, and the
/// band of cotton with the most present people across it, a little wider than the card. In the month's intro
/// (#1241) it is the first sequence, which waits for its pictures (`CoverWait`): the month's name, the sand
/// coming round with its stones, then the band.
struct MonthCoverCard: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups

    /// The names' size, as far as the text size takes it.
    @ScaledMetric(relativeTo: .body) private var nameSize: CGFloat = CoverBand.nameSize
    /// Everything it shows is drawn, or it waited long enough; the intro may play.
    @State private var isReady = false
    @Environment(\.introClock) private var clock
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale

    /// Drawn when the server sends a cover (#1241 D11: the deck's first card).
    static func isShown(wrap: MonthWrap) -> Bool {
        wrap.cover != nil
    }

    /// The band and the ring's place on a card of this size. `nameSize` is the names', at the reader's text size.
    static func measures(_ cover: MonthCover, lookups: WrapLookups, card: CGSize,
                         nameSize: CGFloat) -> (band: CoverBand?, layout: CoverLayout) {
        let band = CoverBand.of(cover, lookups: lookups, cardWidth: card.width,
                                textScale: nameSize / CoverBand.nameSize)
        return (band, CoverLayout.fitting(card, bandHeight: band.map { CGFloat($0.height) }))
    }

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        CoverSeating(cover: cover, isHeld: clock?.isPlaying(.cover) == true) { seated, seats in
            GeometryReader { card in
                let (band, layout) = Self.measures(cover, lookups: lookups, card: card.size, nameSize: nameSize)
                CoverRing(wrap: wrap, cover: seated, lookups: lookups, seats: seats ?? [], side: layout.side)
                    .padding(.top, layout.ringTop)
                    .frame(width: card.size.width, height: card.size.height, alignment: .top)
                    .clipShape(RoundedRectangle(cornerRadius: MonthDeckLayout.corner, style: .continuous))
                    .overlay(alignment: .bottom) {
                        if let band {
                            cotton(band, width: card.size.width)
                                .introReveal(.band)
                                .padding(.bottom, CoverLayout.foot)
                        }
                    }
                    .introSequence(.cover, ready: isReady) {
                        IntroScore.cover(stones: CoverStone.beats(seated, seats: seats ?? [], lookups: lookups),
                                         band: band != nil)
                    }
                    .background {
                        if clock != nil, !isReady, let seats, layout.side > 0 {
                            wait(seated, seats: seats, band: band, side: layout.side)
                        }
                    }
            }
        }
        .background { paper }
    }

    private func wait(_ cover: MonthCover, seats: [ClothSeat], band: CoverBand?, side: CGFloat) -> some View {
        func job(_ piece: ClothPiece, _ names: [ClothName] = []) -> ClothJob {
            ClothJob(piece: piece, names: names, displayScale: displayScale, colorScheme: colorScheme)
        }
        let stones = CoverStone.of(cover, seats: seats, lookups: lookups, side: side)
        return CoverWait(
            cloths: [job(CoverRing.sand(cover, side: side))] + (band.map { [job($0.piece, $0.names)] } ?? []),
            stones: CoverStone.jobs(stones, displayScale: displayScale, colorScheme: colorScheme),
            expected: seats.count, isSeen: clock?.isActive == true, onReady: { isReady = true })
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
    }
}

/// The cover on the plain page, which gives it a width and no height.
struct MonthCoverOnPage: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups

    @ScaledMetric(relativeTo: .body) private var nameSize: CGFloat = CoverBand.nameSize

    var body: some View {
        let inset = MonthDeckMotion.inset
        CoverPageLayout(height: height) {
            MonthCoverCard(wrap: wrap, cover: cover, lookups: lookups)
        }
        .padding(inset)
    }

    private func height(width: CGFloat) -> CGFloat {
        // The band's height does not depend on the card's.
        let card = CGSize(width: width, height: 0)
        let band = MonthCoverCard.measures(cover, lookups: lookups, card: card, nameSize: nameSize).band
        return CoverLayout.height(width: width, bandHeight: band.map { CGFloat($0.height) })
    }
}

/// Lays its one subview out at the width offered and the height that goes with it.
private struct CoverPageLayout: Layout {
    let height: (CGFloat) -> CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.replacingUnspecifiedDimensions(by: CGSize(width: 0, height: 0)).width
        // Asked how wide it could be, it has no answer of its own.
        guard width.isFinite, width > 0 else { return .zero }
        return CGSize(width: width, height: height(width))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, proposal: ProposedViewSize(bounds.size))
    }
}
