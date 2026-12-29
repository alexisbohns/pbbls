import CoreGraphics
import Foundation

/// The light over one stone, drawn again as it leans.
@MainActor
protocol StoneLightSession: AnyObject {
    /// The stone as its picture shows it, but for the light's lean. One at a time. `moving`
    /// trades samples for time: the next image is asked for soon.
    ///
    /// Throws when the light is over: it failed, or the engine was closed under it.
    func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage
    func close()
}

/// Leans the light of one stone (the web's `stone-light.ts`, Android's `StoneLight.kt`). It
/// opens its session at the first lean, draws only while the light moves, one image at a time,
/// and closes the session after a while of stillness: at rest nothing runs.
///
/// While it moves its images have fewer samples than the stone's picture. Once still, one last
/// image has them all.
@MainActor
final class StoneLight {
    /// Close enough to where it leans that nobody sees the rest.
    static let settled: Float = 0.006
    /// Share of the way left after one frame of a 60 Hz screen.
    static let ease: Float = 0.8
    /// After a stall the light does not jump: no frame counts for more than so many.
    static let mostFrames: Float = 6
    /// Stillness before the last image: a slow lean must not stop for it at each step.
    static let settling = Duration.milliseconds(100)
    /// Stillness before the session is closed.
    static let rest = Duration.seconds(20)
    /// Between two tries when no light is given, or one fails: the sensor's readings go on.
    static let retry = Duration.seconds(5)

    private let open: @MainActor () async -> (any StoneLightSession)?
    private let show: @MainActor (CGImage) -> Void
    private let nextFrame: @MainActor () async throws -> Double
    private let endFrames: @MainActor () -> Void
    private let sleep: @Sendable (Duration) async throws -> Void

    /// Where the image on screen leans. Outlives a session, as the image does.
    private var at = SIMD2<Float>.zero
    private var target = SIMD2<Float>.zero
    /// The image on screen has all its samples.
    private var isBest = true
    /// Told to `leave`: the session closes once the last image is drawn.
    private var isLeaving = false
    private var session: (any StoneLightSession)?
    private var running: Task<Void, Never>?
    private var resting: Task<Void, Never>?
    /// Runs while there is no light to ask for.
    private var waiting: Task<Void, Never>?
    /// Changes when the light is closed: what was under way is nobody's.
    private var turn = 0

    init(
        open: @escaping @MainActor () async -> (any StoneLightSession)?, show: @escaping @MainActor (CGImage) -> Void,
        nextFrame: @escaping @MainActor () async throws -> Double, endFrames: @escaping @MainActor () -> Void = {},
        sleep: @escaping @Sendable (Duration) async throws -> Void = { try await Task.sleep(for: $0) }
    ) {
        self.open = open
        self.show = show
        self.nextFrame = nextFrame
        self.endFrames = endFrames
        self.sleep = sleep
    }

    convenience init(
        open: @escaping @MainActor () async -> (any StoneLightSession)?, show: @escaping @MainActor (CGImage) -> Void
    ) {
        let frames = StoneFrames()
        self.init(open: open, show: show, nextFrame: { try await frames.next() }, endFrames: { frames.stop() })
    }

    func lean(to: SIMD2<Float>) {
        isLeaving = false
        target = to
        run()
    }

    /// As `close`, but a light that was moving stops where it is and has its last image first.
    /// Whoever comes back asks at once: a light refused as the app was left is no failure.
    func leave() {
        waiting?.cancel()
        waiting = nil
        guard session != nil, !isBest else { return close() }
        target = at
        isLeaving = true
        // The last image waits for no frame of the screen: an app that is left has none.
        endFrames()
        run()
    }

    /// Gives everything back. The last image stays on screen, and the next lean starts again.
    func close() {
        turn += 1
        running?.cancel()
        running = nil
        resting?.cancel()
        resting = nil
        endFrames()
        session?.close()
        session = nil
    }

    private var isSettled: Bool {
        let left = target - at
        return abs(left.x) < Self.settled && abs(left.y) < Self.settled
    }

    private func run() {
        // Still where it must be, but left as it was moving: it is owed its last image.
        guard running == nil, waiting == nil, !(isSettled && isBest) else { return }
        resting?.cancel()
        resting = nil
        let turn = turn
        running = Task { await follow(turn) }
    }

    private func follow(_ turn: Int) async {
        if session == nil {
            let opened = await open()
            guard turn == self.turn else {
                opened?.close()
                return
            }
            guard let opened else {
                running = nil
                return waitToAsk()
            }
            session = opened
        }
        guard let session else { return }
        do {
            while !(isSettled && isBest) {
                try await move(session)
                endFrames()
                if isBest { continue }
                // A lean drops the last image until it is asked for. From then on it is shown, as every other.
                if !isLeaving { try await sleep(Self.settling) }
                if isSettled { try await draw(session, moving: false) }
            }
            guard turn == self.turn else { return }
            running = nil
            if isLeaving { close() } else { restSoon() }
        } catch {
            // Whoever gave the session has logged why it ends. The image on screen stays, and a later lean tries
            // again: at once if it was leaving or was ended by others, which is no failure.
            guard turn == self.turn else { return }
            close()
            if !isLeaving, !(error is CancellationError) { waitToAsk() }
        }
    }

    /// Eases to where the light must lean.
    private func move(_ session: any StoneLightSession) async throws {
        var last: Double?
        while !isSettled {
            let now = try await nextFrame()
            if isSettled { return }
            // By the clock, so that a slow phone leans as fast as a quick one.
            let frames = last.map { min(max(Float((now - $0) * 60), 0), Self.mostFrames) } ?? 1
            last = now
            at += (target - at) * (1 - pow(Self.ease, frames))
            try await draw(session, moving: true)
        }
    }

    private func draw(_ session: any StoneLightSession, moving: Bool) async throws {
        let image = try await session.draw(lean: at, moving: moving)
        try Task.checkCancellation()
        isBest = !moving
        show(image)
    }

    private func restSoon() {
        resting = Task { [sleep] in
            do { try await sleep(Self.rest) } catch { return }
            guard !Task.isCancelled else { return }
            close()
        }
    }

    private func waitToAsk() {
        waiting = Task { [sleep] in
            do { try await sleep(Self.retry) } catch { return }
            guard !Task.isCancelled else { return }
            waiting = nil
        }
    }
}
