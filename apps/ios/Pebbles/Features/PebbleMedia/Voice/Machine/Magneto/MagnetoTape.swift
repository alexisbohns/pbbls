import SwiftUI

/// How much tape sits on each reel of the magnéto, and how far the reels have
/// turned. Pure geometry: the skin reads a snapshot, this answers in points.
///
/// A pack's area, not its radius, is proportional to the seconds on it, so the
/// radius runs from the bare hub (0 s) to the full reel (a whole minute) along
/// a square root.
enum MagnetoTape {
    static let hubRadius: CGFloat = 15
    static let fullRadius: CGFloat = 40

    /// The take's cap, in seconds (`VoiceLimits.maxMs`).
    private static let fullSeconds = TimeInterval(VoiceLimits.maxMs) / 1_000
    /// The reels' turn, in degrees per second of elapsed time.
    private static let degreesPerSecond = 120.0

    /// Radius of a pack holding `seconds` of tape; clamped to 0...60 s.
    static func packRadius(seconds: TimeInterval) -> CGFloat {
        let share = CGFloat(min(max(seconds, 0), fullSeconds) / fullSeconds)
        let bare = hubRadius * hubRadius
        let full = fullRadius * fullRadius
        return (bare + share * (full - bare)).squareRoot()
    }

    /// Recording: the supply holds what is left of the minute, the take-up what
    /// is recorded. With a voice: the supply holds what is left to play, the
    /// take-up what has played. Empty: a full minute on the supply.
    static func reels(_ s: VoiceMachineSnapshot) -> (supply: CGFloat, takeUp: CGFloat) {
        if s.phase == .recording {
            return (packRadius(seconds: fullSeconds - s.elapsed), packRadius(seconds: s.elapsed))
        }
        if s.phase == .empty || s.duration <= 0 {
            return (packRadius(seconds: fullSeconds), packRadius(seconds: 0))
        }
        return (packRadius(seconds: s.duration - s.elapsed), packRadius(seconds: s.elapsed))
    }

    /// A pure function of position: the reels sit at 120 degrees per second of
    /// elapsed time in every phase, so pausing holds the angle. Reduce Motion keeps them still.
    static func angle(_ s: VoiceMachineSnapshot, reduceMotion: Bool) -> Angle {
        guard !reduceMotion else { return .zero }
        return .degrees(s.elapsed * degreesPerSecond)
    }
}
