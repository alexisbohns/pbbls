import Foundation
import Testing
@testable import Pebbles

/// #1241 D5: what the intro asks of the Taptic Engine.
@Suite("Intro haptics")
struct IntroHapticsTests {
    @Test("each ticking beat plays at its time; one closer than 25 ms to the last kept is dropped")
    func floor() {
        let beats = [
            IntroBeat(key: .row(1), at: 0.05, duration: 0.28, tick: .facet),
            IntroBeat(key: .header, at: 0, duration: 0.28, tick: .light),
            IntroBeat(key: .lead, at: 0.01, duration: 0.28),
            IntroBeat(key: .row(0), at: 0.02, duration: 0.28, tick: .light)
        ]
        #expect(IntroHaptics.events(for: beats) == [IntroHapticEvent(at: 0, tick: .light),
                                                    IntroHapticEvent(at: 0.05, tick: .facet)])
    }

    @Test("every stone of a crowded month is felt: with its own tick, or in the firmer one it lands with")
    func crowdedCover() throws {
        let stones = (0..<60).map {
            IntroCoverStone(turn: (Double($0 / 2) + 1) / 32 + Double($0 % 2) / 200, intensity: $0 % 3 + 1)
        }
        let beats = IntroScore.cover(stones: stones, band: true)
        let events = IntroHaptics.events(for: beats)
        // Nothing the score ticks is lost to the floor.
        #expect(events.count == beats.filter { $0.tick != nil }.count)
        for (rank, stone) in stones.enumerated() {
            let beat = try #require(beats.first { $0.key == .stone(rank) })
            let least = IntroTick.seal(stone.intensity).intensity
            #expect(events.contains { abs($0.at - beat.at) < IntroHaptics.floor && $0.tick.intensity >= least },
                    "stone \(rank) is not felt")
        }
    }

    @Test("a swelling beat plays as a swell over its duration, never as a tick; its ticks stay ticks")
    func swells() throws {
        let beats = IntroScore.domains(shares: [1, 0.25], more: false)
        let swells = IntroHaptics.swells(for: beats)
        let gauges = try [0, 1].map { row in try #require(beats.first { $0.key == .gauge(row) }) }
        #expect(swells.map(\.at) == gauges.map(\.at))
        #expect(swells.map(\.duration) == gauges.map(\.duration))
        #expect(swells[0].swell.to > swells[1].swell.to)
        let ticks = IntroHaptics.events(for: beats).map(\.at)
        #expect(!ticks.contains(gauges[0].at))
        #expect(try ticks.contains(#require(beats.first { $0.key == .full(0) }).at))
        // A beat with nothing to swell over plays no swell.
        let still = IntroBeat(key: .gauge(0), at: 0, duration: 0, swell: IntroSwell(from: 0, to: 1, sharpness: 0))
        #expect(IntroHaptics.swells(for: [still]).isEmpty)
    }

    @Test("a swell falls silent a floor before its gauge is full, and the full tick plays at its own strength")
    func swellControl() throws {
        let beats = IntroScore.domains(shares: [0.25], more: false)
        let swell = try #require(IntroHaptics.swells(for: beats).first)
        let full = try #require(beats.first { $0.key == .full(0) })
        #expect(abs(swell.at + swell.duration - full.at) < 1e-9)
        #expect(abs(swell.duration - swell.sounding - IntroHaptics.floor) < 1e-9)
        #expect(swell.control.map { $0.at } == [0, swell.sounding, swell.duration])
        #expect(swell.control.map { $0.value } == [swell.swell.from, swell.swell.to, 1])
    }
}
