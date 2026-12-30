import SwiftUI
import Testing
@testable import Pebbles

/// The cover's opening on a real screen: when it starts, and with which beats.
@MainActor
@Suite("The cover's wait", .serialized, .timeLimit(.minutes(1)))
struct CoverWaitTests {
    private final class Told { var times = 0 }

    /// One stone of two never comes.
    private func wait(isSeen: Bool, _ told: Told) -> some View {
        CoverWait(cloths: [], stones: [], expected: 2, isSeen: isSeen, onReady: { told.times += 1 })
    }

    @Test("a missing stone is waited for, and only while the page is seen")
    func onlySeen() async throws {
        let told = Told()
        let screen = try StoneScreen(wait(isSeen: false, told))
        try await Task.sleep(for: .milliseconds(900))
        #expect(told.times == 0)
        let start = ContinuousClock.now
        screen.show(wait(isSeen: true, told))
        try await until { told.times == 1 }
        #expect(ContinuousClock.now - start >= CoverWait.longest - .milliseconds(20))
    }

    @Test("with nothing left to draw it is ready at once, seen or not")
    func atOnce() async throws {
        let told = Told()
        let screen = try StoneScreen(
            CoverWait(cloths: [], stones: [], expected: 0, isSeen: false, onReady: { told.times += 1 }))
        try await until { told.times == 1 }
        _ = screen
    }

    private struct Host: View {
        let ready: Bool
        let beats: [IntroBeat]
        let clock: IntroClock

        var body: some View {
            Color.clear.introSequence(.cover, ready: ready) { beats }.environment(\.introClock, clock)
        }
    }

    @Test("a sequence plays only once ready, with the beats of what is shown when it starts")
    func ready() async throws {
        let spy = HapticsSpy()
        let clock = IntroClock(month: CalendarMonth(year: 2026, month: 10), order: [.cover], ledger: IntroLedger(),
                               haptics: spy)
        clock.show(.cover)
        let early = [IntroBeat(key: .sand, at: 0, duration: 1)]
        let late = [IntroBeat(key: .band, at: 0, duration: 1)]
        clock.isActive = true
        let screen = try StoneScreen(Host(ready: false, beats: early, clock: clock))
        try await Task.sleep(for: .milliseconds(200))
        #expect(clock.phase(.cover) == .waiting)
        clock.isActive = false
        screen.show(Host(ready: true, beats: early, clock: clock))
        try await Task.sleep(for: .milliseconds(100))
        screen.show(Host(ready: true, beats: late, clock: clock))
        try await Task.sleep(for: .milliseconds(100))
        clock.isActive = true
        #expect(spy.beats.first?.map(\.key) == [.band])
    }
}
