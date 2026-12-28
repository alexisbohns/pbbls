#if DEBUG
import SwiftUI
import UIKit

/// Runs the passes of `--scroll` and owns the list's pictures.
@MainActor
@Observable
final class StoneBenchScrollDriver {
    typealias Pass = StoneBenchScrollFigures.Pass

    static let rowHeight: CGFloat = 72
    private static let count = 800
    private static let warm = "the nine materials, just before, by the same engine"
    /// Down and back over this much, so that the whole run holds in about a minute:
    /// the flick sees 180 rows, the reading 45.
    private static let flick = Speed(name: "flick", speed: 3000, distance: 12_000)
    private static let reading = Speed(name: "reading", speed: 600, distance: 2400)

    private struct Speed {
        let name: String
        let speed, distance: Double
    }

    /// What the check before an "all kept" pass found.
    private struct Kept {
        let toKeep, onDevice: Int
        let reason: String?
    }

    private let inputs: StoneBenchInputs
    let stones: [StoneInputs]
    private(set) var pictures: StonePictures?
    private(set) var generation = 0
    @ObservationIgnored weak var scrollView: UIScrollView?
    @ObservationIgnored private var figures = StoneBenchScrollFigures()
    @ObservationIgnored private var density = 3.0
    @ObservationIgnored private var night = false
    @ObservationIgnored private var root = FileManager.default.temporaryDirectory
        .appendingPathComponent("stone-bench-scroll")

    /// Every material and every sign, the same ids at each launch.
    init() {
        let golden = StoneBench.documents.appendingPathComponent("golden")
        let inputs = (try? StoneBenchInputs.load(from: golden)) ?? StoneBenchInputs()
        let nine = inputs.nine(displayed: 56)
        let signs = inputs.signs
        self.inputs = inputs
        stones = (0..<Self.count).map { index in
            let stone = nine[index % nine.count]
            return StoneInputs(
                positiveness: stone.positiveness, intensity: stone.intensity, families: stone.families,
                strokes: signs.isEmpty ? stone.strokes : signs[(index + index / nine.count) % signs.count].strokes,
                pebbleId: UUID(uuid: (
                    7, 7, 7, 7, 7, 7, 0x47, 7, 0x87, 7, 7, 7, 7, 7, UInt8(index >> 8), UInt8(index & 0xff))),
                displayed: 56)
        }
    }

    func start(token: String?, density: Double, night: Bool, progress: (String) -> Void) async {
        (self.density, self.night) = (density, night)
        StonePictureStore(root: root).clear()
        guard let token else { return show(pictures(over: root)) }
        // A screen that locks would stop the graphics work.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }
        figures = StoneBenchScrollFigures(
            run: token, framesPerSecond: UIScreen.main.maximumFramesPerSecond, signs: inputs.signs.count)
        do {
            figures.earlierLaunches = try StoneBench.countLaunch()
            write()
            try await run(progress)
            let failures = [inputs.signs.isEmpty ? "no golden files" : nil]
                + figures.passes.map { pass in pass.reason.map { "\(pass.name): \($0)" } }
                + [figures.memory?.reason.map { "memory: \($0)" }]
            let found = failures.compactMap { $0 }
            figures.state = found.isEmpty ? "done" : "failed: " + found.joined(separator: "; ")
        } catch {
            figures.state = "failed: \(error)"
        }
        write()
        progress("\(figures.state): scroll.json")
    }

    private func run(_ progress: (String) -> Void) async throws {
        let (first, later) = ("nothing drawn before in this launch", "drawn before in this launch")
        // Flick: nothing kept at the launch's first drawing, all kept, then nothing kept again, warm.
        progress("flick, nothing kept")
        try await pass("flick, nothing kept", Self.flick, folder: "flick", drawnBefore: first)
        progress("keeping what it saw")
        let kept = try await keep(Self.flick, folder: "flick")
        progress("flick, all kept")
        try await pass("flick, all kept", Self.flick, folder: "flick", drawnBefore: later, kept: kept)
        progress("flick, nothing kept, warm")
        try await pass("flick, nothing kept, warm", Self.flick, folder: "warm", drawnBefore: Self.warm)
        progress("reading, nothing kept")
        try await pass("reading, nothing kept", Self.reading, folder: "reading", drawnBefore: later)
        progress("keeping what it saw")
        let read = try await keep(Self.reading, folder: "reading")
        progress("reading, all kept")
        try await pass("reading, all kept", Self.reading, folder: "reading", drawnBefore: later, kept: read)
        progress("memory, every row")
        try await walk()
    }

    // MARK: - Pictures

    private func pictures(over folder: URL) -> StonePictures {
        StonePictures(open: { try await StoneEngine.open() }, store: StonePictureStore(root: folder))
    }

