import SwiftUI

/// The cover's ring: the raked sand, the month's stones in it, and the month in its middle. Nothing stands
/// in for what is not drawn yet. In the month's intro the stones land day after day, and the sand comes round
/// after them (`CoverSweep`).
struct CoverRing: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups
    /// Where each stone sits, as `CoverSeating` gives it; none until it is known.
    let seats: [ClothSeat]
    let side: CGFloat

    @State private var asks = CoverStoneAsks()
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        let stones = CoverStone.of(cover, seats: seats, lookups: lookups, side: side)
        ZStack {
            if side > 0 {
                ZStack {
                    ClothView(piece: Self.sand(cover, side: side), awaited: .nothing)
                        .mask { CoverSweepMask(origin: CoverSweep.origin(CoverStone.turns(cover, seats: seats))) }
                    ForEach(stones) { stone in
                        PebbleStoneView(inputs: stone.inputs, size: stone.size, isHiddenUntilDrawn: true)
                            .introReveal(.stone(stone.rank), .pop)
                            .position(stone.centre)
                    }
                }
                // The stones are placed from this square's corner: nothing else may size it.
                .frame(width: side, height: side)
                // As the sand is raked, whatever the language reads.
                .environment(\.layoutDirection, .leftToRight)
                // Over it, not beside it: the title is laid out wider than a small ring.
                .overlay { title }
            }
        }
        .frame(width: side, height: side)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: WrapCopy.coverSpoken(wrap, locale: locale)))
        .accessibilityAddTraits(.isHeader)
        .onChange(
            of: CoverStone.jobs(stones, displayScale: displayScale, colorScheme: colorScheme), initial: true
        ) { _, jobs in asks.ask(jobs) }
        .onDisappear { asks.ask([]) }
    }

    static func sand(_ cover: MonthCover, side: CGFloat) -> ClothPiece {
        .sand(ClothSand(side: side, pebbles: CoverStone.pebbles(cover)))
    }

    /// The month's place in the year, its name, the year. It shrinks with the ring and grows no further.
    private var title: some View {
        VStack(spacing: 0) {
            Text(verbatim: WrapCopy.monthKicker(wrap.month, locale: locale))
                .spineType(.sectionLabel)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .introReveal(.kicker)
            Text(verbatim: WrapCopy.monthName(wrap.month, locale: locale))
                .spineType(.monthName)
                .foregroundStyle(Color.pebbles.onSurface)
                .introReveal(.monthName)
            Text(verbatim: String(wrap.month.year))
                .spineType(.contentsTime)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .introReveal(.year)
        }
        .multilineTextAlignment(.center)
        .dynamicTypeSize(...DynamicTypeSize.large)
        // Laid out once, for the ring at its full size.
        .frame(width: ClothSand.monthSide)
        .scaleEffect(side / ClothSand.monthSide)
    }
}

/// Has the month's stones drawn in the order of its days. Each view asks for its own by its distance from
/// the middle of the screen, much the same all around a ring: these asks are nearer than any of them.
@MainActor
private final class CoverStoneAsks {
    private var asks: [StoneAsk] = []

    func ask(_ jobs: [StoneJob]) {
        // The new are asked for before the former are let go, so that a stone of both stays held.
        let former = asks
        asks = jobs.enumerated().map { StonePictures.shared.ask($0.element, away: CGFloat($0.offset) - 1000) }
        former.forEach { $0.cancel() }
    }
}
