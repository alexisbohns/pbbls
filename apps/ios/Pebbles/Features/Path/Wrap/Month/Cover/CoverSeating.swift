import SwiftUI

/// Hands its content where the month's stones sit, nil until it is known. Another month's places are never given.
struct CoverSeating<Content: View>: View {
    let cover: MonthCover
    @ViewBuilder let content: ([ClothSeat]?) -> Content

    @State private var seated: Seated?

    private struct Seated {
        let pebbles: [ClothSand.Pebble]
        let seats: [ClothSeat]
    }

    var body: some View {
        let pebbles = CoverStone.pebbles(cover)
        content(seated?.pebbles == pebbles ? seated?.seats : nil)
            .task(id: pebbles) {
                let seats = await ClothRings.shared.seats(pebbles)
                guard !Task.isCancelled else { return }
                seated = Seated(pebbles: pebbles, seats: seats)
            }
    }
}

/// Says once that the cover may come in: its cloth and all its stones are drawn, or it has waited long enough.
/// Laid out only while it waits, so that nothing is looked at afterwards.
struct CoverWait: View {
    static let longest = Duration.milliseconds(600)

    let cloths: [ClothJob]
    let stones: [StoneJob]
    /// How many stones the month has: more than `stones` while moments are missing.
    let expected: Int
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
            .task {
                do { try await Task.sleep(for: Self.longest) } catch { return }
                onReady()
            }
    }
}
