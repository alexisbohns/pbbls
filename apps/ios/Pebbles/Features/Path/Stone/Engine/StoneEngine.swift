import CoreGraphics
import Foundation
import os

/// What one painting cost, for the bench.
struct StonePaintTimings: Sendable {
    /// The script: the layout and the copies of its bytes, or the wait for a helper's.
    var layout: Duration = .zero
    /// Pipelines that had to be built. Zero once a material is prepared.
    var pipelines: Duration = .zero
    /// The passes on the GPU and the copy of the picture out.
    var drawing: Duration = .zero
    /// Of `drawing`, the time the GPU itself was at work.
    var gpu: Duration = .zero
    /// Of `drawing`, what was not spent waiting for the GPU: textures, encoding, the copy.
    var cpu: Duration = .zero
}

/// Draws new stones, one at a time, off the main thread.
///
/// `@unchecked Sendable`: the JavaScript context and every Metal object live in
/// `core`, which is only read or written on `queue`, a serial queue. A whole
/// painting is one block on it, so a plan and the copies from it cannot be
/// parted by another call. Nothing mutable leaves the queue: callers get
/// values and an immutable `CGImage`.
final class StoneEngine: @unchecked Sendable {
    private struct Core {
        let script: StoneScript
        let painter: StonePainter
    }

    private let queue: DispatchQueue
    private let layouts: StoneLayouts
    #if DEBUG
    private let asked = OSAllocatedUnfairLock(initialState: 0)
    #endif
    /// Nil once closed. Only touched on `queue`.
    private var core: Core?

    private init(queue: DispatchQueue, core: Core, layouts: StoneLayouts) {
        self.queue = queue
        self.layouts = layouts
        self.core = core
    }

    /// Throws `.unavailable` without Metal or without the resources in `bundle`.
    /// `.userInitiated`: on the slow cores a sign took 3 to 7 times longer to lay out (iPhone 15).
    static func open(bundle: Bundle = .main, qos: DispatchQoS = .userInitiated) async throws -> StoneEngine {
        // Each block drains its own pool, so a stone's textures and a closed core go at once.
        let queue = DispatchQueue(label: "app.pbbls.stones", qos: qos, autoreleaseFrequency: .workItem)
        return try await withCheckedThrowingContinuation { continuation in
            queue.async {
                continuation.resume(with: Result {
                    let core = Core(script: try StoneScript(bundle: bundle), painter: try StonePainter(bundle: bundle))
                    return StoneEngine(queue: queue, core: core, layouts: StoneLayouts(bundle: bundle))
                })
            }
        }
    }

    func material(_ inputs: StoneInputs) async throws -> String {
        try await onQueue { try $0.script.material(inputs) }
    }

    /// Builds the pipelines a material is drawn with, ahead of its first stone.
    func prepare(material: String) async throws {
        try await onQueue { try $0.painter.prepare(material: material) }
    }

    /// `next` are the stones that will be asked for after it, the soonest first: laid out
    /// ahead if some prove slow.
    func paint(_ job: StoneJob, next: [StoneJob] = []) async throws -> CGImage {
        try await paintMeasured(job, next: next).picture
    }

    /// No stone is asked for any more.
    func expectNothing() { layouts.expectNothing() }

    func paintMeasured(
        _ job: StoneJob, next: [StoneJob] = []
    ) async throws -> (picture: CGImage, timings: StonePaintTimings) {
        let clock = ContinuousClock()
        let asked = clock.now
        let ahead = await layouts.take(job, next: next)
        let waited = clock.now - asked
        return try await onQueue { [layouts] core in
            var timings = StonePaintTimings()
            let start = clock.now
            let sheet = try ahead ?? core.script.sheet(
                job, holdsShape: core.painter.holdsShape, holdsSign: core.painter.holdsSign)
            timings.layout = waited + (clock.now - start)
            if ahead == nil { layouts.took(sheet.planTime) }
            let picture = try core.painter.draw(sheet, timings: &timings)
            layouts.holds(sheet.plan.outline)
            return (picture, timings)
        }
    }