    /// The list again, at its top, on `next`.
    private func show(_ next: StonePictures) {
        scrollView = nil
        generation += 1
        pictures = next
    }

    /// Lets the list and its pictures go, so that the next pass starts without their memory.
    private func drop() async throws {
        pictures?.setPaused(true)
        pictures = nil
        try await Task.sleep(for: .seconds(1))
    }

    /// Has every stone of the rows a pass sees drawn and written, then reads them back:
    /// `settled` is also true of a stone that failed.
    private func keep(_ speed: Speed, folder: String) async throws -> Kept {
        guard let pictures else { throw CocoaError(.featureUnsupported) }
        let jobs = (0..<rows(to: speed.distance)).map(job)
        for job in jobs {
            _ = await pictures.settled(job, within: .seconds(10))
            try Task.checkCancellation()
        }
        while !pictures.isIdle { try await Task.sleep(for: .milliseconds(50)) }
        let store = StonePictureStore(root: root.appendingPathComponent(folder))
        let onDevice = await StoneBenchScrollCheck.onDevice(jobs, in: store)
        let reason = StoneBenchScrollCheck.reason(StoneBenchScrollCheck.Found(
            missingRows: jobs.count - onDevice, failed: pictures.failedCount, gaveUp: pictures.gaveUp,
            arrived: onDevice))
        return Kept(toKeep: jobs.count, onDevice: onDevice, reason: reason)
    }

    // MARK: - Timed passes

    private func pass(
        _ name: String, _ speed: Speed, folder: String, drawnBefore: String, kept: Kept? = nil
    ) async throws {
        try await drop()
        var found = Pass(name: name, drawnBefore: drawnBefore, speed: speed.speed, distance: speed.distance)
        (found.rowsToKeep, found.rowsOnDevice) = (kept?.toKeep, kept?.onDevice)
        let before = StoneBenchMemory.footprint()
        var arrived = 0
        let peak = try await StoneBenchMemory.peak {
            let next = self.pictures(over: root.appendingPathComponent(folder))
            if drawnBefore == Self.warm { try await warm(next) }
            let start = next.tally
            let failedBefore = next.failedCount
            show(next)
            // The list is on screen a moment before anyone scrolls it.
            try await Task.sleep(for: .seconds(1))
            guard let scrollView else { throw CocoaError(.featureUnsupported) }
            let atStart = next.tally
            await scroll(scrollView, speed, into: &found)
            found.arrived = next.tally.drawn + next.tally.read - atStart.drawn - atStart.read
            found.drawn = next.tally.drawn - atStart.drawn
            try await arrive(scrollView, into: &found)
            found.asked = next.tally.asked - start.asked
            found.failedStones = next.failedCount - failedBefore
            // With all kept, the first screen's pictures may be all a pass needs.
            arrived = next.tally.drawn + next.tally.read - start.drawn - start.read
        }
        found.addedPeakMB = peak - before
        // With nothing kept, the scroll itself must have brought pictures.
        let seen = StoneBenchScrollCheck.reason(StoneBenchScrollCheck.Found(
            failed: found.failedStones, gaveUp: pictures?.gaveUp ?? false,
            stonesNeverCame: found.msUntilAllReady == nil, arrived: kept == nil ? found.arrived : arrived))
        let reasons = [kept?.reason, seen].compactMap { $0 }
        found.reason = reasons.isEmpty ? nil : reasons.joined(separator: ", ")
        found.failed = found.reason != nil
        figures.passes.append(found)
        write()
    }

    /// The nine materials once, on stones the list does not have.
    private func warm(_ pictures: StonePictures) async throws {
        for stone in inputs.nine(displayed: 56) {
            _ = await pictures.settled(StoneJob(inputs: stone, density: density, night: night), within: .seconds(30))
        }
        while !pictures.isIdle { try await Task.sleep(for: .milliseconds(50)) }
    }

    private func scroll(_ view: UIScrollView, _ speed: Speed, into found: inout Pass) async {
        let top = -view.adjustedContentInset.top
        var pass = found
        var start: CFTimeInterval?
        var last: CFTimeInterval = 0
        var (ready, looked) = (0, 0)
        await StoneBenchFrames().run { [self] now in
            guard let start else {
                (start, last) = (now, now)
                return true
            }
            let gap = (now - last) * 1000
            last = now
            pass.count(gap: gap)
            // By the clock, so that a long frame leaves the list where a finger would have.
            let gone = min((now - start) * speed.speed, speed.distance * 2)
            let offset = gone <= speed.distance ? gone : speed.distance * 2 - gone
            if gap > pass.longestMs {
                pass.longestMs = gap
                pass.longestAtRow = Int(offset / Self.rowHeight)
                pass.longestAtSecond = now - start
                pass.longestGoingBack = gone > speed.distance
            }
            // Ten times a second: what the rows now on screen have, before they move on.
            if pass.frames.isMultiple(of: 6) {
                let shown = onScreen(view)
                ready += self.ready(shown)
                looked += shown.count
                pass.samples += 1
            }
            view.contentOffset.y = top + offset
            return gone < speed.distance * 2
        }
        pass.readyShare = looked > 0 ? Double(ready) / Double(looked) : 0
        found = pass
    }

