import SwiftUI

/// The cover's ring: the raked sand, the month's stones in it, and the month in its middle. The stones
/// come once the cloth has said where they sit; until then there is the sand alone.
struct CoverRing: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups
    let side: CGFloat

    /// The last answer, with what it answers: another month's places nothing.
    @State private var seated: Seated?

    private struct Seated {
        let pebbles: [ClothSand.Pebble]
        let seats: [ClothSeat]
    }

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        let pebbles = CoverStone.pebbles(cover)
        let seats = seated?.pebbles == pebbles ? seated?.seats ?? [] : []
        ZStack {
            if side > 0 {
                ZStack {
                    ClothView(piece: .sand(ClothSand(side: side, pebbles: pebbles)))
                    ForEach(CoverStone.of(cover, seats: seats, lookups: lookups, side: side)) { stone in
                        view(of: stone)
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
        .task(id: pebbles) {
            let seats = await ClothRings.shared.seats(pebbles)
            guard !Task.isCancelled else { return }
            seated = Seated(pebbles: pebbles, seats: seats)
        }
    }

    /// Its kept picture once its moment is here; until then the flat shape that stands in for one.
    @ViewBuilder
    private func view(of stone: CoverStone) -> some View {
        if let picture = stone.picture {
            PebbleStoneView(inputs: picture, size: stone.size)
                .transition(.identity)
        } else {
            // Over the square of its longest side, as under a picture that is awaited.
            let longest = max(stone.size.width, stone.size.height)
            StoneSilhouette(inputs: stone.inputs, signed: false)
                .frame(width: longest, height: longest)
                .transition(.identity)
        }
    }

    /// The month's place in the year, its name, the year. It shrinks with the ring and grows no further.
    private var title: some View {
        VStack(spacing: 0) {
            Text(verbatim: WrapCopy.monthKicker(wrap.month, locale: locale))
                .spineType(.sectionLabel)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
            Text(verbatim: WrapCopy.monthName(wrap.month, locale: locale))
                .spineType(.monthName)
                .foregroundStyle(Color.pebbles.onSurface)
            Text(verbatim: String(wrap.month.year))
                .spineType(.contentsTime)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        }
        .multilineTextAlignment(.center)
        .dynamicTypeSize(...DynamicTypeSize.large)
        // Laid out once, for the ring at its full size.
        .frame(width: ClothSand.monthSide)
        .scaleEffect(side / ClothSand.monthSide)
    }
}
