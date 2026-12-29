import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// A light under the test's hand: its session, its frames, its sleeps.
@MainActor
private final class Stage {
    @MainActor
    final class Session: StoneLightSession {
        var drawn: [(lean: SIMD2<Float>, moving: Bool)] = []
        var closes = 0
        var error: (any Error)?
        var running = 0
        var mostAtOnce = 0

        func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage {
            running += 1
            mostAtOnce = max(mostAtOnce, running)
            defer { running -= 1 }
            await Task.yield()
            if let error { throw error }
            drawn.append((lean, moving))
            return try StoneSamples.picture()
        }

        func close() { closes += 1 }
    }

    let sleep = ManualSleep()
    var sessions: [Session] = []
    var refuses = false
    var shown = 0
    var frames = 0
    /// Frames the screen has yet to give. Nil gives them all.
    var credit: Int?
    /// The light no longer wants the frame it waits for.
    private var woken = false
    var step = 1.0 / 60
    private var time = 0.0

    private(set) lazy var light = StoneLight(
        open: { [weak self] in
            await Task.yield()
            guard let self, !refuses else { return nil }
            sessions.append(Session())
            return sessions.last
        },
        show: { [weak self] _ in self?.shown += 1 },
        nextFrame: { [weak self] in
            guard let self else { throw CancellationError() }
            woken = false
            while credit == 0, !woken { try await Task.sleep(for: .milliseconds(1)) }
            credit = credit.map { max($0 - 1, 0) }
            await Task.yield()
            try Task.checkCancellation()
            frames += 1
            time += step
            return time
        },
        endFrames: { [weak self] in self?.woken = true },
        sleep: { [sleep] in try await sleep.sleep($0) })

    var session: Session? { sessions.last }

    /// Leans, and lets the light come to its last image.
    func settle(at lean: SIMD2<Float>) async throws {
        light.lean(to: lean)
        try await until { self.sleep.pending.contains(StoneLight.settling) }
        sleep.fire(StoneLight.settling)
        try await until { self.sleep.pending.contains(StoneLight.rest) }
    }
}

@MainActor
@Suite("Stone light", .timeLimit(.minutes(1)))
struct StoneLightTests {
    private let stage = Stage()

    @Test("a phone that does not lean opens nothing and draws nothing")
    func nothingAtRest() async throws {
        stage.light.lean(to: .zero)
        stage.light.lean(to: SIMD2(0.005, -0.005))
        try await Task.sleep(for: .milliseconds(20))
        #expect(stage.sessions.isEmpty && stage.frames == 0 && stage.sleep.pending.isEmpty)
    }

    @Test("it eases there by the frame, then draws one last image with every sample")
    func eases() async throws {
        try await stage.settle(at: SIMD2(1, -1))
        let drawn = try #require(stage.session).drawn
        #expect(abs(drawn[0].lean.x - 0.2) < 0.0001 && abs(drawn[0].lean.y + 0.2) < 0.0001)
        #expect(abs(drawn[1].lean.x - 0.36) < 0.0001)
        #expect(drawn.dropLast().allSatisfy { $0.moving })
        let last = try #require(drawn.last)
        #expect(!last.moving && last.lean == drawn[drawn.count - 2].lean && last.lean.x > 1 - StoneLight.settled)
        #expect(stage.shown == drawn.count && stage.session?.mostAtOnce == 1)
        // At rest nothing asks for a frame.
        let frames = stage.frames
        try await Task.sleep(for: .milliseconds(20))
        #expect(stage.frames == frames)
    }

    @Test("a slow phone leans as fast, and a stall is no jump")
    func byTheClock() async throws {
        stage.step = 1.0 / 30
        try await stage.settle(at: SIMD2(1, 0))
        let slow = try #require(stage.session).drawn
        #expect(abs(slow[1].lean.x - (1 - 0.8 * 0.64)) < 0.0001)
        let stalled = Stage()
        stalled.step = 10
        try await stalled.settle(at: SIMD2(1, 0))
        let second = try #require(stalled.session).drawn[1].lean.x
        #expect(abs(second - (1 - 0.8 * Float(pow(0.8, 6)))) < 0.0001)
    }

    @Test("a lean that comes before the last image puts it off")
    func leansOn() async throws {
        stage.light.lean(to: SIMD2(1, 0))
        try await until { stage.sleep.pending.contains(StoneLight.settling) }
        stage.light.lean(to: SIMD2(0, 0))
        stage.sleep.fire(StoneLight.settling)
        try await until { stage.sleep.pending.contains(StoneLight.settling) }
        let meanwhile = try #require(stage.session).drawn
        #expect(meanwhile.allSatisfy { $0.moving })
        stage.sleep.fire(StoneLight.settling)
        try await until { stage.sleep.pending.contains(StoneLight.rest) }
        #expect(stage.session?.drawn.filter { !$0.moving }.count == 1)
    }

