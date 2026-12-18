import Foundation

/// The mark's print (part C2, Decision 8): one linear 0 to 1 over 1.2 s,
/// read through three windows, so every part reads the same clock. `swap`
/// runs over 0–0.3 (the unsealed object crossfades into the chosen model,
/// drawn with its mark absent), `mark` over 0–1 across 0.3–0.8 of the
/// timeline (the pebble's mark lands, pressed at 0.6), `blocks` over 0.6–1
/// (the bare page's blocks give way to the pebble's). Reduce Motion, or an
/// object taller than the view, plays one 0.25 s crossfade instead.
enum MarkPrintMotion {
    static let duration: TimeInterval = 1.2
    static let crossfade: TimeInterval = 0.25
    /// The mark presses into the object here, on the timeline: the haptic.
    static let pressAt = 0.6

    private static let swapEnd = 0.3
    private static let markStart = 0.3
    private static let markEnd = 0.8
    private static let blocksStart = 0.6

    static func swap(_ t: Double) -> Double { ramp(t, from: 0, to: swapEnd) }
    /// The mark's landing, fed to `MomentObjectContext.markLanding`; `mark(pressAt)`
    /// is `PebbleMarkLanding.pressAt`, so the press lands on the haptic.
    static func mark(_ t: Double) -> Double { ramp(t, from: markStart, to: markEnd) }
    static func blocks(_ t: Double) -> Double { ramp(t, from: blocksStart, to: 1) }

    /// The timeline for `elapsed` seconds of a print (or a crossfade) `duration` long.
    static func timeline(elapsed: TimeInterval, duration: TimeInterval) -> Double {
        min(max(elapsed / duration, 0), 1)
    }

    private static func ramp(_ x: Double, from start: Double, to end: Double) -> Double {
        min(max((x - start) / (end - start), 0), 1)
    }
}
