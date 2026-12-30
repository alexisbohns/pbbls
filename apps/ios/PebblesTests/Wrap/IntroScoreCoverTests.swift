import Foundation
import Testing
@testable import Pebbles

/// #1241 §Choreography, the cover.
@Suite("Intro score: the cover")
struct IntroScoreCoverTests {
    private func stone(_ turn: Double, _ intensity: Int = 2, isSeen: Bool = true) -> IntroCoverStone {
        IntroCoverStone(turn: turn, intensity: intensity, isSeen: isSeen)
    }

    @Test("the name; the stones round the ring, whatever the order given; the sand after them; then the band")
    func order() throws {
        let beats = IntroScore.cover(stones: [stone(0.9), stone(0.1), stone(0.5)], band: true)
        #expect(beats.map(\.key) == [.kicker, .monthName, .year, .sand, .stone(1), .stone(2), .stone(0), .band])
        let sand = try #require(beats.first { $0.key == .sand })
        #expect(sand.at == IntroScore.sandAt && sand.duration == IntroScore.sandSpan && sand.tick == nil)
        #expect(beats.first { $0.key == .monthName }?.tick == .light)
        #expect(beats.first { $0.key == .stone(1) }?.at == IntroScore.landingAt)
        let band = try #require(beats.last)
        #expect(band.at == IntroScore.sandAt + IntroScore.sandSpan + IntroScore.bandAfter)
        #expect(band.tick == .knot)
        #expect(IntroScore.duration(beats) == band.at + IntroMotion.rise)
    }

    @Test("every stone has landed before the sand shows at its place", arguments: [
        [0.5], [1.0], [0, 1], [0.03, 0.2, 0.21, 0.6, 0.97], [0.7, 0.72, 0.9, 1]
    ])
    func stonesLead(turns: [Double]) {
        let beats = IntroScore.cover(stones: turns.map { stone($0) }, band: false)
        let origin = CoverSweep.origin(turns)
        for (rank, turn) in turns.enumerated() {
            guard let at = beats.first(where: { $0.key == .stone(rank) })?.at else {
                Issue.record("no beat for \(turn)")
                continue
            }
            #expect(CoverSweep.shown(at: min(turn - origin, 1), elapsed: at - IntroScore.sandAt) < 1e-9)
        }
    }

    @Test("the sand shows soon after the first stone")
    func soon() {
        let elapsed = IntroScore.landingAt + 0.4 - IntroScore.sandAt
        let brightest = stride(from: 0, through: 1, by: 0.01)
            .map { CoverSweep.shown(at: $0, elapsed: elapsed) }.max() ?? 0
        #expect(brightest > 0.25)
    }

    @Test("the sand is done with the last stone of a full month, or it would have the eye again")
    func endsTogether() throws {
        let beats = IntroScore.cover(stones: (1...31).map { stone(Double($0) / 32) }, band: false)
        let last = try #require(beats.filter { $0.key != .sand }.map(\.at).max())
        #expect(IntroScore.sandAt + IntroScore.sandSpan - last < 0.4)
    }

    @Test("without people there is no band, and the score ends with the sand")
    func noBand() {
        for turn in [0.2, 1] {
            let beats = IntroScore.cover(stones: [stone(turn)], band: false)
            #expect(!beats.contains { $0.key == .band })
            #expect(IntroScore.duration(beats) == IntroScore.sandAt + IntroScore.sandSpan)
        }
    }

    @Test("a stone ticks by its intensity; two that land together tick once, as firm as the firmer")
    func ticks() {
        let apart = IntroScore.cover(stones: [stone(0.1, 1), stone(0.5, 3)], band: false)
        #expect(apart.compactMap(\.tick) == [.light, .seal(1), .seal(3)])
        let together = IntroScore.cover(stones: [stone(0.1, 2), stone(0.5, 1), stone(0.501, 3)], band: false)
        #expect(together.compactMap(\.tick) == [.light, .seal(2), .seal(3)])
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

    @Test("nothing shows before the sand sets out, and everything once it is round")
    func ends() {
        for turn in stride(from: 0, through: 1, by: 0.05) {
            #expect(CoverSweep.shown(at: turn, elapsed: 0) == 0)
            #expect(abs(CoverSweep.shown(at: turn, elapsed: IntroScore.sandSpan) - 1) < 1e-9)
        }
    }

    @Test("what is raked stays, and nowhere does it have an edge")
    func soft() {
        for elapsed in stride(from: 0, through: IntroScore.sandSpan, by: 0.02) {
            // The two sides of the start are one place.
            #expect(abs(CoverSweep.shown(at: 0, elapsed: elapsed) - CoverSweep.shown(at: 1, elapsed: elapsed)) < 1e-9)
            for place in stride(from: 0, to: 1, by: 0.01) {
                let shown = CoverSweep.shown(at: place, elapsed: elapsed)
                #expect(CoverSweep.shown(at: place, elapsed: elapsed + 0.01) >= shown)
                // A hundredth of a turn is 8 points along the ring.
                #expect(abs(CoverSweep.shown(at: place + 0.01, elapsed: elapsed) - shown) < 0.09)
            }
        }
    }

    @Test("the sand starts just before the first stone")
    func origin() {
        #expect(CoverSweep.origin([0.6, 0.4]) == 0.4 - CoverSweep.before)
        #expect(CoverSweep.origin([]) == -CoverSweep.before)
    }
}
