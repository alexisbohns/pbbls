import Foundation
import Testing
@testable import Pebbles

/// A sequence on top before what it shows is ready (`introSequence(_:ready:beats:)`).
@Suite("Intro clock: waiting for pictures")
@MainActor
struct IntroWaitTests {
    private let october = CalendarMonth(year: 2026, month: 10)
    private let base = Date(timeIntervalSinceReferenceDate: 1_000)
    private let weeks = IntroSequence.section(.weeks)
    private let beats = [IntroBeat(key: .sand, at: 0, duration: 0.28, tick: .light)]

    private func clock(_ ledger: IntroLedger, _ haptics: HapticsSpy) -> IntroClock {
        let now = base
        return IntroClock(month: october, order: [.cover, weeks], ledger: ledger, haptics: haptics,
                          now: { now }, schedules: false)
    }

    @Test("on top but not registered, as a cover waiting for its pictures, a sequence waits; registered, it plays once")
    func waitsForItsPictures() {
        let ledger = IntroLedger()
        let spy = HapticsSpy()
        let clock = clock(ledger, spy)
        clock.isActive = true
        clock.show(.cover)
        #expect(clock.phase(.cover) == .waiting)
        #expect(clock.reveal(.cover, at: base)(.sand) == 0)
        #expect(spy.played.isEmpty && !ledger.contains(october, .cover))
        // Left while it waited, then back: still to play.
        clock.show(weeks)
        clock.show(.cover)
        clock.register(.cover, beats: { beats })
        #expect(clock.isPlaying(.cover))
        clock.register(.cover, beats: { beats })
        #expect(spy.played == [.cover])
    }

    @Test("a tap while a sequence waits for its pictures lands it, and it does not play when they come")
    func skippedWhileWaiting() {
        let spy = HapticsSpy()
        let clock = clock(IntroLedger(), spy)
        clock.isActive = true
        clock.show(.cover)
        clock.skip()
        #expect(clock.phase(.cover) == .settled)
        clock.register(.cover, beats: { beats })
        #expect(clock.phase(.cover) == .settled)
        #expect(spy.played.isEmpty)
    }
}
