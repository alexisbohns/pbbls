import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

private func close(_ a: Double, _ b: Double) -> Bool { abs(a - b) < 0.0005 }

@Suite("Stone ceremony timeline and layout")
struct StoneCeremonyTimelineTests {
    @Test func riverMedium() {
        let t = StoneCeremonyTimeline(valence: .neutralMedium, mode: .full)
        #expect(close(t.contact, 0.32)); #expect(close(t.rested, 0.84))
        #expect(close(t.nameIn, 0.94)); #expect(close(t.karmaIn, 1.03)); #expect(close(t.continueIn, 1.10))
        #expect(close(t.pause, 1.40))
        #expect(close(t.landing, 0.38)); #expect(close(t.dayIn(1), 0.43)); #expect(close(t.dayIn(3), 0.55))
        #expect(close(t.rowIn(0), 0.58)); #expect(close(t.rowIn(3), 0.76))
        #expect(close(t.actionsIn, 0.86)); #expect(close(t.settled, 1.16)) // spec: Act 2 about 1.2 s
        #expect(close(t.still, 1.465)); #expect(t.tempo == 1)
    }

    /// The success step shows the finished stone: no carve to wait for, and no spark to close one.
    @Test func neverCarves() {
        let lava = StoneCeremonyTimeline(valence: .lowlightMedium, mode: .full)
        #expect(close(lava.contact, 0.42)); #expect(close(lava.pause, 1.50))
        let gem = StoneCeremonyTimeline(valence: .highlightMedium, mode: .full)
        #expect(close(gem.contact, 0.28)); #expect(close(gem.pause, 1.36))
        for time in stride(from: 0, through: gem.pause, by: 0.02) {
            #expect(gem.act1(at: time, heroReach: [2, 2]).press.sparkAlpha == 0)
        }
        #expect(StoneCeremonyScore.act1(gem, hapticsOn: true).taps.count == 2)
        // the landing spark ends at landing + 0.30 + 0.76 = 1.44, before the second wave's 1.465
        #expect(close(gem.still, 1.465)); #expect(gem.still >= gem.settled)
    }

    // MARK: - A birth

    @Test("the sign sets the length: the words keep their distances from the stone's end")
    func theSignSetsTheLength() {
        let t = StoneCeremonyTimeline(valence: .highlightMedium, mode: .full, birth: 8.2)
        #expect(close(t.contact, 0.28)); #expect(close(t.rested, 8.48)); #expect(close(t.pause, 9.04))
        let without = StoneCeremonyTimeline(valence: .highlightMedium, mode: .full)
        for beat in [\StoneCeremonyTimeline.nameIn, \.karmaIn, \.continueIn, \.pause] {
            #expect(close(t[keyPath: beat] - t.rested, without[keyPath: beat] - without.rested))
        }
        #expect(close(t.still, without.still))
        #expect(t.withoutBirth == without)
    }

    @Test("a quiet stone is set down more slowly, and cut at the one pace")
    func quietKeepsThePace() {
        let t = StoneCeremonyTimeline(valence: .lowlightLarge, mode: .full, birth: 6)
        #expect(close(t.contact, 0.525)); #expect(close(t.rested, 6.525)); #expect(close(t.nameIn, 6.65))
    }

