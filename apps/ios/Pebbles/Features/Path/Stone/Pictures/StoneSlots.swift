import CoreGraphics
import Foundation
import Observation

/// What draws the stones: the engine, or a test's stand-in.
protocol StonePainting: Sendable {
    func material(_ inputs: StoneInputs) async throws -> String
    func prepare(material: String) async throws
    /// `next` are the stones to be painted after it, the soonest first, in place of those said before.
    func paint(_ job: StoneJob, next: [StoneJob]) async throws -> CGImage
    /// Keeps a stone baked, to draw its light again and again.
    func light(_ job: StoneJob) async throws -> any StoneLighting
    /// Keeps a stone baked with what it was before the tool, to draw its birth.
    func birth(_ job: StoneJob) async throws -> any StoneBirthing
    /// Has ready what the birth of such a stone is drawn with.
    func prepareBirth(like inputs: StoneInputs) async throws
    /// No stone is to be painted any more.
    func expectNothing()
    func close()
}

/// A stone kept baked by what draws it. To close when it is no longer needed.
protocol StoneLighting: Sendable {
    func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage
    func close()
}

extension StoneEngine: StonePainting {}

enum StonePicture {
    case waiting
    /// For good: this phone cannot draw that stone.
    case failed
    case ready(CGImage)
}

/// Keeps a stone asked for until `cancel`, or until it is dropped.
@MainActor
final class StoneAsk {
    private let pictures: StonePictures
    private let key: StoneMemoryKey
    private let id: Int
    private var cancelled = false

    init(pictures: StonePictures, key: StoneMemoryKey, id: Int) {
        self.pictures = pictures
        self.key = key
        self.id = id
    }

    /// How far from the middle of the screen the stone is now.
    func move(away: CGFloat) { pictures.move(id, of: key, away: away) }

    func cancel() {
        cancelled = true
        pictures.release(id, of: key)
    }

    /// Dropped without `cancel`: released on the main actor, a turn later.
    deinit {
        guard !cancelled else { return }
        Task { @MainActor [pictures, key, id] in pictures.release(id, of: key) }
    }
}

/// One stone somebody asks for.
@MainActor
final class StoneSlot {
    let key: StoneMemoryKey
    /// Held strongly while the stone is asked for: what is on screen never vanishes.
    var picture: CGImage?
    /// Each ask's distance from the middle of the screen.
    var askers: [Int: CGFloat] = [:]
    /// The calls of `settled` under way.
    var waiters: [Int: CheckedContinuation<Bool, Never>] = [:]
    var reading = false
    /// The device was asked and has no picture of it: it may be drawn.
    var absent = false
    /// Of two stones as near, the one asked first is served first.
    var order = 0

    init(key: StoneMemoryKey) {
        self.key = key
    }

    func resume(_ id: Int, _ settled: Bool) {
        waiters.removeValue(forKey: id)?.resume(returning: settled)
    }

    func resumeAll() {
        for id in Array(waiters.keys) { resume(id, true) }
    }
}

/// What a view that looked observes: moved when it should look again.
@MainActor
@Observable
final class StoneSignal {
    private var revision = 0

    func observe() { _ = revision }
    func changed() { revision += 1 }
}

/// A fixed number of signals, shared by the stones that fall on the same one and never
/// dropped: a view that looked is always told, and looking at any number of stones holds
/// no more than these. A shared one only makes a view look once for nothing.
@MainActor
struct StoneSignals {
    private static let count = 4096
    private var signals: [Int: StoneSignal] = [:]

    static func bucket(_ key: StoneMemoryKey) -> Int { key.hash & (count - 1) }

    mutating func observe(_ key: StoneMemoryKey) {
        let bucket = Self.bucket(key)
        let signal = signals[bucket] ?? StoneSignal()
        signals[bucket] = signal
        signal.observe()
    }

    func changed(_ key: StoneMemoryKey) { signals[Self.bucket(key)]?.changed() }

    func changedAll() {
        for signal in signals.values { signal.changed() }
    }
}
