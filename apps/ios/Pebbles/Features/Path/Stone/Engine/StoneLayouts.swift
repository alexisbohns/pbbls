import Foundation
import os

/// Lays out the stones that come next while one is drawn: some materials take the script
/// 0.1 to 0.2 s a stone (iPhone 15). Each helper has a script of its own, opened once a
/// layout proved slow, so a list of quick ones opens none.
///
/// Only ever a head start: a helper that fails, or that has not begun, gives nothing, and
/// the engine lays the stone out itself.
///
/// `@unchecked Sendable`: a script is only touched on its helper's serial queue, the rest
/// under `state`.
final class StoneLayouts: @unchecked Sendable {
    /// From here on a layout is worth a helper.
    static let slow = Duration.milliseconds(20)
    static let helpers = 2

    private final class Helper {
        let queue = DispatchQueue(
            label: "app.pbbls.stones.layout", qos: .userInitiated, autoreleaseFrequency: .workItem)
        var script: StoneScript?
    }

    private struct State {
        var started = false
        var closed = false
        /// Not begun, the soonest needed first.
        var next: [StoneJob] = []
        var running: Set<StoneJob> = []
        var done: [StoneJob: StoneSheet] = [:]
        /// The stones still expected: what is laid out for another is dropped.
        var expected: Set<StoneJob> = []
        var waiting: [StoneJob: CheckedContinuation<StoneSheet?, Never>] = [:]
        var idle: [Helper] = []
    }

    private let bundle: Bundle
    private let state = OSAllocatedUnfairLock(uncheckedState: State())

    init(bundle: Bundle) {
        self.bundle = bundle
    }

    /// The stones to come, the soonest first, in place of those said before.
    func expect(_ jobs: [StoneJob]) {
        state.withLockUnchecked { state in
            guard !state.closed else { return }
            state.expected = Set(jobs)
            state.done = state.done.filter { state.expected.contains($0.key) }
            state.next = jobs.filter { !state.running.contains($0) && state.done[$0] == nil }
        }
        feed()
    }

    /// The stone's sheet if a helper has it or is at it. Nil: lay it out yourself.
    func take(_ job: StoneJob) async -> StoneSheet? {
        await withCheckedContinuation { continuation in
            let now: StoneSheet?? = state.withLockUnchecked { state in
                state.next.removeAll { $0 == job }
                if let sheet = state.done.removeValue(forKey: job) { return .some(sheet) }
                // One at a time asks for a stone: a second would lay it out itself.
                guard state.running.contains(job), state.waiting[job] == nil else { return .some(nil) }
                state.waiting[job] = continuation
                return .none
            }
            if let now { continuation.resume(returning: now) }
        }
    }

    /// What a layout took: the first slow one has the helpers start.
    func took(_ duration: Duration) {
        guard duration >= Self.slow else { return }
        state.withLockUnchecked { state in
            guard !state.started, !state.closed else { return }
            state.started = true
            state.idle = (0..<Self.helpers).map { _ in Helper() }
        }
        feed()
    }

    /// Frees the scripts, each once its layout under way has ended.
    func close() {
        let waiting = state.withLockUnchecked { state in
            defer { state = State(closed: true) }
            return Array(state.waiting.values)
        }
        waiting.forEach { $0.resume(returning: nil) }
    }

    private func feed() {
        while let (helper, job) = begin() {
            helper.queue.async { self.work(helper, job) }
        }
    }

    private func begin() -> (Helper, StoneJob)? {
        state.withLockUnchecked { state in
            guard !state.next.isEmpty, let helper = state.idle.popLast() else { return nil }
            let job = state.next.removeFirst()
            state.running.insert(job)
            return (helper, job)
        }
    }

    private func work(_ helper: Helper, _ job: StoneJob) {
        let sheet = try? layOut(job, with: helper)
        let waiter: CheckedContinuation<StoneSheet?, Never>? = state.withLockUnchecked { state in
            // Closed meanwhile: the helper goes, and its script with it.
            guard !state.closed else { return nil }
            state.running.remove(job)
            state.idle.append(helper)
            if let waiter = state.waiting.removeValue(forKey: job) { return waiter }
            if let sheet, state.expected.contains(job) { state.done[job] = sheet }
            return nil
        }
        waiter?.resume(returning: sheet)
        feed()
    }

    private func layOut(_ job: StoneJob, with helper: Helper) throws -> StoneSheet {
        let script = try helper.script ?? StoneScript(bundle: bundle)
        helper.script = script
        return try script.sheet(job)
    }

    #if DEBUG
    var hasStarted: Bool { state.withLockUnchecked { $0.started } }
    var isIdle: Bool { state.withLockUnchecked { $0.running.isEmpty && $0.next.isEmpty } }
    var held: Int { state.withLockUnchecked { $0.done.count } }
    #endif
}
