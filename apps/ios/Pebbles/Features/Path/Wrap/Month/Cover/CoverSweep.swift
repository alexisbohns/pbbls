import SwiftUI

/// The month's stones land one after the other, clockwise as its days lie, and the sand follows them round at
/// their own pace, so that it never overtakes one nor falls behind. It starts by the first stone, which has the
/// eye, and comes up softly out of the paper: no edge of it, where it starts or where it goes, may be seen.
/// Places are shares of a turn from where the sand starts. Pure, for the score and the tests.
enum CoverSweep {
    /// How long the sand takes to come up at a place. The stones run on meanwhile, which makes its edge soft.
    static let rise: TimeInterval = 0.35
    /// Where it starts, the sand thins out to nothing over this share, until it has come round to it.
    static let taper = 0.3
    /// How far before the first stone it starts.
    static let before = 0.05

    /// Where the sand starts, in turns from the foot: it can be a little before it.
    static func origin(_ turns: [Double]) -> Double {
        (turns.min() ?? 0) - before
    }

    /// When, in seconds from the first stone, one at `place` lands: at the pace of a whole turn, however late in
    /// the month the first was.
    static func landing(_ place: Double) -> TimeInterval {
        IntroScore.landingSpan * IntroMotion.easeInOutInverse(min(place, 1) - before)
    }

    /// Where a stone sits on the turn. In a crowded month a stone of the 1st may be pushed back over the foot,
    /// and one of the 31st past it: they still come first and last.
    static func turn(day: Int, seat: ClothSeat) -> Double {
        let middle = Double(ClothSand.monthSide) / 2
        let angle = (atan2(seat.y - middle, seat.x - middle) - .pi / 2) / (2 * .pi)
        let own = Double(day) / 32
        return IntroMotion.clamp(own + (angle - own) - (angle - own).rounded())
    }

    /// How much of the sand shows at `place`, `elapsed` seconds after it set out.
    static func shown(at place: Double, elapsed: TimeInterval) -> Double {
        // Where the sand ends is where it started: what comes up there fills the start in.
        let end = risen(at: 1, elapsed: elapsed)
        let shown = min(risen(at: place, elapsed: elapsed), place / taper + end, 1)
        // Eased at both ends, or the eye finds the line where a straight slope begins.
        return shown * shown * (3 - 2 * shown)
    }

    private static func risen(at place: Double, elapsed: TimeInterval) -> Double {
        IntroMotion.clamp((elapsed - landing(place)) / rise)
    }
}

/// What shows of the sand: all of it, once it has gone round. `origin` is `CoverSweep.origin`.
struct CoverSweepMask: View {
    let origin: Double

    private static let steps = 72

    var body: some View {
        IntroReader { reveal in
            let progress = reveal(.sand)
            if progress >= 1 {
                Rectangle()
            } else {
                let elapsed = progress * IntroScore.sandSpan
                let start = 90 + origin * 360
                AngularGradient(
                    stops: (0...Self.steps).map {
                        let place = Double($0) / Double(Self.steps)
                        // Only its opacity counts.
                        let shown = CoverSweep.shown(at: place, elapsed: elapsed)
                        return .init(color: Color.pebbles.onSurface.opacity(shown), location: place)
                    },
                    center: .center, startAngle: .degrees(start), endAngle: .degrees(start + 360))
            }
        }
    }
}
