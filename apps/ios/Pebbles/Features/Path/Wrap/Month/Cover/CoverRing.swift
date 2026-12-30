import SwiftUI

/// The cover's ring: the raked sand, the month's stones in it, and the month in its middle. Nothing stands
/// in for what is not drawn yet: the sand fades in, then the stones, from the 1st of the month to the last.
struct CoverRing: View {
    let wrap: MonthWrap
    let cover: MonthCover
    let lookups: WrapLookups
    let side: CGFloat

    /// The last answer, with what it answers: another month's places nothing.
    @State private var seated: Seated?
    @State private var asks = CoverStoneAsks()
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    #if DEBUG
    @Environment(\.coverNightSand) private var nightSand
    #endif

    private struct Seated {
        let pebbles: [ClothSand.Pebble]
        let seats: [ClothSeat]
    }

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        let pebbles = CoverStone.pebbles(cover)
        let seats = seated?.pebbles == pebbles ? seated?.seats ?? [] : []
        let stones = CoverStone.of(cover, seats: seats, lookups: lookups, side: side)
        ZStack {
            if side > 0 {
                ZStack {
                    sand(pebbles)
                    ForEach(stones) { stone in
                        PebbleStoneView(inputs: stone.inputs, size: stone.size, isHiddenUntilDrawn: true)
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
        .onChange(of: jobs(stones), initial: true) { _, jobs in asks.ask(jobs) }
        .onDisappear { asks.ask([]) }
    }

    /// By day, then by place in the day.
    private func jobs(_ stones: [CoverStone]) -> [StoneJob] {
        stones.sorted { ($0.day, $0.index) < ($1.day, $1.index) }
            .map { StoneJob(inputs: $0.inputs, displayScale: displayScale, colorScheme: colorScheme) }
    }

    private func sand(_ pebbles: [ClothSand.Pebble]) -> some View {
        let sand = ClothView(piece: .sand(ClothSand(side: side, pebbles: pebbles)), awaited: .nothing)
        #if DEBUG
        return sand.opacity(colorScheme == .dark ? nightSand : 1)
        #else
        return sand
        #endif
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

#if DEBUG
extension EnvironmentValues {
    /// A trial of the bench: how strong the sand is at night.
    @Entry var coverNightSand: Double = 1
}
#endif
