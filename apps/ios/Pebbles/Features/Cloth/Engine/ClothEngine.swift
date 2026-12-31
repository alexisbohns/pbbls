import CoreGraphics
import Foundation
import Metal
import os

/// What one picture cost, for the bench.
struct ClothTimings: Sendable {
    /// The plan and the copies of its bytes.
    var script: Duration = .zero
    /// The names, written by Core Text.
    var letters: Duration = .zero
    /// The time the GPU itself was at work.
    var gpu: Duration = .zero
    /// The rest but the wait for the GPU: pipelines the first time, textures, encoding.
    var cpu: Duration = .zero
}

/// Draws cloth, one picture at a time, off the main thread.
///
/// `@unchecked Sendable`: the JavaScript context and every Metal object live in
/// `core`, which is only read or written on `queue`, a serial queue. A whole
/// picture is one block on it, so a plan and the copies from it cannot be
/// parted by another call. Nothing mutable leaves the queue: callers get
/// values and an immutable `CGImage`.
final class ClothEngine: ClothPainting, @unchecked Sendable {
    private struct Core {
        let script: ClothScript
        let painter: ClothPainter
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
    static func open(bundle: Bundle = .main) async throws -> ClothEngine {
        // Each block drains its own pool, so a picture's textures and a closed core go at once.
        let queue = DispatchQueue(label: "app.pbbls.cloth", qos: .userInitiated, autoreleaseFrequency: .workItem)
        return try await withCheckedThrowingContinuation { continuation in
            queue.async {
                continuation.resume(with: Result {
                    let core = Core(script: try ClothScript(bundle: bundle), painter: try ClothPainter(bundle: bundle))
                    return ClothEngine(queue: queue, core: core)
                })
            }
        }
    }

    func paint(_ job: ClothJob) async throws -> CGImage {
        try await paintMeasured(job).picture
    }

    func paintMeasured(_ job: ClothJob) async throws -> (picture: CGImage, timings: ClothTimings) {
        try await onQueue { core in
            let clock = ContinuousClock()
            let start = clock.now
            let sheet = try autoreleasepool { try core.script.sheet(job) }
            // The job's fault, so not a `.gpu`: three of those and whoever asks gives up on cloth.
            guard max(sheet.plan.width, sheet.plan.height) <= ClothPainter.widest else {
                throw ClothError.script("cloth: a picture of \(sheet.plan.width) by \(sheet.plan.height)")
            }
            let planned = clock.now
            let letters = try Self.letters(of: job, for: sheet.plan, painter: core.painter)
            let written = clock.now
            let drawn = try core.painter.draw(sheet, letters: letters)
            let timings = ClothTimings(
                script: planned - start, letters: written - planned, gpu: drawn.gpu,
                cpu: clock.now - written - drawn.waited)
            return (drawn.picture, timings)
        }
    }

    /// Each column's slice of the names the script left to the font. Names that would not show are an error,
    /// never a band without them.
    private static func letters(
        of job: ClothJob, for plan: ClothPlan, painter: ClothPainter
    ) throws -> [MTLTexture?] {
        guard case .band(let band) = job.piece, let names = band.names else {
            guard job.names.isEmpty else { throw ClothError.script("cloth: names, and no strip to write them in") }
            return plan.columns.map { _ in nil }
        }
        let strip = CGRect(x: plan.pad, y: plan.pad + names.top, width: band.width, height: names.height)
        let left = plan.unsewn.map { job.names[$0] }
        let written = autoreleasepool { ClothLetters.written(left, strip: strip, perPoint: plan.perPoint) }
        guard let written else { throw ClothError.gpu("cloth: no memory for the names") }
        return try plan.columns.map { column in
            guard let slice = column.letters else { return nil }
            let place = CGRect(x: slice.x, y: slice.y, width: slice.width, height: slice.height)
            // Each mask goes before the next is written: only its texture is still needed.
            return try autoreleasepool {
                guard let mask = ClothLetters.mask(written, slice: place) else {
                    throw ClothError.gpu("cloth: no mask of \(slice.width) by \(slice.height)")
                }
                return try painter.texture(of: mask)
            }
        }
    }

    /// Frees the context and the pipelines, after the work already on the queue.
    func close() {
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
                        guard let core = self.core else { throw ClothError.unavailable }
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
extension ClothEngine {
    struct Watch: @unchecked Sendable {
        weak var script: ClothScript?
        weak var painter: ClothPainter?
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
