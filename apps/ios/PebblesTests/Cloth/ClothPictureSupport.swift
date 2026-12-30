import CoreGraphics
import Foundation
import os
@testable import Pebbles

enum ClothSamples {
    /// Bare cloth under one name: `number` tells the jobs apart, as a person would.
    static func job(_ number: Int = 1, density: Double = 3, night: Bool = false) -> ClothJob {
        let band = ClothBand(
            width: 200, height: 146, centre: 76, ends: false, marks: [.init(x: 100, side: 54, strokes: nil)],
            names: .init(top: 108, height: 26))
        return ClothJob(
            piece: .band(band), names: [ClothName(text: "Person \(number)", centre: 100, size: 16)],
            density: density, night: night)
    }

    static func folder() -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent("cloth-\(UUID().uuidString)")
    }
}

/// An engine that draws what the test says, when the test says.
final class FakeClothPainter: ClothPainting, @unchecked Sendable {
    private struct State {
        var painted: [ClothJob] = []
        var opens = 0
        var closes = 0
        var openErrors: [any Error] = []
        var paintErrors: [any Error] = []
        var bad: [ClothJob: any Error] = [:]
        var side = 32
        var holding = false
        var gate: [CheckedContinuation<Void, Never>] = []
    }

    private let state = OSAllocatedUnfairLock(uncheckedState: State())

    var painted: [ClothJob] { state.withLockUnchecked { $0.painted } }
    var opens: Int { state.withLockUnchecked { $0.opens } }
    var closes: Int { state.withLockUnchecked { $0.closes } }

    func failOpening(_ errors: [any Error]) { state.withLockUnchecked { $0.openErrors = errors } }
    func failPaints(_ errors: [any Error]) { state.withLockUnchecked { $0.paintErrors = errors } }
    func fail(_ job: ClothJob, with error: any Error) { state.withLockUnchecked { $0.bad[job] = error } }

    /// What it draws from now on is as heavy as a long band: 5.8 MB, more than may wait to be saved.
    func drawLong() { draw(side: 1200) }

    /// What it draws from now on is `side` pixels square.
    func draw(side: Int) { state.withLockUnchecked { $0.side = side } }

    /// Openings and paints wait for `release`.
    func hold() { state.withLockUnchecked { $0.holding = true } }

    func release() {
        let waiting = state.withLockUnchecked { state in
            defer { state.gate = [] }
            state.holding = false
            return state.gate
        }
        for continuation in waiting { continuation.resume() }
    }

    private func pass() async {
        await withCheckedContinuation { continuation in
            let held = state.withLockUnchecked { state in
                if state.holding { state.gate.append(continuation) }
                return state.holding
            }
            if !held { continuation.resume() }
        }
    }

    func open() async throws -> any ClothPainting {
        state.withLockUnchecked { $0.opens += 1 }
        await pass()
        if let error = state.withLockUnchecked({ $0.openErrors.isEmpty ? nil : $0.openErrors.removeFirst() }) {
            throw error
        }
        return self
    }

    func paint(_ job: ClothJob) async throws -> CGImage {
        state.withLockUnchecked { $0.painted.append(job) }
        await pass()
        let error = state.withLockUnchecked { state in
            state.bad[job] ?? (state.paintErrors.isEmpty ? nil : state.paintErrors.removeFirst())
        }
        if let error { throw error }
        return try StoneSamples.picture(side: state.withLockUnchecked { $0.side }, night: job.night)
    }

    func close() { state.withLockUnchecked { $0.closes += 1 } }
}

@MainActor
struct ClothPicturesBench {
    let painter = FakeClothPainter()
    let sleeper = ManualSleep()
    let store = ClothPictureStore(root: ClothSamples.folder(), version: "test.1")
    let pictures: ClothPictures

    init() {
        let (painter, sleeper) = (painter, sleeper)
        pictures = ClothPictures(
            open: { try await painter.open() }, store: store, sleep: { try await sleeper.sleep($0) })
    }

    func ask(_ number: Int) -> Task<CGImage?, Never> {
        Task { await pictures.picture(ClothSamples.job(number)) }
    }

    /// How many pictures are on the device, once nothing is being drawn or written.
    func kept() async throws -> Int {
        try await until { pictures.isIdle }
        let folder = store.root.appendingPathComponent("test.1").path
        let names = (try? FileManager.default.contentsOfDirectory(atPath: folder)) ?? []
        return names.filter { $0 != "index.json" }.count
    }
}
