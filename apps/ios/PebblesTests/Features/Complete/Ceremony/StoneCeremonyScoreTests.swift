import Foundation
import Testing
@testable import Pebbles

@Suite("Stone ceremony haptic score")
struct StoneCeremonyScoreTests {
    private func timeline(_ valence: Valence, mode: StoneCeremonyMode = .full,
                          birth: Double? = nil) -> StoneCeremonyTimeline {
        StoneCeremonyTimeline(valence: valence, mode: mode, birth: birth)
    }

    private func expectTap(_ tap: StoneBirthFeel.Tap, _ at: Double, _ force: Float, _ edge: Float) {
        #expect(abs(tap.at - at) < 1e-9)
        #expect(abs(tap.force - force) < 1e-6)
        #expect(abs(tap.edge - edge) < 1e-6)
    }

    @Test("the stone lands with its weight")
    func landing() {
        let t = timeline(.neutralMedium)
        let score = StoneCeremonyScore.act1(t, hapticsOn: true)
        #expect(score.taps.count == 2 && score.hums.count == 1)
        expectTap(score.taps[0], t.contact, 0.90, 0.45)
        expectTap(score.taps[1], t.contact + 0.070, 0.405, 0.35)
        #expect(score.hums[0].at == t.contact && score.hums[0].force.last == 0)
    }

    @Test func byValence() {
        let small = timeline(.lowlightSmall), large = timeline(.highlightLarge)
        expectTap(StoneCeremonyScore.act1(small, hapticsOn: true).taps[0], small.contact, 0.80, 0.25)
        expectTap(StoneCeremonyScore.act1(large, hapticsOn: true).taps[0], large.contact, 1.00, 0.80)
    }

    @Test("every moment is felt, the hard ones as much, and never before the contact", arguments: Valence.allCases)
    func everyMoment(_ valence: Valence) throws {
        let feel = StoneBirthFeel(taps: [.init(at: 1, force: 1, edge: 1)],
                                  hums: [.init(at: 1, lasts: 2, force: [0.5, 0.7], edge: 0.5)])
        for mode in [StoneCeremonyMode.full, .reducedMotion, .lowPower] {
            let t = timeline(valence, mode: mode, birth: 5)
            let score = StoneCeremonyScore.act1(t, feel: feel, hapticsOn: true)
            #expect(try #require(score.taps.first).at >= t.contact)
            #expect(!StoneCeremonyScore.act2(t, hapticsOn: true).isEmpty)
            guard mode == .full else {
                #expect(score.taps.count == 1 && score.hums.isEmpty)
                continue
            }
            expectTap(try #require(score.taps.last), t.contact + 1.03, 1, 1)
            let begins = t.contact + StoneCeremonyScore.imageDelay
            #expect(score.hums.last == .init(at: begins + 1, lasts: 2, force: [0.5, 0.7], edge: 0.5))
        }
    }

    @Test func act2() {
        let medium = StoneCeremonyScore.act2(timeline(.neutralMedium), hapticsOn: true).taps
        #expect(medium.count == 2)
        expectTap(medium[0], 0, 0.45, 0.45)
        expectTap(medium[1], 0.38, 0.80, 0.50)
        #expect(StoneCeremonyScore.act2(timeline(.neutralSmall), hapticsOn: true).taps[1].force == 0.70)
        #expect(StoneCeremonyScore.act2(timeline(.neutralLarge), hapticsOn: true).taps[1].force == 0.90)
    }

    @Test("haptics off plays nothing")
    func silent() {
        let feel = StoneBirthFeel(taps: [.init(at: 1, force: 1, edge: 1)], hums: [])
        #expect(StoneCeremonyScore.act1(timeline(.neutralMedium, birth: 5), feel: feel, hapticsOn: false).isEmpty)
        #expect(StoneCeremonyScore.act2(timeline(.neutralMedium), hapticsOn: false).isEmpty)
    }

    @Test("a late start keeps the time of what is to come, and plays at once what is due")
    func lateStart() {
        let score = StoneBirthFeel(taps: [.init(at: 0, force: 1, edge: 1), .init(at: 1, force: 1, edge: 1)],
                                   hums: [.init(at: 2, lasts: 1, force: [1, 1], edge: 0)]).from(0.25)
        #expect(score.taps.map(\.at) == [0, 0.75] && score.hums[0].at == 1.75 && score.hums[0].lasts == 1)
    }

    @Test("a stone set down finished has nothing but its landing")
    func noBirth() {
        let feel = StoneBirthFeel(taps: [.init(at: 1, force: 1, edge: 1)], hums: [])
        #expect(StoneCeremonyScore.act1(timeline(.neutralMedium), feel: feel, hapticsOn: true).taps.count == 2)
    }

    @Test("what the package makes felt is what Core Haptics takes, for every golden birth")
    func patterns() throws {
        let script = try StoneScript(bundle: .main)
        for birth in try StoneGolden.births() {
            let job = StoneJob(inputs: birth.inputs, density: 3, night: false)
            let feel = try script.birthSheet(job, holdsShape: { _ in false }, holdsSign: { _ in false }).birth.feel
            let clock = try #require(birth.clock["ends"] as? Double)
            let t = timeline(.lowlightLarge, birth: clock)
            let score = StoneCeremonyScore.act1(t, feel: feel, hapticsOn: true)
            for (one, next) in zip(score.taps, score.taps.dropFirst()) {
                #expect(next.at - one.at >= IntroHaptics.floor)
            }
            let last = try #require(score.taps.last)
            #expect(abs(try StoneCeremonyHaptics.pattern(score.taps).duration - last.at) < 0.05)
            for hum in score.hums {
                #expect(abs(try StoneCeremonyHaptics.pattern(hum).duration - hum.at - hum.lasts) < 0.05)
            }
        }
    }
}
