import SwiftUI

/// The sand coming into sight as a clock's hand goes round: from the foot, clockwise, as the month's days lie.
/// Places are shares of a turn, 0 at the foot. Pure, for the score and the tests.
enum CoverSweep {
    /// The hand's soft edge: the sand comes out of the paper over this share of a turn.
    static let softness = 0.07
    /// Behind the foot, where the hand starts: short, or the last day's furrows would lie there empty all along.
    static let start = 0.04

    /// How far the hand has gone, past a whole turn by its soft edge, at `progress` of its beat.
    static func front(_ progress: Double) -> Double {
        IntroMotion.easeInOut(progress) * (1 + softness)
    }

    /// When, 0…1 of the hand's beat, the sand at `turn` is all there: a stone lands on raked sand.
    static func moment(_ turn: Double) -> Double {
        IntroMotion.easeInOutInverse((IntroMotion.clamp(turn) + softness) / (1 + softness))
    }

    /// Where a stone sits on the turn. In a crowded month a stone of the 1st may be pushed back over the foot,
    /// and one of the 31st past it: they still come first and last.
    static func turn(day: Int, seat: ClothSeat) -> Double {
        let middle = Double(ClothSand.monthSide) / 2
        let angle = (atan2(seat.y - middle, seat.x - middle) - .pi / 2) / (2 * .pi)
        let own = Double(day) / 32
        return IntroMotion.clamp(own + (angle - own) - (angle - own).rounded())
    }

    /// How much of the sand shows at `turn`. Before the foot it fades back, so that the start has no edge.
    static func shown(at turn: Double, front: Double) -> Double {
        let hand = IntroMotion.clamp((front - turn) / softness)
        let behind = IntroMotion.clamp((turn - 1 + start) / start) * IntroMotion.clamp(front / softness)
        return max(hand, behind)
    }

    /// Every place where `shown` bends: between two of them it is a straight line, as a gradient draws it.
    static func bends(front: Double) -> [Double] {
        // Where the hand, coming round, meets what already showed behind the foot.
        let meeting = (front / softness + (1 - start) / start) / (1 / softness + 1 / start)
        let bends = [0, front - softness, front, 1 - start, meeting, 1]
        return bends.filter { (0...1).contains($0) }.sorted()
    }
}

/// What shows of the sand: all of it, once the hand has gone round.
struct CoverSweepMask: View {
    var body: some View {
        IntroReader { reveal in
            let progress = reveal(.sand)
            if progress >= 1 {
                Rectangle()
            } else {
                let front = CoverSweep.front(progress)
                AngularGradient(
                    stops: CoverSweep.bends(front: front).map {
                        // Only its opacity counts.
                        let shown = CoverSweep.shown(at: $0, front: front)
                        return .init(color: Color.pebbles.onSurface.opacity(shown), location: $0)
                    },
                    center: .center, startAngle: .degrees(90), endAngle: .degrees(450))
            }
        }
    }
}
