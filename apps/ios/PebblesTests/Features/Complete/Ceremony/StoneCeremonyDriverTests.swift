import Foundation
import Testing
@testable import Pebbles

@MainActor
private final class SpyHaptics: StoneCeremonyHapticPlaying {
    var plays: [(score: StoneBirthFeel, begin: Date)] = []
    var stops = 0
    var prepares = 0

    func prepare() { prepares += 1 }
    func play(_ score: StoneBirthFeel, startingAt begin: Date) { plays.append((score, begin)) }
    func stop() { stops += 1 }
}

@MainActor
@Suite("Stone ceremony haptic driver")
struct StoneCeremonyDriverTests {
    private let t0 = Date(timeIntervalSinceReferenceDate: 1_000)

    private func driver(_ valence: Valence = .neutralMedium, frozen: StoneCeremonyFreeze? = nil, spy: SpyHaptics,
                        hapticsOn: Bool = true) -> StoneCeremonyDriver {
        let timeline = StoneCeremonyTimeline(valence: valence, mode: .full)
        let ceremony = frozen.map {
            StoneCeremony(timeline: timeline, markedDay: 2, heroReach: [2.388, 2.245], frozen: $0)
        } ?? StoneCeremony(timeline: timeline, markedDay: 2, heroReach: [2.388, 2.245], start: t0)
        return StoneCeremonyDriver(ceremony: ceremony, hapticsOn: hapticsOn, haptics: spy)
    }

    @Test func startPlaysAct1() {
        let spy = SpyHaptics()
        driver(spy: spy).start(at: t0)
        #expect(spy.plays.count == 1)
        #expect(spy.plays[0].begin == t0)
        #expect(spy.plays[0].score.taps.first?.at == 0.32)
    }