    /// The stones on screen once the scroll has stopped.
    private func arrive(_ view: UIScrollView, into found: inout Pass) async throws {
        let shown = onScreen(view)
        found.onScreen = shown.count
        found.readyAtEnd = ready(shown)
        let clock = ContinuousClock()
        let start = clock.now
        while ready(shown) < shown.count {
            // Left nil: a stone that failed, or one that never came.
            if clock.now - start > .seconds(20) { return }
            try await Task.sleep(for: .milliseconds(8))
        }
        found.msUntilAllReady = StoneBench.milliseconds(clock.now - start)
    }
}

/// The memory pass, the rows and the file.
extension StoneBenchScrollDriver {
    // MARK: - Memory

    private func walk() async throws {
        try await drop()
        var found = StoneBenchScrollFigures.Memory(rows: Self.count, beforeMB: StoneBenchMemory.footprint())
        found.peakMB = try await StoneBenchMemory.peak {
            let next = pictures(over: root.appendingPathComponent("walk"))
            show(next)
            try await Task.sleep(for: .seconds(1))
            guard let scrollView else { throw CocoaError(.featureUnsupported) }
            let top = -scrollView.adjustedContentInset.top
            let end = Self.rowHeight * CGFloat(Self.count) - scrollView.bounds.height
            var offset: CGFloat = 0
            var unseen = false
            while true {
                scrollView.contentOffset.y = top + offset
                // Long enough for the rows to be there, then for their pictures.
                try await Task.sleep(for: .milliseconds(30))
                let shown = onScreen(scrollView)
                let clock = ContinuousClock()
                let start = clock.now
                while ready(shown) < shown.count, clock.now - start < .seconds(2) {
                    try await Task.sleep(for: .milliseconds(8))
                }
                if ready(shown) < shown.count { unseen = true }
                if offset >= end { break }
                offset = min(end, offset + scrollView.bounds.height)
            }
            // Settled: nothing left to draw or to write, each write holding its picture, and
            // the rows that left have emptied their drawings (`StoneHold.grace`).
            while !next.isIdle { try await Task.sleep(for: .milliseconds(50)) }
            try await Task.sleep(for: .seconds(3))
            found.afterMB = StoneBenchMemory.footprint()
            found.arrived = next.tally.drawn + next.tally.read
            found.stillAsked = next.slotCount
            found.reason = StoneBenchScrollCheck.reason(StoneBenchScrollCheck.Found(
                failed: next.failedCount, gaveUp: next.gaveUp,
                stonesNeverCame: unseen, arrived: found.arrived, expected: Self.count))
            let screen = onScreen(scrollView).count
            found.alive = next.livingPictures
            found.keptMB = found.afterMB - found.beforeMB
            (found.aliveLimit, found.keptLimitMB) = StoneBenchScrollCheck.memoryLimits(onScreen: screen)
            let memory = StoneBenchScrollCheck.memoryReason(
                alive: found.alive, keptMB: found.keptMB, onScreen: screen)
            let reasons = [found.reason, memory].compactMap { $0 }
            found.reason = reasons.isEmpty ? nil : reasons.joined(separator: ", ")
            found.failed = found.reason != nil
        }
        figures.memory = found
    }

    // MARK: - Rows

    private func onScreen(_ view: UIScrollView) -> Range<Int> {
        let from = max(0, view.contentOffset.y + view.adjustedContentInset.top)
        let under = Int(((from + view.bounds.height) / Self.rowHeight).rounded(.up))
        return min(Self.count, Int(from / Self.rowHeight))..<min(Self.count, under)
    }

    private func ready(_ rows: Range<Int>) -> Int {
        rows.filter { index in
            if case .ready = pictures?.look(job(index)) { true } else { false }
        }.count
    }

    /// The rows from the top down to a screen past `distance`.
    private func rows(to distance: Double) -> Int {
        let height = distance + Double(scrollView?.bounds.height ?? 0)
        return min(Self.count, Int((height / Self.rowHeight).rounded(.up)))
    }

    private func job(_ index: Int) -> StoneJob {
        StoneJob(inputs: stones[index], density: density, night: night)
    }

    private func write() {
        do {
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
            try encoder.encode(figures).write(
                to: StoneBench.documents.appendingPathComponent("scroll.json"), options: .atomic)
        } catch {
            figures.state = "not written: \(error)"
        }
    }
}
#endif
