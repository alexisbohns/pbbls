import Foundation

/// Evens out the loudness a skin draws: it jumps up quickly and settles back
/// slowly, so a needle or a bar follows speech without flickering.
struct VoiceLevelSmoother {
    /// Share of the gap closed per frame when the level is rising.
    static let attack = 0.5
    /// Share of the gap closed per frame when the level is falling.
    static let release = 0.15

    private(set) var value: Double

    init(value: Double = 0) {
        self.value = value
    }

    /// One frame toward `target` (0...1); returns the smoothed level.
    mutating func step(toward target: Double) -> Double {
        let rate = target > value ? Self.attack : Self.release
        value += (target - value) * rate
        return value
    }
}