    @Test("the calm modes play none", arguments: [StoneCeremonyMode.reducedMotion, .lowPower])
    func calmModesPlayNone(mode: StoneCeremonyMode) {
        #expect(StoneCeremonyTimeline(valence: .highlightMedium, mode: mode, birth: 8.2)
            == StoneCeremonyTimeline(valence: .highlightMedium, mode: mode))
    }

    @Test func reduceMotionStillLands() {
        let t = StoneCeremonyTimeline(valence: .highlightMedium, mode: .reducedMotion)
        var ceremony = StoneCeremony(timeline: t, markedDay: 2, heroReach: [],
                                     start: Date(timeIntervalSinceReferenceDate: 0))
        let atPause = Date(timeIntervalSinceReferenceDate: t.pause)
        ceremony.tick(at: atPause)
        #expect(ceremony.frame(at: atPause).stoneOpacity == 1)
        let flying = ceremony.tapContinue(at: atPause)
        #expect(flying)
        let landed = atPause.addingTimeInterval(t.still)
        ceremony.tick(at: landed)
        #expect(ceremony.phase == .settled)
        #expect(ceremony.frame(at: landed).cellStoneOpacity == 1)
        #expect(ceremony.frame(at: landed).stoneOpacity == 0)
    }

    @Test func quietIsSlower() {
        let q = StoneCeremonyTimeline(valence: .lowlightLarge, mode: .full)
        let n = StoneCeremonyTimeline(size: .large, polarity: .lowlight, quiet: false, mode: .full)
        #expect(q.tempo == 1.25); #expect(n.tempo == 1)
        #expect(close(q.contact, n.contact * 1.25)); #expect(close(q.rested, n.rested * 1.25))
        #expect(close(q.nameIn, n.nameIn * 1.25))
        #expect(close(q.karmaIn, n.karmaIn * 1.25)); #expect(close(q.continueIn, n.continueIn * 1.25))
        #expect(close(q.pause, n.pause * 1.25)); #expect(close(q.landing, n.landing * 1.25))
        #expect(close(q.actionsIn, n.actionsIn * 1.25)); #expect(close(q.settled, n.settled * 1.25))
        #expect(close(q.still, q.settled))                              // no sweep, spark or landing waves
        #expect(q.heroWaveCount == 1); #expect(q.landingWaveCount == 0)
        #expect(close(q.dipDepth, 1 - (1 - 0.91) / 2))
    }

    @Test func modes() {
        #expect(StoneCeremonyMode.resolve(reduceMotion: true, lowPower: true) == .lowPower)
        #expect(StoneCeremonyMode.resolve(reduceMotion: true, lowPower: false) == .reducedMotion)
        #expect(StoneCeremonyMode.resolve(reduceMotion: false, lowPower: true) == .lowPower)
        #expect(StoneCeremonyMode.resolve(reduceMotion: false, lowPower: false) == .full)

        let rm = StoneCeremonyTimeline(valence: .neutralMedium, mode: .reducedMotion)
        #expect(close(rm.contact, 0.25)); #expect(close(rm.continueIn, 0.40)); #expect(close(rm.continueFade, 0.30))
        #expect(close(rm.pause, 0.70)); #expect(close(rm.settled, 0.25)); #expect(close(rm.still, 0.25))
        #expect(close(rm.landing, 0.25)); #expect(close(rm.dayIn(2), 0)); #expect(close(rm.rowIn(1), 0))
        #expect(close(rm.actionsIn, 0)); #expect(rm.heroWaveCount == 0); #expect(rm.landingWaveCount == 0)

        let lp = StoneCeremonyTimeline(valence: .highlightMedium, mode: .lowPower)
        #expect(close(lp.contact, 0.20)); #expect(close(lp.continueIn, 0.20)); #expect(close(lp.continueFade, 0.20))
        #expect(close(lp.pause, 0.40)); #expect(close(lp.settled, 0.20)); #expect(close(lp.still, 0.20))
        #expect(lp.heroWaveCount == 0); #expect(lp.landingWaveCount == 0)
    }

    @Test func sizes() {
        #expect(StoneCeremonyLayout.heroSize(.small).width == 122)
        #expect(StoneCeremonyLayout.heroSize(.medium) == CGSize(width: 158, height: 158))
        #expect(StoneCeremonyLayout.heroSize(.large).width == 168)
        #expect(abs(StoneCeremonyLayout.heroSize(.large).height - 200) < 1)
        #expect(ValenceSizeGroup.allCases.map { StoneCeremonyLayout.landingSize($0).width } == [24, 28, 34])
        #expect(abs(StoneCeremonyLayout.slotHeight(.small) - 19.23) < 0.01)
        #expect(StoneCeremonyLayout.slotHeight(.medium) == 28)
        #expect(abs(StoneCeremonyLayout.slotHeight(.large) - 40.6) < 0.05)
        #expect(StoneCeremonyLayout.slotHeight(nil) == 10)
        #expect(abs(StoneCeremonyLayout.heroWaveReach(screenWidth: 393, heroWidth: 158, wave: 0) - 2.388) < 0.001)
        #expect(abs(StoneCeremonyLayout.heroWaveReach(screenWidth: 393, heroWidth: 158, wave: 1) - 2.245) < 0.001)
    }

    @Test func pauseCentre() {
        let hero = CGSize(width: 158, height: 158)
        // a short name block: the region's centre
        #expect(StoneCeremonyLayout.pauseCentreY(region: 630, hero: hero, textHeight: 80) == 315)
        // a tall one: raised until it ends at the region's bottom, 26 pt under the stone
        let raised = StoneCeremonyLayout.pauseCentreY(region: 630, hero: hero, textHeight: 300)
        #expect(raised == 225)
        #expect(raised + hero.height / 2 + StoneCeremonyLayout.nameGap + 300 <= 630)
        // taller than the room: the stone stops at the region's top, never smaller
        #expect(StoneCeremonyLayout.pauseCentreY(region: 630, hero: hero, textHeight: 600) == 79)
    }

    @Test func flight() {
        let from = CGRect(x: 117.5, y: 260, width: 158, height: 158)
        let to = CGRect(x: 230, y: 96, width: 28, height: 28)
        #expect(StoneCeremonyLayout.flightRect(from: from, to: to, progress: 0) == from)
        #expect(StoneCeremonyLayout.flightRect(from: from, to: to, progress: 1) == to)
        let mid = StoneCeremonyLayout.flightRect(from: from, to: to, progress: 0.5)
        #expect(abs(mid.midX - (from.midX + to.midX) / 2) < 0.0001)
        #expect(abs(mid.width - (from.width + to.width) / 2) < 0.0001)
        // D3: the landing image fades in over the last 40 % of the flight only.
        #expect(StoneCeremonyLayout.flightCrossfade(0) == 0)
        #expect(StoneCeremonyLayout.flightCrossfade(0.6) == 0)
        #expect(abs(StoneCeremonyLayout.flightCrossfade(0.8) - 0.5) < 0.0001)
        #expect(StoneCeremonyLayout.flightCrossfade(1) == 1)
        // The hero stays whole under the fading landing picture, then goes.
        #expect(StoneCeremonyLayout.flightOpacities(0) == (hero: 1, landing: 0))
        let half = StoneCeremonyLayout.flightOpacities(0.8)
        #expect(half.hero == 1 && abs(half.landing - 0.5) < 0.0001)
        #expect(StoneCeremonyLayout.flightOpacities(1) == (hero: 0, landing: 1))
    }
}
