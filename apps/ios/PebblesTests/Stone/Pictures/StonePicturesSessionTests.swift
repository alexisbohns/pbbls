import Foundation
import Observation
import os
import Testing
@testable import Pebbles

/// Dropped asks, and what a sign-out leaves to the next session.
@MainActor
@Suite("Stone pictures, between sessions", .timeLimit(.minutes(1)))
struct StonePicturesSessionTests {

    @Test("an ask that is dropped releases its stone")
    func droppedAskReleases() async throws {
        let bench = PicturesBench()
        bench.painter.holdOpen()
        _ = bench.pictures.ask(stone(10), away: 0)
        try await until { bench.pictures.slotCount == 0 }
        bench.painter.releaseOpen()
    }

    @Test("an ask cancelled then dropped is released once")
    func cancelledAskReleasesOnce() async throws {
        let bench = PicturesBench()
        do {
            let ask = bench.pictures.ask(stone(10), away: 0)
            ask.cancel()
            ask.cancel()
        }
        try await bench.idle()
        #expect(bench.pictures.askLog == [1, -1])
    }

    @Test("sign-out tells every view that looked, asked for or not")
    func forgetTellsEveryLooker() async throws {
        let bench = PicturesBench()
        let ask = bench.ask(stone(10), away: 0)
        try await bench.idle()
        ask.cancel()
        let told = OSAllocatedUnfairLock(initialState: false)
        withObservationTracking {
            _ = bench.pictures.look(stone(10))
        } onChange: {
            told.withLock { $0 = true }
        }

        bench.pictures.forget()

        #expect(told.withLock { $0 })
    }

    @Test("a new session keeps the stones again that no screen holds")
    func newSessionKeepsAgain() async throws {
        let bench = PicturesBench()
        let first = bench.ask(stone(10), away: 0)
        try await bench.idle()
        bench.pictures.forget()
        try await bench.idle()
        first.cancel()

        bench.pictures.sessionStarted()
        let again = bench.ask(stone(10), away: 0)
        try await bench.idle()
        again.cancel()

        #expect(bench.kept(stone(10)))
        #expect(bench.pictures.look(stone(10)).isReady)
    }

    @Test("a stone still on screen when the session starts is still kept nowhere")
    func heldStaysPassing() async throws {
        let bench = PicturesBench()
        let first = bench.ask(stone(10), away: 0)
        try await bench.idle()
        bench.pictures.forget()
        try await bench.idle()

        bench.pictures.sessionStarted()
        first.cancel()
        try await bench.idle()

        #expect(!bench.kept(stone(10)))
        #expect(bench.pictures.look(stone(10)).isWaiting)
    }

    @Test("a draw begun for the former account is kept nowhere, even once the session starts")
    func drawUnderWayIsNeverKept() async throws {
        let bench = PicturesBench()
        bench.painter.holdPaints()
        let first = bench.ask(stone(10), away: 0)
        try await until { bench.painter.painted.count == 1 }
        bench.pictures.forget()
        // The draw dropped by the sign-out ends, and the stone on screen is begun anew.
        bench.painter.releasePaint()
        try await until { bench.painter.painted.count == 2 }

        first.cancel()
        bench.pictures.sessionStarted()
        bench.painter.releaseAllPaints()
        try await bench.idle()

        #expect(!bench.kept(stone(10)))
        #expect(bench.pictures.look(stone(10)).isWaiting)
    }
}