    /// Bakes a stone and keeps it until the light is closed, to draw its light again as it leans.
    func light(_ job: StoneJob) async throws -> any StoneLighting {
        try await onQueue { core in
            let sheet = try core.script.sheet(
                job, holdsShape: core.painter.holdsShape, holdsSign: core.painter.holdsSign)
            return Light(engine: self, baked: try core.painter.keepBaked(sheet))
        }
    }

    /// Bakes the birth of a stone and keeps it until it is closed, to draw its images one after the other.
    func birth(_ job: StoneJob) async throws -> any StoneBirthing {
        try await onQueue { core in
            let sheet = try core.script.birthSheet(
                job, holdsShape: core.painter.holdsShape, holdsSign: core.painter.holdsSign)
            return Birth(engine: self, kept: try core.painter.keepBirth(sheet))
        }
    }

    /// Builds the pipelines of the birth such a stone gets, ahead of it.
    func prepareBirth(like inputs: StoneInputs) async throws {
        try await onQueue { try $0.painter.prepare(birth: $0.script.birthShaders(inputs)) }
    }

    /// `@unchecked Sendable`: `kept` is only read or written on the engine's queue.
    private final class Birth: StoneBirthing, @unchecked Sendable {
        let film: StoneBirthFilm
        private let engine: StoneEngine
        /// Nil once closed.
        private var kept: StonePainter.Birth?

        init(engine: StoneEngine, kept: StonePainter.Birth) {
            self.engine = engine
            self.kept = kept
            film = kept.film
        }

        func draw(at seconds: Double) async throws -> CGImage {
            try await engine.onQueue { core in
                guard let kept = self.kept else { throw StoneEngineError.unavailable }
                return try core.painter.draw(kept, at: seconds)
            }
        }

        func close() { engine.queue.async { self.kept = nil } }
    }

    /// `@unchecked Sendable`: `baked` is only read or written on the engine's queue.
    private final class Light: StoneLighting, @unchecked Sendable {
        private let engine: StoneEngine
        /// Nil once closed.
        private var baked: StonePainter.Baked?

        init(engine: StoneEngine, baked: StonePainter.Baked) {
            self.engine = engine
            self.baked = baked
        }

        func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage {
            try await engine.onQueue { core in
                guard let baked = self.baked else { throw StoneEngineError.unavailable }
                return try core.painter.relight(baked, lean: lean, moving: moving)
            }
        }

        func close() { engine.queue.async { self.baked = nil } }
    }

    /// Frees the contexts, the pipelines and the textures, after the work already on the queue.
    /// A stone that waits for a helper is refused.
    func close() {
        layouts.close()
        queue.async { self.core = nil }
    }

    /// Runs `work` on the queue. A task cancelled before its turn does no work.
    private func onQueue<T: Sendable>(_ work: @escaping @Sendable (Core) throws -> T) async throws -> T {
        let cancelled = OSAllocatedUnfairLock(initialState: false)
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                queue.async {
                    continuation.resume(with: Result {
                        if cancelled.withLock({ $0 }) { throw CancellationError() }
                        guard let core = self.core else { throw StoneEngineError.unavailable }
                        return try work(core)
                    })
                }
                #if DEBUG
                asked.withLock { $0 += 1 }
                #endif
            }
        } onCancel: {
            cancelled.withLock { $0 = true }
        }
    }
}

#if DEBUG
/// What the tests look through.
extension StoneEngine {
    struct Watch: @unchecked Sendable {
        weak var script: StoneScript?
        weak var painter: StonePainter?
    }

    var layoutsAhead: StoneLayouts { layouts }

    /// Calls handed to the queue so far, `open` apart.
    var asks: Int { asked.withLock { $0 } }

    /// Stops the queue until the semaphore is signalled.
    func holdQueue() -> DispatchSemaphore {
        let semaphore = DispatchSemaphore(value: 0)
        queue.async { semaphore.wait() }
        return semaphore
    }

    func watchCore() async throws -> Watch {
        try await onQueue { Watch(script: $0.script, painter: $0.painter) }
    }
}
#endif
