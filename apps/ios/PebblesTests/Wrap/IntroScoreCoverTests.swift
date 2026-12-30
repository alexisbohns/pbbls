import Foundation
import Testing
@testable import Pebbles

/// #1241 §Choreography, the cover.
@Suite("Intro score: the cover")
struct IntroScoreCoverTests {
    private func stone(_ turn: Double, _ intensity: Int = 2, isSeen: Bool = true) -> IntroCoverStone {
        IntroCoverStone(turn: turn, intensity: intensity, isSeen: isSeen)
    }

    @Test("the name, then the sand; each stone when its place is raked, whatever the order given; then the band")
    func order() throws {
        let beats = IntroScore.cover(stones: [stone(0.9), stone(0.1), stone(0.5)], band: true)
        #expect(beats.map(\.key) == [.kicker, .monthName, .year, .sand, .stone(1), .stone(2), .stone(0), .band])
        let sand = try #require(beats.first { $0.key == .sand })
        #expect(sand.at == IntroScore.sandAt && sand.duration == IntroScore.sandSpan && sand.tick == nil)
        #expect(beats.first { $0.key == .monthName }?.tick == .light)
        for (rank, turn) in [(0, 0.9), (1, 0.1), (2, 0.5)] {
            let beat = try #require(beats.first { $0.key == .stone(rank) })
            let front = CoverSweep.front((beat.at - sand.at) / sand.duration)
            #expect(abs(CoverSweep.shown(at: turn, front: front) - 1) < 1e-9)
            // Not later than it has to be.
            #expect(abs(front - turn - CoverSweep.softness) < 1e-9)
        }
        let band = try #require(beats.last)
        #expect(band.at == IntroScore.sandAt + IntroScore.sandSpan + IntroScore.bandAfter)
        #expect(band.tick == .knot)
        #expect(IntroScore.duration(beats) == band.at + IntroMotion.rise)
    }

    @Test("without people there is no band, and the score ends with the later of the sand and the last stone")
    func noBand() {
        let early = IntroScore.cover(stones: [stone(0.2)], band: false)
        #expect(!early.contains { $0.key == .band })
        #expect(IntroScore.duration(early) == IntroScore.sandAt + IntroScore.sandSpan)
        let late = IntroScore.cover(stones: [stone(1)], band: false)
        #expect(abs(IntroScore.duration(late) - IntroScore.sandAt - IntroScore.sandSpan - IntroMotion.pop) < 1e-9)
    }

    @Test("a stone ticks by its intensity; two that land together tick once, as firm as the firmer")
    func ticks() {
        let apart = IntroScore.cover(stones: [stone(0.1, 1), stone(0.5, 3)], band: false)
        #expect(apart.compactMap(\.tick) == [.light, .seal(1), .seal(3)])
        let together = IntroScore.cover(stones: [stone(0.5, 1), stone(0.501, 3)], band: false)
        #expect(together.compactMap(\.tick) == [.light, .seal(3)])
    }

    @Test("a stone the phone cannot show yet keeps its place and does not tick")
    func unseen() {
        let beats = IntroScore.cover(stones: [stone(0.5, isSeen: false)], band: false)
        #expect(beats.contains { $0.key == .stone(0) && $0.tick == nil })
    }
}

/// The sand coming round.
@Suite("The cover's sweep")
struct CoverSweepTests {
    /// The seat of a stone at `turn` from the foot, clockwise.
    private func seat(_ turn: Double) -> ClothSeat {
        let angle = Double.pi / 2 + turn * 2 * .pi
        return ClothSeat(x: 180.5 + 131 * cos(angle), y: 180.5 + 131 * sin(angle), width: 40)
    }

    @Test("a stone's turn is read off its seat, from the foot and clockwise")
    func turns() {
        #expect(abs(CoverSweep.turn(day: 8, seat: seat(0.25)) - 0.25) < 1e-9)
        #expect(abs(CoverSweep.turn(day: 24, seat: seat(0.75)) - 0.75) < 1e-9)
        #expect(abs(CoverSweep.turn(day: 17, seat: seat(0.5)) - 0.5) < 1e-9)
    }

    @Test("pushed over the foot by its neighbours, the 1st still comes first and the 31st last")
    func overTheFoot() {
        #expect(CoverSweep.turn(day: 1, seat: seat(0.99)) == 0)
        #expect(CoverSweep.turn(day: 31, seat: seat(0.01)) == 1)
    }

    @Test("nothing shows before the hand starts, and everything once it is round")
    func ends() {
        for turn in stride(from: 0, through: 1, by: 0.05) {
            #expect(CoverSweep.shown(at: turn, front: CoverSweep.front(0)) == 0)
            #expect(CoverSweep.shown(at: turn, front: CoverSweep.front(1)) == 1)
        }
    }

    @Test("what is raked stays, and the foot has no edge", arguments: [0.05, 0.3, 0.6, 0.95, 1.03])
    func soft(front: Double) {
        #expect(CoverSweep.shown(at: 0, front: front) == CoverSweep.shown(at: 1, front: front))
        for turn in stride(from: 0, through: 1, by: 0.01) {
            #expect(CoverSweep.shown(at: turn, front: front + 0.01) >= CoverSweep.shown(at: turn, front: front))
        }
    }

    @Test("between two bends it is a straight line, as the gradient draws it", arguments: [0.03, 0.4, 0.97, 1.05])
    func bends(front: Double) {
        let bends = CoverSweep.bends(front: front)
        #expect(bends.first == 0 && bends.last == 1)
        for (from, to) in zip(bends, bends.dropFirst()) where to > from {
            let ends = (CoverSweep.shown(at: from, front: front), CoverSweep.shown(at: to, front: front))
            let middle = CoverSweep.shown(at: (from + to) / 2, front: front)
            #expect(abs(middle - (ends.0 + ends.1) / 2) < 1e-9)
        }
    }
}
