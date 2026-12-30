import CoreGraphics
import Foundation
import os
import Testing
@testable import Pebbles

enum StoneSamples {
    static func job(
        _ number: Int = 1, positiveness: Int = 1, intensity: Int = 2, families: [String] = ["joy"],
        strokes: [GlyphStroke]? = nil, displayed: Int = 56, density: Double = 3, night: Bool = false
    ) -> StoneJob {
        let id = UUID(uuid: (0, 0, 0, 0, 0, 0, 0x40, 0, 0x80, 0, 0, 0, 0, 0, UInt8(number >> 8), UInt8(number & 0xff)))
        return StoneJob(
            inputs: StoneInputs(
                positiveness: positiveness, intensity: intensity, families: families,
                strokes: strokes, pebbleId: id, displayed: displayed),
            density: density, night: night)
    }

    /// Flat colour on the left, half transparent on the right, clear below.
    static func picture(side: Int = 32, night: Bool = false) throws -> CGImage {
        let space = try #require(CGColorSpace(name: CGColorSpace.sRGB))
        let context = try #require(CGContext(
            data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4,
            space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        // By night the left is blue, so that a new picture can be told from the old one.
        context.setFillColor(red: night ? 0.2 : 0.8, green: 0.3, blue: night ? 0.8 : 0.2, alpha: 1)
        context.fill(CGRect(x: 0, y: side / 2, width: side / 2, height: side / 2))
        context.setFillColor(red: 0.2, green: 0.5, blue: 0.7, alpha: 0.5)
        context.fill(CGRect(x: side / 2, y: side / 2, width: side / 2, height: side / 2))
        return try #require(context.makeImage())
    }

    static func folder() -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent("stones-\(UUID().uuidString)")
    }
}

private struct WeakPicture {
    weak var image: CGImage?

    init(_ image: CGImage) {
        self.image = image
    }
}

/// An engine that draws what the test says, when the test says.
final class FakeStonePainter: StonePainting, @unchecked Sendable {
    private struct State {
        var painted: [StoneJob] = []
        /// Materials prepared and stones painted, in the order they were asked.
        var log: [String] = []
        /// What was said to come next, by size, at each paint.
        var expected: [[Int]] = []
        var opens = 0
        var closes = 0
        var lit: [StoneJob] = []
        var lightErrors: [any Error] = []
        var drawErrors: [any Error] = []
        var lightCloses = 0
        var lightDraws: [Bool] = []
        var holdingLights = false
        var born: [StoneJob] = []
        var birthErrors: [any Error] = []
        var birthCloses = 0
        var birthDraws: [Double] = []
        var lightGate: [CheckedContinuation<Void, Never>] = []
        var running = 0
        var mostAtOnce = 0
        var openErrors: [any Error] = []
        var paintErrors: [any Error] = []
        var badIds: [UUID: any Error] = [:]
        var holdingOpen = false
        var holdingPaints = false
        var holdingPrepares = false
        var blue = false
        var openGate: [CheckedContinuation<Void, Never>] = []
        var paintGate: [CheckedContinuation<Void, Never>] = []
        var prepareGate: [CheckedContinuation<Void, Never>] = []
        var made: [WeakPicture] = []
        /// Releases that came before their wait did.
        var paintCredits = 0
        var prepareCredits = 0
    }

    private let state = OSAllocatedUnfairLock(uncheckedState: State())

    var painted: [StoneJob] { state.withLockUnchecked { $0.painted } }
    var paintedDisplayed: [Int] { painted.map(\.inputs.displayed) }
    var log: [String] { state.withLockUnchecked { $0.log } }
    var expected: [[Int]] { state.withLockUnchecked { $0.expected } }
    var opens: Int { state.withLockUnchecked { $0.opens } }
    var closes: Int { state.withLockUnchecked { $0.closes } }
    var mostAtOnce: Int { state.withLockUnchecked { $0.mostAtOnce } }

    /// The lights asked for, and how many were closed.
    var lit: [StoneJob] { state.withLockUnchecked { $0.lit } }
    var lightCloses: Int { state.withLockUnchecked { $0.lightCloses } }
    /// Whether each image of a light was a moving one.
    var lightDraws: [Bool] { state.withLockUnchecked { $0.lightDraws } }
    func failLights(_ errors: [any Error]) { state.withLockUnchecked { $0.lightErrors = errors } }
    func failLightDraws(_ errors: [any Error]) { state.withLockUnchecked { $0.drawErrors = errors } }
    func holdLights() { state.withLockUnchecked { $0.holdingLights = true } }

    func releaseLights() {
        resume { state in
            state.holdingLights = false
            return Self.drain(&state.lightGate)
        }
    }

