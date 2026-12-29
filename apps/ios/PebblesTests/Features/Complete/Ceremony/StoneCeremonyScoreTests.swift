import Foundation
import Testing
@testable import Pebbles

@Suite("Stone ceremony haptic score")
struct StoneCeremonyScoreTests {
    private func timeline(_ valence: Valence, mode: StoneCeremonyMode = .full) -> StoneCeremonyTimeline {
        StoneCeremonyTimeline(valence: valence, mode: mode)
    }

    private func expectEvent(_ event: IntroHapticEvent, _ at: Double, _ intensity: Float, _ sharpness: Float) {
        #expect(abs(event.at - at) < 1e-9)
        #expect(abs(event.tick.intensity - intensity) < 1e-6)
        #expect(abs(event.tick.sharpness - sharpness) < 1e-6)
    }

    @Test func thudAndEcho() {
        let t = timeline(.neutralMedium)
        let events = StoneCeremonyScore.act1(t, hapticsOn: true)
        #expect(events.count == 2)
        expectEvent(events[0], t.contact, 0.75, 0.45)
        expectEvent(events[1], t.contact + 0.070, 0.2625, 0.35)
    }

    @Test func byValence() {
        let lava = StoneCeremonyScore.act1(timeline(.lowlightSmall), hapticsOn: true)
        let gem = StoneCeremonyScore.act1(timeline(.highlightLarge), hapticsOn: true)
        expectEvent(lava[0], timeline(.lowlightSmall).contact, 0.55, 0.25)
        expectEvent(gem[0], timeline(.highlightLarge).contact, 0.95, 0.80)
    }

    @Test func neverBeforeContact() {
        for valence in Valence.allCases {
            for mode in [StoneCeremonyMode.full, .reducedMotion, .lowPower] {
                let t = timeline(valence, mode: mode)
                let act1 = StoneCeremonyScore.act1(t, hapticsOn: true)
                guard let first = act1.first else { continue }
                #expect(first.at >= t.contact)
            }
        }
    }

    @Test func act2() {
        let medium = StoneCeremonyScore.act2(timeline(.neutralMedium), hapticsOn: true)
        #expect(medium.count == 2)
        expectEvent(medium[0], 0, 0.30, 0.45)
        expectEvent(medium[1], 0.38, 0.55, 0.50)
        let small = StoneCeremonyScore.act2(timeline(.neutralSmall), hapticsOn: true)
        let large = StoneCeremonyScore.act2(timeline(.neutralLarge), hapticsOn: true)
        #expect(abs(small[1].tick.intensity - 0.45) < 1e-6)
        #expect(abs(large[1].tick.intensity - 0.65) < 1e-6)
    }

    @Test func silent() {
        let quiet = timeline(.lowlightLarge)
        #expect(StoneCeremonyScore.act1(quiet, hapticsOn: true).isEmpty)
        #expect(StoneCeremonyScore.act2(quiet, hapticsOn: true).isEmpty)
        let river = timeline(.neutralMedium)
        #expect(StoneCeremonyScore.act1(river, hapticsOn: false).isEmpty)
        #expect(StoneCeremonyScore.act2(river, hapticsOn: false).isEmpty)
    }

    @Test func calmModes() {
        let reduced = timeline(.neutralMedium, mode: .reducedMotion)
        let act1 = StoneCeremonyScore.act1(reduced, hapticsOn: true)
        #expect(act1.count == 1)
        expectEvent(act1[0], 0.25, 0.50, 0.40)
        let act2 = StoneCeremonyScore.act2(reduced, hapticsOn: true)
        #expect(act2.count == 1)
        expectEvent(act2[0], 0, 0.30, 0.45)
        let low = StoneCeremonyScore.act1(timeline(.neutralMedium, mode: .lowPower), hapticsOn: true)
        #expect(low.count == 1)
        expectEvent(low[0], 0.20, 0.50, 0.40)
    }

    // MARK: - A birth

    private func birth(_ valence: Valence, _ clock: StoneBirthClock) -> StoneCeremonyTimeline {
        StoneCeremonyTimeline(valence: valence, mode: .full, birth: clock.ends)
    }

