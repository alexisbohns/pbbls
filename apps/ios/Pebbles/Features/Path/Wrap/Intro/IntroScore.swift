import Foundation

/// The beats of each sequence of a month's intro (#1241 §Choreography). Pure,
/// over what the views already show after their own `lookups` filtering, so a
/// beat never names a row the page doesn't draw. The times are starting
/// values, tuned on the device (this plan's "As built"). The sections' builders
/// live in the extensions beside this file.
enum IntroScore {
    static let nameAt: TimeInterval = 0.12
    static let yearAt: TimeInterval = 0.24
    /// The first stone.
    static let landingAt: TimeInterval = 0.4
    /// From the first stone to one a whole turn after it.
    static let landingSpan: TimeInterval = 1.4
    /// The sand sets out with the first stone. It comes up slower than a stone does, so that it follows them all.
    static let sandAt: TimeInterval = landingAt
    /// The sand's whole turn: the stones' own, then what the last of it takes to come up.
    static let sandSpan: TimeInterval = CoverSweep.landing(1) + CoverSweep.rise
    /// From the sand's end, which is slow and faint, to the band.
    static let bandAfter: TimeInterval = 0.1

    /// When a sequence has landed: its latest beat's end.
    static func duration(_ beats: [IntroBeat]) -> TimeInterval {
        beats.map { $0.at + $0.duration }.max() ?? 0
    }

    /// The cover: the month's name; the stones landing round the ring, whatever the order given; the sand coming
    /// round after them; then the band, whole. An empty day has no beat: nothing shows on it.
    static func cover(stones: [IntroCoverStone], band: Bool) -> [IntroBeat] {
        var beats = [
            IntroBeat(key: .kicker, at: 0, duration: IntroMotion.rise),
            IntroBeat(key: .monthName, at: nameAt, duration: IntroMotion.rise, tick: .light),
            IntroBeat(key: .year, at: yearAt, duration: IntroMotion.rise),
            IntroBeat(key: .sand, at: sandAt, duration: sandSpan)
        ]
        beats += landing(stones)
        if band {
            beats.append(IntroBeat(key: .band, at: sandAt + sandSpan + bandAfter, duration: IntroMotion.rise,
                                   tick: .knot))
        }
        return beats
    }

    /// The stones in the order they land. Where two land closer than the haptics can tell apart, one tick says
    /// both, as firm as the firmer. A stone the phone cannot show yet has its beat, so that it never comes
    /// before its turn, and no tick.
    private static func landing(_ stones: [IntroCoverStone]) -> [IntroBeat] {
        var beats: [IntroBeat] = []
        var ticked: (index: Int, intensity: Int)?
        let origin = CoverSweep.origin(stones.map(\.turn))
        let timed = stones.enumerated()
            .map { rank, stone in
                (rank: rank, stone: stone, at: landingAt + CoverSweep.landing(stone.turn - origin))
            }
            .sorted { ($0.at, $0.rank) < ($1.at, $1.rank) }
        for (rank, stone, at) in timed {
            var tick: IntroTick?
            if stone.isSeen {
                if let last = ticked, at - beats[last.index].at < IntroHaptics.floor {
                    if stone.intensity > last.intensity {
                        beats[last.index].tick = .seal(stone.intensity)
                        ticked = (last.index, stone.intensity)
                    }
                } else {
                    tick = .seal(stone.intensity)
                    ticked = (beats.count, stone.intensity)
                }
            }
            beats.append(IntroBeat(key: .stone(rank), at: at, duration: IntroMotion.pop, tick: tick))
        }
        return beats
    }
}

/// A stone as the cover's score needs it: its share of the turn from the foot, its intensity 1…3, and whether
/// the phone can show it.
struct IntroCoverStone: Hashable, Sendable {
    let turn: Double
    let intensity: Int
    var isSeen = true
}