    func light(_ job: StoneJob) async throws -> any StoneLighting {
        state.withLockUnchecked { $0.lit.append(job) }
        await wait { state, continuation in
            guard state.holdingLights else { return false }
            state.lightGate.append(continuation)
            return true
        }
        if let error = state.withLockUnchecked({ $0.lightErrors.isEmpty ? nil : $0.lightErrors.removeFirst() }) {
            throw error
        }
        return Light(painter: self)
    }

    /// The births asked for, and how many were closed.
    var born: [StoneJob] { state.withLockUnchecked { $0.born } }
    var birthCloses: Int { state.withLockUnchecked { $0.birthCloses } }
    var birthDraws: [Double] { state.withLockUnchecked { $0.birthDraws } }
    func failBirths(_ errors: [any Error]) { state.withLockUnchecked { $0.birthErrors = errors } }

    static let film = StoneBirthFilm(id: "dawn", clock: StoneBirthClock(
        strokes: [], begins: 1, closes: 1, ends: 3, shocks: [], pressure: []), feel: StoneBirthFeel(taps: [], hums: []))

    /// Held with the lights.
    func birth(_ job: StoneJob) async throws -> any StoneBirthing {
        state.withLockUnchecked { $0.born.append(job) }
        await wait { state, continuation in
            guard state.holdingLights else { return false }
            state.lightGate.append(continuation)
            return true
        }
        let error = state.withLockUnchecked { $0.birthErrors.isEmpty ? nil : $0.birthErrors.removeFirst() }
        if let error { throw error }
        return Birth(painter: self)
    }

    func prepareBirth(like inputs: StoneInputs) async throws {
        state.withLockUnchecked { $0.log.append("prepare birth-\(inputs.positiveness)") }
    }

    private struct Birth: StoneBirthing {
        let painter: FakeStonePainter
        var film: StoneBirthFilm { FakeStonePainter.film }

        func draw(at seconds: Double) async throws -> CGImage {
            let error = painter.state.withLockUnchecked { $0.drawErrors.isEmpty ? nil : $0.drawErrors.removeFirst() }
            if let error { throw error }
            painter.state.withLockUnchecked { $0.birthDraws.append(seconds) }
            return try StoneSamples.picture(night: true)
        }

        func close() { painter.state.withLockUnchecked { $0.birthCloses += 1 } }
    }

    private struct Light: StoneLighting {
        let painter: FakeStonePainter

        func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage {
            let error = painter.state.withLockUnchecked { $0.drawErrors.isEmpty ? nil : $0.drawErrors.removeFirst() }
            if let error { throw error }
            painter.state.withLockUnchecked { $0.lightDraws.append(moving) }
            // Blue, to be told from the picture.
            return try StoneSamples.picture(night: true)
        }

        func close() { painter.state.withLockUnchecked { $0.lightCloses += 1 } }
    }

    func failOpening(_ errors: [any Error]) { state.withLockUnchecked { $0.openErrors = errors } }
    func failPaints(_ errors: [any Error]) { state.withLockUnchecked { $0.paintErrors = errors } }
    func fail(_ id: UUID, with error: any Error) { state.withLockUnchecked { $0.badIds[id] = error } }
    func holdOpen() { state.withLockUnchecked { $0.holdingOpen = true } }
    func holdPaints() { state.withLockUnchecked { $0.holdingPaints = true } }
    func holdPrepares() { state.withLockUnchecked { $0.holdingPrepares = true } }
    /// The next pictures are blue by day too, to be told from the earlier ones.
    func paintBlue() { state.withLockUnchecked { $0.blue = true } }

    func releaseOpen() {
        resume { state in
            state.holdingOpen = false
            return Self.drain(&state.openGate)
        }
    }

    /// The paint under way ends, the next one is still held.
    func releasePaint() {
        resume { state in
            if state.paintGate.isEmpty {
                state.paintCredits += 1
                return []
            }
            return [state.paintGate.removeFirst()]
        }
    }

    func releaseAllPaints() {
        resume { state in
            state.holdingPaints = false
            return Self.drain(&state.paintGate)
        }
    }

    func releasePrepare() {
        resume { state in
            if state.prepareGate.isEmpty {
                state.prepareCredits += 1
                return []
            }
            return [state.prepareGate.removeFirst()]
        }
    }

    func releaseAllPrepares() {
        resume { state in
            state.holdingPrepares = false
            return Self.drain(&state.prepareGate)
        }
    }

    private static func drain(_ gate: inout [CheckedContinuation<Void, Never>]) -> [CheckedContinuation<Void, Never>] {
        defer { gate = [] }
        return gate
    }