    /// The clocks of the package's golden births.
    private func clocks() throws -> [StoneBirthClock] {
        try StoneGolden.births().map(\.clock).map { clock in
            func seconds(_ name: String) throws -> Double { try #require(clock[name] as? Double) }
            // A golden stroke also says where on the course it runs.
            let strokes = try #require(clock["strokes"] as? [[Double]])
                .map { StoneBirthStroke(at: $0[0], lasts: $0[1]) }
            return StoneBirthClock(
                strokes: strokes, begins: try seconds("begins"), closes: try seconds("closes"),
                ends: try seconds("ends"), shocks: try #require(clock["shocks"] as? [Double]),
                pressure: try #require(clock["pressure"] as? [Double]))
        }
    }

    @Test("one grain for the sign, as long as the cut and never silent before its end")
    func oneGrainForTheSign() throws {
        for clock in try clocks() where !clock.strokes.isEmpty {
            let t = birth(.highlightMedium, clock)
            let grain = try #require(StoneCeremonyScore.grain(t, clock: clock, hapticsOn: true))
            #expect(abs(grain.at - t.contact - clock.begins) < 1e-9)
            #expect(abs(grain.lasts - (clock.closes - clock.begins)) < 1e-9)
            #expect(grain.strength.allSatisfy { $0 > 0.1 && $0 <= 1 })
            let events = StoneCeremonyScore.act1(t, clock: clock, hapticsOn: true)
            let last = try #require(events.last { $0.tick.sharpness == 0.60 })
            expectEvent(last, t.contact + clock.closes + 0.12, 0.45, 0.60)
            #expect(events.filter { $0.tick.sharpness == 0.85 }.count <= clock.strokes.count)
        }
    }

    @Test("no two events blur into one, and they come in order")
    func floor() throws {
        for clock in try clocks() {
            let events = StoneCeremonyScore.act1(birth(.highlightSmall, clock), clock: clock, hapticsOn: true)
            for (one, next) in zip(events, events.dropFirst()) {
                #expect(next.at - one.at >= IntroHaptics.floor - 1e-9)
            }
        }
    }

    @Test("a stone with no sign has no tool")
    func noSignNoTicks() throws {
        for clock in try clocks() where clock.strokes.isEmpty {
            let t = birth(.neutralMedium, clock)
            #expect(StoneCeremonyScore.grain(t, clock: clock, hapticsOn: true) == nil)
            #expect(StoneCeremonyScore.act1(t, clock: clock, hapticsOn: true).count == 2 + clock.shocks.count)
        }
    }

    @Test("a quiet stone, haptics off and the calm modes feel no tool")
    func quietIsSilent() throws {
        let clock = try #require(try clocks().first { !$0.strokes.isEmpty })
        let quiet = birth(.lowlightLarge, clock)
        #expect(StoneCeremonyScore.act1(quiet, clock: clock, hapticsOn: true).isEmpty)
        #expect(StoneCeremonyScore.grain(quiet, clock: clock, hapticsOn: true) == nil)
        #expect(StoneCeremonyScore.grain(birth(.neutralMedium, clock), clock: clock, hapticsOn: false) == nil)
        let calm = timeline(.neutralMedium, mode: .reducedMotion)
        #expect(StoneCeremonyScore.grain(calm, clock: clock, hapticsOn: true) == nil)
        #expect(StoneCeremonyScore.act1(calm, clock: clock, hapticsOn: true).count == 1)
    }

    @Test("the break is felt as the stone gives way, a shard lighter than the crack")
    func theBreakIsFelt() {
        let clock = StoneBirthClock(strokes: [], begins: 1, closes: 1, ends: 6, shocks: [1.2, 1.6], pressure: [])
        let t = birth(.lowlightMedium, clock)
        let events = StoneCeremonyScore.act1(t, clock: clock, hapticsOn: true)
        #expect(events.count == 4)
        expectEvent(events[2], t.contact + 1.2, 0.60, 0.70)
        expectEvent(events[3], t.contact + 1.6, 0.20, 0.40)
    }

    @Test("the grain is a pattern Core Haptics takes")
    func grainPattern() throws {
        let clock = try #require(try clocks().first { !$0.strokes.isEmpty })
        let t = birth(.highlightMedium, clock)
        let grain = try #require(StoneCeremonyScore.grain(t, clock: clock, hapticsOn: true))
        let pattern = try StoneCeremonyHaptics.pattern(grain)
        #expect(abs(pattern.duration - grain.at - grain.lasts) < 0.05)
    }

    @Test func pattern() throws {
        let events = StoneCeremonyScore.act1(timeline(.neutralMedium), hapticsOn: true)
        let pattern = try StoneCeremonyHaptics.pattern(events)
        #expect(abs(pattern.duration - events[events.count - 1].at) < 0.05)
    }
}
