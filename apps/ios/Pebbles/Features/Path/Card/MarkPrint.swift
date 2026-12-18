import SwiftUI

/// A completion's print on the bare page (part C2, Decisions 8 and 9): the
/// unsealed object and the chosen model in one top-aligned `ZStack`, the bare
/// blocks and the pebble's in another `CardLayout.blocksGap` below. The host
/// draws `sealed` at `MarkPrintMotion.mark(t)`, so its mark lands in place;
/// this view crossfades the objects over `swap` while their slot's height
/// eases from the unsealed object's to the sealed one's, and over the blocks
/// window fades the bare blocks out, then the pebble's in, their slot easing
/// from one height to the other. The object's top never moves, and at `t == 1`
/// the layout is the page at rest's. Under `crossfade` (Reduce Motion, or an
/// object taller than the view) the same runs on `t` alone.
///
/// While it runs nothing in it is pressed or read: the end moves VoiceOver to
/// the title of the card at rest.
struct MarkPrint<Unsealed: View, Sealed: View, BareBlocks: View, PebbleBlocks: View>: View {
    let t: Double
    let crossfade: Bool
    let unsealed: Unsealed
    let sealed: Sealed
    let bareBlocks: BareBlocks
    let pebbleBlocks: PebbleBlocks

    init(t: Double, crossfade: Bool, unsealed: Unsealed, sealed: Sealed, bareBlocks: BareBlocks,
         pebbleBlocks: PebbleBlocks) {
        self.t = t
        self.crossfade = crossfade
        self.unsealed = unsealed
        self.sealed = sealed
        self.bareBlocks = bareBlocks
        self.pebbleBlocks = pebbleBlocks
    }

    var body: some View {
        let swap = crossfade ? t : MarkPrintMotion.swap(t)
        let blocks = crossfade ? t : MarkPrintMotion.blocks(t)
        let bareOut = crossfade ? MarkPrintMotion.firstHalf(t) : MarkPrintMotion.bareBlocksOut(t)
        let pebbleIn = crossfade ? MarkPrintMotion.secondHalf(t) : MarkPrintMotion.pebbleBlocksIn(t)
        VStack(spacing: CardLayout.blocksGap) {
            PrintSlot(progress: swap) {
                unsealed.opacity(1 - swap)
                sealed.opacity(swap)
            }
            // One set at a time: the bare blocks leave, then the pebble's arrive.
            PrintSlot(progress: blocks) {
                bareBlocks.opacity(1 - bareOut)
                pebbleBlocks.opacity(pebbleIn)
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Two views stacked from the same top, the slot's height easing from the
/// first's to the second's as `progress` runs 0 to 1. At 1 it is exactly the
/// second's, so the page at rest that follows moves nothing; for two views of
/// one height it is that height throughout. Laid out in one pass (no
/// measured state), so a still renders the same frame the device draws.
private struct PrintSlot: Layout {
    let progress: Double

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let sizes = subviews.map { $0.sizeThatFits(ProposedViewSize(width: proposal.width, height: nil)) }
        guard let from = sizes.first, let to = sizes.last else { return .zero }
        let width = proposal.width ?? sizes.map(\.width).max() ?? 0
        return CGSize(width: width, height: from.height + (to.height - from.height) * CGFloat(progress))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for subview in subviews {
            let height = subview.sizeThatFits(ProposedViewSize(width: bounds.width, height: nil)).height
            subview.place(at: CGPoint(x: bounds.midX, y: bounds.minY), anchor: .top,
                          proposal: ProposedViewSize(width: bounds.width, height: height))
        }
    }
}
