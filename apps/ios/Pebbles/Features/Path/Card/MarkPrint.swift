import SwiftUI

/// A completion's print on the bare page (part C2, Decisions 8 and 9): the
/// unsealed object and the chosen model in one top-aligned `ZStack`, the bare
/// blocks and the pebble's in another `CardLayout.blocksGap` below. The host
/// draws `sealed` at `MarkPrintMotion.mark(t)`, so its mark lands in place;
/// this view only crossfades the objects (`swap`) and the blocks (`blocks`).
/// The object never moves: both share the page's top. Under `crossfade`
/// (Reduce Motion, or an object taller than the view) both pairs fade on `t`.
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
        VStack(spacing: CardLayout.blocksGap) {
            ZStack(alignment: .top) {
                unsealed.opacity(1 - swap)
                sealed.opacity(swap)
            }
            ZStack(alignment: .top) {
                bareBlocks.opacity(1 - blocks)
                pebbleBlocks.opacity(blocks)
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
