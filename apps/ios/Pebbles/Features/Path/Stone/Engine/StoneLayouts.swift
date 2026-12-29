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
    /// Lays a stone out, without the field of an outline that is held.
    typealias LayOut = (StoneJob, _ holdsShape: (String) -> Bool) throws -> StoneSheet

    /// From here on a layout is worth a helper: above what a quick stone's first outline may
    /// add, below what a slow material takes.
    static let slow = Duration.milliseconds(50)
    static let helpers = 3

    private final class Helper {
        let queue = DispatchQueue(
            label: "app.pbbls.stones.layout", qos: .userInitiated, autoreleaseFrequency: .workItem)
        /// Only touched on `queue`.
        var layOut: LayOut?
    }

    private struct State {
        var started = false
        var closed = false
        /// The stones to come: what is laid out for another is dropped.
        var expected: Set<StoneMemoryKey> = []
        /// Of those, not begun, the soonest needed first.
        var next: [StoneMemoryKey] = []
        var running: Set<StoneMemoryKey> = []
        var done: [StoneMemoryKey: StoneSheet] = [:]
        /// Not tried again while they are expected: the engine will say what is wrong.
        var failed: Set<StoneMemoryKey> = []
        var waiting: [StoneMemoryKey: CheckedContinuation<StoneSheet?, Never>] = [:]
        var idle: [Helper] = []
        /// The outlines the painter holds, until it goes.
        var shapes: Set<String> = []
    }

    private let open: () throws -> LayOut
    private let helpers: Int
    private let state = OSAllocatedUnfairLock(uncheckedState: State())

    init(helpers: Int = StoneLayouts.helpers, open: @escaping () throws -> LayOut) {
        self.helpers = helpers
        self.open = open
    }

    convenience init(bundle: Bundle) {
        self.init(open: {
            let script = try StoneScript(bundle: bundle)
            return { try script.sheet($0, holdsShape: $1) }
        })
    }

    /// The sheet of `job`, if a helper has it or is at it. Nil: lay it out yourself.
    /// `next` are the stones to come, the soonest first, in place of those said before:
    /// said in the same breath, or the sheet asked for could be dropped as unexpected.
    func take(_ job: StoneJob, next: [StoneJob]) async -> StoneSheet? {
        let key = StoneMemoryKey(job)
        return await withCheckedContinuation { continuation in
            let answer: StoneSheet?? = state.withLockUnchecked { state in
                let ready = state.done.removeValue(forKey: key)
                // One at a time asks for a stone: a second lays it out itself.
                let waits = ready == nil && state.running.contains(key) && state.waiting[key] == nil
                if waits { state.waiting[key] = continuation }
                Self.expect(next.map(StoneMemoryKey.init), in: &state)
                return waits ? .none : .some(ready)
            }
            feed()
            if let answer { continuation.resume(returning: answer) }
        }
    }

    /// Nothing more is to come: drops what was laid out, and begins nothing.
    func expectNothing() {
        state.withLockUnchecked { Self.expect([], in: &$0) }
    }

    /// What the engine's own layout took: the first slow one has the helpers start.
    func took(_ duration: Duration) {
        guard duration >= Self.slow else { return }
        state.withLockUnchecked { state in
            guard !state.started, !state.closed else { return }
            state.started = true
            state.idle = (0..<helpers).map { _ in Helper() }
        }
        feed()
    }

    /// The painter holds this outline from now on.
    func holds(_ outline: String) {
        state.withLockUnchecked { _ = $0.shapes.insert(outline) }
    }

    /// Answers who waits and frees the scripts, each on its own queue, once its layout
    /// under way has ended.
    func close() {
        let old = state.withLockUnchecked { state in
            defer { state = State(closed: true) }
            return state
        }
        old.waiting.values.forEach { $0.resume(returning: nil) }
        for helper in old.idle { helper.queue.async { helper.layOut = nil } }
    }

    private static func expect(_ keys: [StoneMemoryKey], in state: inout State) {
        guard !state.closed else { return }
        let expected = Set(keys)
        state.expected = expected
        state.done = state.done.filter { expected.contains($0.key) }
        state.failed.formIntersection(expected)
        state.next = keys.filter { key in
            !state.running.contains(key) && state.done[key] == nil && !state.failed.contains(key)
        }
    }

    private func feed() {
        while let (helper, key) = begin() {
            helper.queue.async { self.work(helper, key) }
        }
    }

    private func begin() -> (Helper, StoneMemoryKey)? {
        state.withLockUnchecked { state in
            guard !state.next.isEmpty, let helper = state.idle.popLast() else { return nil }
            let key = state.next.removeFirst()
            state.running.insert(key)
            return (helper, key)
        }
    }

    private func work(_ helper: Helper, _ key: StoneMemoryKey) {
        // Nil once closed: nothing is opened for nobody.
        guard let shapes = state.withLockUnchecked({ $0.closed ? nil : $0.shapes }) else { return }
        if helper.layOut == nil { helper.layOut = try? open() }
        let sheet = try? helper.layOut?(key.job, shapes.contains)
        // A helper that cannot open is not asked again.
        let works = helper.layOut != nil
        let waiter: CheckedContinuation<StoneSheet?, Never>? = state.withLockUnchecked { state in
            // Closed meanwhile: the helper goes, and its script with it.
            guard !state.closed else { return nil }
            state.running.remove(key)
            if works { state.idle.append(helper) }
            if let waiter = state.waiting.removeValue(forKey: key) { return waiter }
            if state.expected.contains(key) {
                if let sheet { state.done[key] = sheet } else { state.failed.insert(key) }
            }
            return nil
        }
        waiter?.resume(returning: sheet)
        feed()
    }

    #if DEBUG
    var hasStarted: Bool { state.withLockUnchecked { $0.started } }
    var isIdle: Bool { state.withLockUnchecked { $0.running.isEmpty && $0.next.isEmpty } }
    var isAwaited: Bool { state.withLockUnchecked { !$0.waiting.isEmpty } }
    var held: Int { state.withLockUnchecked { $0.done.count } }
    #endif
}