    private func resume(_ take: (inout State) -> [CheckedContinuation<Void, Never>]) {
        for continuation in state.withLockUnchecked(take) { continuation.resume() }
    }

    private func wait(_ gate: @escaping (inout State, CheckedContinuation<Void, Never>) -> Bool) async {
        await withCheckedContinuation { continuation in
            if !state.withLockUnchecked({ gate(&$0, continuation) }) { continuation.resume() }
        }
    }

    func open() async throws -> any StonePainting {
        state.withLockUnchecked { $0.opens += 1 }
        await wait { state, continuation in
            guard state.holdingOpen else { return false }
            state.openGate.append(continuation)
            return true
        }
        if let error = state.withLockUnchecked({ $0.openErrors.isEmpty ? nil : $0.openErrors.removeFirst() }) {
            throw error
        }
        return self
    }

    func material(_ inputs: StoneInputs) async throws -> String { "material-\(inputs.positiveness)" }

    func prepare(material: String) async throws {
        state.withLockUnchecked { $0.log.append("prepare \(material)") }
        await wait { state, continuation in
            guard state.holdingPrepares else { return false }
            if state.prepareCredits > 0 {
                state.prepareCredits -= 1
                return false
            }
            state.prepareGate.append(continuation)
            return true
        }
    }

    func expectNothing() { state.withLockUnchecked { $0.expected.append([]) } }

    func paint(_ job: StoneJob, next: [StoneJob]) async throws -> CGImage {
        state.withLockUnchecked {
            $0.expected.append(next.map(\.inputs.displayed))
            $0.painted.append(job)
            $0.log.append("paint \(job.inputs.displayed)")
            $0.running += 1
            $0.mostAtOnce = max($0.mostAtOnce, $0.running)
        }
        defer { state.withLockUnchecked { $0.running -= 1 } }
        await wait { state, continuation in
            guard state.holdingPaints else { return false }
            if state.paintCredits > 0 {
                state.paintCredits -= 1
                return false
            }
            state.paintGate.append(continuation)
            return true
        }
        let error = state.withLockUnchecked { state -> (any Error)? in
            if let error = state.badIds[job.inputs.pebbleId] { return error }
            return state.paintErrors.isEmpty ? nil : state.paintErrors.removeFirst()
        }
        if let error { throw error }
        let picture = try StoneSamples.picture(night: job.night || state.withLockUnchecked { $0.blue })
        state.withLockUnchecked { $0.made.append(WeakPicture(picture)) }
        return picture
    }

    /// The pictures painted that something still holds.
    var alive: Int { state.withLockUnchecked { $0.made.filter { $0.image != nil }.count } }

    func close() { state.withLockUnchecked { $0.closes += 1 } }
}

/// Time that passes only when the test says.
final class ManualSleep: Sendable {
    private struct Sleeper {
        let id: Int
        let duration: Duration
        let continuation: CheckedContinuation<Void, any Error>
    }

    private struct State {
        var next = 0
        var sleepers: [Sleeper] = []
        var cancelled: Set<Int> = []
    }

    private let state = OSAllocatedUnfairLock(uncheckedState: State())

    /// The durations being slept, the oldest first.
    var pending: [Duration] { state.withLockUnchecked { $0.sleepers.map(\.duration) } }

    func sleep(_ duration: Duration) async throws {
        let id = state.withLockUnchecked { state in
            state.next += 1
            return state.next
        }
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let gone = state.withLockUnchecked { state in
                    if state.cancelled.contains(id) { return true }
                    state.sleepers.append(Sleeper(id: id, duration: duration, continuation: continuation))
                    return false
                }
                if gone { continuation.resume(throwing: CancellationError()) }
            }
        } onCancel: {
            let sleeper = state.withLockUnchecked { state -> Sleeper? in
                state.cancelled.insert(id)
                guard let index = state.sleepers.firstIndex(where: { $0.id == id }) else { return nil }
                return state.sleepers.remove(at: index)
            }
            sleeper?.continuation.resume(throwing: CancellationError())
        }
    }

    /// Ends every sleep of that length.
    func fire(_ duration: Duration) {
        let due = state.withLockUnchecked { state in
            let due = state.sleepers.filter { $0.duration == duration }
            state.sleepers.removeAll { $0.duration == duration }
            return due
        }
        for sleeper in due { sleeper.continuation.resume() }
    }
}

/// Gives the queue and the store their turns until `condition` holds. The suite's
/// time limit is what ends a wait that never does. It sleeps between two looks: a wait
/// that spins keeps the pictures from being written on a machine with few cores.
@MainActor
func until(_ condition: () -> Bool) async throws {
    while !condition() {
        try Task.checkCancellation()
        try await Task.sleep(for: .milliseconds(2))
    }
}
