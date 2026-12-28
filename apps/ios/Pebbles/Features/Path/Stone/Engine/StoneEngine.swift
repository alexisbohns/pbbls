import CoreGraphics
import Foundation
import os

/// What one painting cost, for the bench.
struct StonePaintTimings: Sendable {
    /// The script: the layout and the copies of its bytes.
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
    #if DEBUG
    private let asked = OSAllocatedUnfairLock(initialState: 0)
    #endif
    /// Nil once closed. Only touched on `queue`.
    private var core: Core?

    private init(queue: DispatchQueue, core: Core) {
        self.queue = queue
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
                    return StoneEngine(queue: queue, core: core)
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

    func paint(_ job: StoneJob) async throws -> CGImage {
        try await paintMeasured(job).picture
    }

    func paintMeasured(_ job: StoneJob) async throws -> (picture: CGImage, timings: StonePaintTimings) {
        try await onQueue { core in
            var timings = StonePaintTimings()
            let clock = ContinuousClock()
            let start = clock.now
            let sheet = try Self.sheet(job, from: core)
            timings.layout = clock.now - start
            let picture = try core.painter.draw(sheet, timings: &timings)
            return (picture, timings)
        }
    }

    /// Frees the context, the pipelines and the textures, after the work already asked for.
    func close() {
        queue.async { self.core = nil }
    }

    /// Everything the painter needs from the script for one stone.
    private static func sheet(_ job: StoneJob, from core: Core) throws -> StoneSheet {
        let script = core.script
        let plan = try script.plan(job)
        var sign: StoneSheet.Sign?
        if let key = plan.sign, !core.painter.holdsSign(key) {
            sign = StoneSheet.Sign(uniforms: try script.pass("sign"), segments: try script.sign(key))
        }
        return StoneSheet(
            plan: plan,
            field: core.painter.holdsShape(plan.outline) ? nil : try script.field(plan.outline),
            sign: sign,
            matter: try script.pass("matter"),
            probes: try ["right", "left", "up", "down"].map { try script.pass($0) },
            geometry: try script.pass("geometry"),
            light: try script.pass("light"))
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