    @Test func skipIsSilent() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        d.tapOutside(at: t0.addingTimeInterval(0.5))
        #expect(spy.stops == 1)
        #expect(spy.plays.count == 1)
    }

    @Test func continueBeforeThePause() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        let tap = t0.addingTimeInterval(1)
        d.tapContinue(at: tap)
        #expect(spy.stops == 1)
        #expect(spy.plays.count == 2)
        #expect(spy.plays[1].begin == tap)
        #expect(spy.plays[1].score.taps.count == 2)
        // A second Continue only skips: it plays nothing.
        d.tapContinue(at: tap.addingTimeInterval(0.1))
        #expect(spy.plays.count == 2)
    }

    private let clock = StoneBirthClock(
        strokes: [StoneBirthStroke(at: 1, lasts: 2)], begins: 1, closes: 3, ends: 5, shocks: [], pressure: [1, 0.6, 1])
    private let feel = StoneBirthFeel(taps: [], hums: [StoneBirthFeel.Hum(at: 1, lasts: 2, force: [1, 1], edge: 0.5)])

    private func birth(spy: SpyHaptics) -> StoneCeremonyDriver {
        let timeline = StoneCeremonyTimeline(valence: .neutralMedium, mode: .full, birth: clock.ends)
        return StoneCeremonyDriver(
            ceremony: StoneCeremony(timeline: timeline, markedDay: 2, heroReach: [2, 2], start: t0),
            feel: feel, hapticsOn: true, haptics: spy)
    }

    @Test("a tap during the birth stops neither it nor its haptics")
    func aTapDoesNotSpoilIt() {
        let spy = SpyHaptics()
        let d = birth(spy: spy)
        d.start(at: t0)
        #expect(spy.plays.first?.score.hums.last?.lasts == 2)
        d.tapOutside(at: t0.addingTimeInterval(2))
        d.tapContinue(at: t0.addingTimeInterval(2.1))
        d.tapContinue(at: t0.addingTimeInterval(2.2))
        #expect(d.ceremony.phase == .setDown(since: t0))
        #expect(spy.stops == 0 && spy.plays.count == 1)
    }

    @Test("a birth that is lost falls silent, once")
    func lostBirthIsSilent() {
        let spy = SpyHaptics()
        let d = birth(spy: spy)
        d.start(at: t0)
        d.loseBirth(at: t0.addingTimeInterval(2))
        d.loseBirth(at: t0.addingTimeInterval(2.1))
        #expect(spy.stops == 1 && d.ceremony.timeline.birth == nil)
        d.tapContinue(at: t0.addingTimeInterval(2.5))
        #expect(d.ceremony.phase == .toItsDay(since: t0.addingTimeInterval(2.5)))
    }

    @Test("a skipped birth gives its stone at once, in one blow, and Continue follows")
    func skipsTheBirth() {
        let spy = SpyHaptics()
        let d = birth(spy: spy)
        let now = t0.addingTimeInterval(2)
        d.start(at: t0)
        d.skipBirth(at: now)
        // The player then says that the birth is lost, and a third tap may come: neither changes anything.
        d.loseBirth(at: now)
        d.skipBirth(at: now)
        #expect(spy.stops == 1 && spy.plays.count == 2)
        #expect(spy.plays.last?.begin == now && spy.plays.last?.score.taps.count == 1)
        let frame = d.ceremony.frame(at: now)
        #expect(frame.birth == nil && frame.stoneOpacity == 1)
        #expect((d.ceremony.endsAt() ?? .distantFuture).timeIntervalSince(now) < 0.6)
        d.tapContinue(at: now)
        #expect(d.ceremony.phase == .toItsDay(since: now))
    }

    @Test("a birth skipped as the stone falls still lands")
    func skipsInTheFall() {
        let spy = SpyHaptics()
        let d = birth(spy: spy)
        d.start(at: t0)
        d.skipBirth(at: t0.addingTimeInterval(0.1))
        #expect(d.ceremony.phase == .setDown(since: t0))
        #expect(spy.plays.last?.begin == t0 && spy.plays.last?.score.taps.first?.at == d.ceremony.timeline.contact)
    }

    @Test("nothing is skipped where nothing is born, once it is, or after the step is left")
    func skipsNothingElse() {
        let spy = SpyHaptics()
        let plain = driver(spy: spy)
        plain.skipBirth(at: t0.addingTimeInterval(0.4))
        let born = birth(spy: spy)
        born.skipBirth(at: t0.addingTimeInterval(5.4))
        let left = birth(spy: spy)
        left.close()
        left.skipBirth(at: t0.addingTimeInterval(1))
        #expect(plain.ceremony.phase == .setDown(since: t0) && born.ceremony.timeline.birth != nil)
        #expect(left.ceremony.timeline.birth != nil && spy.plays.isEmpty)
    }

    @Test func closeStops() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        d.tapContinue(at: t0.addingTimeInterval(1))
        let before = spy.stops
        d.close()
        #expect(spy.stops == before + 1)
    }

    @Test("the haptics count from the first frame, however late they are asked for")
    func fromTheFirstFrame() {
        let spy = SpyHaptics()
        driver(spy: spy).start(at: t0.addingTimeInterval(0.1))
        #expect(spy.plays.first?.begin == t0)
    }

    @Test("a hard moment is felt like any other")
    func quietIsFelt() {
        let spy = SpyHaptics()
        let d = driver(.lowlightLarge, spy: spy)
        d.start(at: t0)
        d.tapContinue(at: t0.addingTimeInterval(1))
        #expect(spy.plays.count == 2 && spy.plays.allSatisfy { !$0.score.isEmpty })
    }

    @Test func hapticsOffPlaysNothing() {
        let spy = SpyHaptics()
        let d = driver(spy: spy, hapticsOn: false)
        d.start(at: t0)
        d.tapContinue(at: t0.addingTimeInterval(1))
        #expect(spy.plays.isEmpty)
    }

    @Test func frozenPlaysNothing() {
        let spy = SpyHaptics()
        driver(frozen: .pause, spy: spy).start(at: t0)
        driver(frozen: .settled, spy: spy).start(at: t0)
        #expect(spy.plays.isEmpty)
    }

    @Test func closeDuringAct1() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        let before = spy.stops
        d.close()
        #expect(spy.stops == before + 1)
    }

    @Test func closeLatches() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        d.close()
        let plays = spy.plays.count
        let prepares = spy.prepares
        d.tapContinue(at: t0.addingTimeInterval(1))
        d.tapOutside(at: t0.addingTimeInterval(1.1))
        d.tick(at: t0.addingTimeInterval(10))
        d.start(at: t0.addingTimeInterval(11))
        #expect(spy.plays.count == plays)
        #expect(spy.prepares == prepares)
    }

    @Test func frozenNeverPlays() {
        let spy = SpyHaptics()
        let d = driver(frozen: .pause, spy: spy)
        d.tapContinue(at: t0)
        #expect(spy.plays.isEmpty)
    }

    @Test func preparesAtThePause() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        let started = spy.prepares
        d.tick(at: t0.addingTimeInterval(0.5))
        #expect(spy.prepares == started)
        d.tick(at: t0.addingTimeInterval(10))
        #expect(d.ceremony.phase == .paused)
        #expect(spy.prepares == started + 1)
        // Further ticks at rest do not warm again.
        d.tick(at: t0.addingTimeInterval(11))
        #expect(spy.prepares == started + 1)
    }

    @Test func preparesWhenASkipReachesThePause() {
        let spy = SpyHaptics()
        let d = driver(spy: spy)
        d.start(at: t0)
        let started = spy.prepares
        d.tapOutside(at: t0.addingTimeInterval(0.5))
        #expect(d.ceremony.phase == .paused)
        #expect(spy.prepares == started + 1)
    }

    @Test func noPrepareAtThePauseWhenNothingPlays() {
        let off = SpyHaptics()
        let d1 = driver(spy: off, hapticsOn: false)
        d1.start(at: t0)
        d1.tick(at: t0.addingTimeInterval(10))
        #expect(d1.ceremony.phase == .paused)
        #expect(off.prepares == 0)
    }
}
