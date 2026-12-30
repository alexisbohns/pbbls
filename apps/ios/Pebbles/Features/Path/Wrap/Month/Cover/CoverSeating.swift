import SwiftUI

/// Hands its content where the month's stones sit, nil until it is known. When the month changes while it is shown,
/// the former one stays until the new places are known, and as long as `isHeld`: the ring never empties.
struct CoverSeating<Content: View>: View {
    let cover: MonthCover
    var isHeld = false
    @ViewBuilder let content: (MonthCover, [ClothSeat]?) -> Content

    @State private var seated: Seated?

    private struct Seated {
        let cover: MonthCover
        let pebbles: [ClothSand.Pebble]
        let seats: [ClothSeat]
    }

    private struct Ask: Equatable {
        let pebbles: [ClothSand.Pebble]
        let isHeld: Bool
    }

    var body: some View {
        let pebbles = CoverStone.pebbles(cover)
        // The same places: whatever else the cover says is the latest.
        content(seated.map { $0.pebbles == pebbles ? cover : $0.cover } ?? cover, seated?.seats)
            .task(id: Ask(pebbles: pebbles, isHeld: isHeld)) {
                guard seated == nil || !isHeld else { return }
                let seats = await ClothRings.shared.seats(pebbles)
                guard !Task.isCancelled else { return }
                seated = Seated(cover: cover, pebbles: pebbles, seats: seats)
            }
    }
}

/// Says once that the cover may come in: its cloth and all its stones are drawn, or it has waited long enough.
/// Laid out only while it waits, so that nothing is looked at afterwards.
struct CoverWait: View {
    /// The places take up to 50 ms before it: 0.6 s in all.
    static let longest = Duration.milliseconds(550)

    let cloths: [ClothJob]
    let stones: [StoneJob]
    /// How many stones the month has: more than `stones` while moments are missing.
    let expected: Int
    /// The page may play: while nobody sees it, no time passes.
    let isSeen: Bool
    let onReady: () -> Void

    var body: some View {
        let isDrawn = stones.count == expected
            && cloths.allSatisfy { ClothPictures.shared.look($0) != nil }
            && stones.allSatisfy { if case .waiting = StonePictures.shared.look($0) { false } else { true } }
        Color.clear
            .onChange(of: isDrawn, initial: true) { _, isDrawn in
                if isDrawn { onReady() }
            }
            // A change of light asks for other pictures, and does not start the wait again.
            .task(id: isSeen) {
                guard isSeen else { return }
                do { try await Task.sleep(for: Self.longest) } catch { return }
                onReady()
            }
    }
}
