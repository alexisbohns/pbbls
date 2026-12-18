import Foundation
import Testing
@testable import Pebbles

/// Part C2, Decision 8: one 1.2 s timeline. The unsealed object swaps to the
/// chosen model over 0–0.3, the mark lands over 0.3–0.8 (pressed at 0.6), and
/// the bare blocks give way to the pebble's over 0.6–1.
@Suite("Mark print motion")
struct MarkPrintMotionTests {
    private let eps = 1e-9

    @Test("the swap, the landing and the blocks run in turn on one clock")
    func phases() {
        #expect(MarkPrintMotion.swap(0) == 0 && MarkPrintMotion.mark(0) == 0 && MarkPrintMotion.blocks(0) == 0)
        // The sealed object is whole before its mark starts to land.
        #expect(MarkPrintMotion.swap(0.3) == 1 && MarkPrintMotion.mark(0.3) == 0)
        #expect(abs(MarkPrintMotion.mark(MarkPrintMotion.pressAt) - PebbleMarkLanding.pressAt) < eps)
        #expect(MarkPrintMotion.blocks(MarkPrintMotion.pressAt) == 0)
        #expect(MarkPrintMotion.swap(1) == 1 && MarkPrintMotion.mark(1) == 1 && MarkPrintMotion.blocks(1) == 1)
        #expect(MarkPrintMotion.mark(0.8) == 1)
    }

    @Test("the bare blocks leave before the pebble's arrive, never both at once")
    func blocksInTurn() {
        #expect(MarkPrintMotion.bareBlocksOut(0.6) == 0 && MarkPrintMotion.pebbleBlocksIn(0.6) == 0)
        #expect(MarkPrintMotion.bareBlocksOut(0.8) == 1 && MarkPrintMotion.pebbleBlocksIn(0.8) == 0)
        #expect(MarkPrintMotion.pebbleBlocksIn(1) == 1)
        for step in 0...100 {
            let t = Double(step) / 100
            // Whenever the pebble's blocks show, the bare ones are gone.
            #expect(MarkPrintMotion.pebbleBlocksIn(t) == 0 || MarkPrintMotion.bareBlocksOut(t) == 1)
        }
        #expect(MarkPrintMotion.firstHalf(0.5) == 1 && MarkPrintMotion.secondHalf(0.5) == 0)
    }

    @Test("the timeline clamps to 0 and 1")
    func timeline() {
        let duration = MarkPrintMotion.duration
        #expect(MarkPrintMotion.duration == 1.2 && MarkPrintMotion.crossfade == 0.25)
        #expect(MarkPrintMotion.timeline(elapsed: -1, duration: duration) == 0)
        #expect(abs(MarkPrintMotion.timeline(elapsed: 0.6, duration: duration) - 0.5) < eps)
        #expect(MarkPrintMotion.timeline(elapsed: 3, duration: duration) == 1)
    }
}
