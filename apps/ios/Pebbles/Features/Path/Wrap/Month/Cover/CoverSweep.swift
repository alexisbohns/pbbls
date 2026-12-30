import SwiftUI

/// The month's stones land one after the other, clockwise as its days lie, and the sand follows them round.
/// It starts by the first stone, which has the eye, and comes up slowly out of the paper: no edge of it, where
/// it starts or where it goes, may be seen. Places are shares of a turn. Pure, for the score and the tests.
enum CoverSweep {
    /// The hand's soft edge: the sand comes up over this share of a turn.
    static let softness = 0.24
    /// Where the hand starts, the sand thins out to nothing over this share, until the hand has come round to it.
    static let taper = 0.18
    /// How far before the first stone the hand starts.
    static let before = 0.05

    /// Where the hand starts, in turns from the foot: it can be a little before it.
    static func origin(_ turns: [Double]) -> Double {
        (turns.min() ?? 0) - before
    }

    /// How far the hand has gone at `progress` of its beat: a whole turn, then over its own start. Half eased:
    /// it is under way at once, or the sand would seem to come late.
    static func front(_ progress: Double) -> Double {
        let progress = IntroMotion.clamp(progress)
        return (IntroMotion.easeInOut(progress) + progress) / 2 * (1 + taper + softness)
    }

    /// When, 0…1 of the stones' time, the one at `turn` lands: the first at once, the others at the pace of a
    /// whole turn, however late in the month it was. Faster or slower, the sand could overtake them.
    static func landing(_ turn: Double, first: Double) -> Double {
        IntroMotion.easeInOutInverse(turn - first)
    }

    /// Where a stone sits on the turn. In a crowded month a stone of the 1st may be pushed back over the foot,
    /// and one of the 31st past it: they still come first and last.
    static func turn(day: Int, seat: ClothSeat) -> Double {
        let middle = Double(ClothSand.monthSide) / 2
        let angle = (atan2(seat.y - middle, seat.x - middle) - .pi / 2) / (2 * .pi)
        let own = Double(day) / 32
        return IntroMotion.clamp(own + (angle - own) - (angle - own).rounded())
    }

    /// How much of the sand shows at `place`, a share of the turn from where the hand started.
    static func shown(at place: Double, front: Double) -> Double {
        let hand = min((front - place) / softness, place / taper)
        let again = (front - 1 - place) / softness
        let shown = IntroMotion.clamp(max(hand, again))
        // Eased at both ends, or the eye finds the line where a straight slope begins.
        return shown * shown * (3 - 2 * shown)
    }
}

/// What shows of the sand: all of it, once the hand has gone round. `origin` is `CoverSweep.origin`.
struct CoverSweepMask: View {
    let origin: Double

    private static let steps = 72

    var body: some View {
        IntroReader { reveal in
            let progress = reveal(.sand)
            if progress >= 1 {
                Rectangle()
            } else {
                let front = CoverSweep.front(progress)
                let start = 90 + origin * 360
                AngularGradient(
                    stops: (0...Self.steps).map {
                        let place = Double($0) / Double(Self.steps)
                        // Only its opacity counts.
                        let shown = CoverSweep.shown(at: place, front: front)
                        return .init(color: Color.pebbles.onSurface.opacity(shown), location: place)
                    },
                    center: .center, startAngle: .degrees(start), endAngle: .degrees(start + 360))
            }
        }
    }
}