    @Test("twenty seconds of stillness close the session, and the next lean opens another where it was")
    func rests() async throws {
        try await stage.settle(at: SIMD2(1, 0))
        stage.sleep.fire(StoneLight.rest)
        try await until { stage.session?.closes == 1 }
        try await stage.settle(at: SIMD2(0, 0))
        #expect(stage.sessions.count == 2)
        let again = try #require(stage.session)
        #expect(again.drawn[0].lean.x > 0.7)
    }

    @Test("a lean while it rests keeps the session")
    func wakes() async throws {
        try await stage.settle(at: SIMD2(1, 0))
        try await stage.settle(at: SIMD2(0, 0))
        #expect(stage.sessions.count == 1 && stage.session?.closes == 0)
        #expect(stage.sleep.pending.filter { $0 == StoneLight.rest }.count == 1)
    }

    @Test("left as it moves, it stops there, has its last image and closes")
    func leaves() async throws {
        stage.credit = 3
        stage.light.lean(to: SIMD2(1, 0))
        try await until { stage.session?.drawn.count == 3 }
        // The screen gives no other frame.
        stage.light.leave()
        try await until { stage.session?.closes == 1 }
        let drawn = try #require(stage.session).drawn
        #expect(drawn.count == 4 && !drawn[3].moving && drawn[3].lean == drawn[2].lean)
        #expect(stage.sleep.pending.isEmpty)
    }

    @Test("closed while the session opens, the session is given back")
    func closedEarly() async throws {
        stage.light.lean(to: SIMD2(1, 0))
        stage.light.close()
        try await until { stage.session?.closes == 1 }
        #expect(stage.shown == 0)
    }

    @Test("with no light to have it waits five seconds before it asks again")
    func refused() async throws {
        stage.refuses = true
        stage.light.lean(to: SIMD2(1, 0))
        try await until { stage.sleep.pending == [StoneLight.retry] }
        stage.refuses = false
        stage.light.lean(to: SIMD2(0.9, 0))
        #expect(stage.sessions.isEmpty)
        stage.sleep.fire(StoneLight.retry)
        try await until { stage.sleep.pending.isEmpty }
        try await until {
            stage.light.lean(to: SIMD2(1, 0))
            return !stage.sessions.isEmpty
        }
    }

    @Test("a light that fails closes, and the image on screen stays")
    func fails() async throws {
        try await stage.settle(at: SIMD2(1, 0))
        let shown = stage.shown
        stage.session?.error = StoneEngineError.gpu("lost")
        stage.light.lean(to: .zero)
        try await until { stage.sleep.pending.contains(StoneLight.retry) }
        #expect(stage.session?.closes == 1 && stage.shown == shown)
    }

    @Test("the light alone lives as long as it is held")
    func released() async throws {
        weak var light: StoneLight?
        do {
            let held = StoneLight(open: { nil }, show: { _ in })
            light = held
            held.lean(to: SIMD2(1, 0))
            held.close()
        }
        try await until { light == nil }
    }

    /// A slow machine ends a test as its light still moves: that must end the light, not the run.
    @Test("a light that outlives its stage stops by itself")
    func outlivesItsStage() async throws {
        var stage: Stage? = Stage()
        let light = try #require(stage?.light)
        // So little time a frame that it is still on its way.
        stage?.step = 0.0001
        light.lean(to: SIMD2(1, 0))
        try await until { stage?.shown ?? 0 > 0 }
        let session = try #require(stage?.session)
        stage = nil
        try await until { session.closes == 1 }
    }

    @Test("a light refused as the app is left is asked for at once on the return")
    func refusedAsItLeaves() async throws {
        stage.refuses = true
        stage.light.lean(to: SIMD2(1, 0))
        try await until { stage.sleep.pending == [StoneLight.retry] }
        stage.light.leave()
        stage.refuses = false
        stage.light.lean(to: SIMD2(1, 0))
        try await until { stage.sessions.count == 1 && stage.shown > 0 }
    }

    @Test("the screen's frames come, a stop wakes whoever waits, and a cancelled wait throws")
    func frames() async throws {
        let frames = StoneFrames()
        let first = try await frames.next()
        #expect(try await frames.next() > first)
        let waiting = Task { try await frames.next() }
        await Task.yield()
        frames.stop()
        _ = try await waiting.value
        // Cancelled as it waits: the frames that came show that it does.
        var came = 0
        let cancelled = Task { while true { _ = try await frames.next(); came += 1 } }
        try await until { came > 0 }
        cancelled.cancel()
        await #expect(throws: CancellationError.self) { try await cancelled.value }
        frames.stop()
    }
}
