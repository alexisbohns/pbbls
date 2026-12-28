#if DEBUG
import SwiftUI
import UIKit

/// The list of the gate (#1900, task 7): 800 kept stones through `StonePictureView`,
/// on pictures and a folder of their own. With a token it scrolls itself and writes
/// `Documents/scroll.json`.
///
/// What it measures is the main thread: the gaps between the frames a display link is
/// given while the scroll view's offset moves. Not a finger's touch handling or
/// deceleration, and not a hitch of the render server that leaves the main thread free:
/// Instruments tells those.
struct StoneBenchScroll: View {
    let token: String?
    let progress: (String) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var driver = StoneBenchScrollDriver()

    var body: some View {
        Group {
            if let pictures = driver.pictures {
                list(pictures).id(driver.generation)
            } else {
                Color.clear
            }
        }
        .task {
            await driver.start(
                token: token, density: Double(min(displayScale, 3)), night: colorScheme == .dark, progress: progress)
        }
    }

    private func list(_ pictures: StonePictures) -> some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(driver.stones.indices, id: \.self) { index in
                    row(index, pictures)
                }
            }
            .background(StoneBenchScrollFinder { driver.scrollView = $0 })
        }
    }

    private func row(_ index: Int, _ pictures: StonePictures) -> some View {
        let stone = driver.stones[index]
        return HStack(spacing: 12) {
            StonePictureView(inputs: stone, size: Self.size(of: stone), pictures: pictures)
                .frame(width: 56, height: 56)
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: "A moment of the list, number \(index)").font(.body)
                Text(verbatim: stone.families.joined(separator: " and ")).font(.footnote)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .frame(height: StoneBenchScrollDriver.rowHeight)
    }

    /// The frame of an outline at 56 points, as the screens' (337×270, 350×350, 335×400).
    private static func size(of stone: StoneInputs) -> CGSize {
        switch stone.intensity {
        case 1: CGSize(width: 56, height: 56 * 270 / 337)
        case 2: CGSize(width: 56, height: 56)
        default: CGSize(width: 56 * 335 / 400, height: 56)
        }
    }
}

/// What `scroll.json` holds.
private struct StoneBenchScrollFigures: Encodable {
    struct Pass: Encodable {
        var name = ""
        /// Points a second, and points down before turning back.
        var speed = 0.0
        var distance = 0.0
        var frames = 0
        var over20 = 0
        var over33 = 0
        var longestMs = 0.0
        /// Where the longest gap was.
        var longestAtRow = 0
        var longestAtSecond = 0.0
        var longestGoingBack = false
        /// Stones on screen when the scroll stopped, those ready then, and how long until all were.
        var onScreen = 0
        var readyAtEnd = 0
        var msUntilAllReady: Double?
        var addedPeakMB = 0.0
    }

    var run = ""
    var state = "running"
    var framesPerSecond = 0
    var passes: [Pass] = []
}

@MainActor
@Observable
private final class StoneBenchScrollDriver {
    static let rowHeight: CGFloat = 72
    private static let count = 800
    /// Down and back over this much, so that the four passes hold in about a minute:
    /// the flick sees 250 rows, the reading 33.
    private static let speeds = [
        Speed(name: "flick", speed: 3000, distance: 18_000), Speed(name: "reading", speed: 600, distance: 2400)
    ]

    private struct Speed {
        let name: String
        let speed, distance: Double
    }

    let stones = StoneBenchScrollDriver.list()
    private(set) var pictures: StonePictures?
    private(set) var generation = 0
    @ObservationIgnored weak var scrollView: UIScrollView?
    @ObservationIgnored private var figures = StoneBenchScrollFigures()
    @ObservationIgnored private var density = 3.0
    @ObservationIgnored private var night = false

    /// Every material and every sign, the same ids at each launch.
    private static func list() -> [StoneInputs] {
        let golden = StoneBench.documents.appendingPathComponent("golden")
        let inputs = (try? StoneBenchInputs.load(from: golden)) ?? StoneBenchInputs()
        let nine = inputs.nine(displayed: 56)
        return (0..<count).map { index in
            let stone = nine[index % nine.count]
            let signs = inputs.signs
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
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("stone-bench-scroll")
        StonePictureStore(root: root).clear()
        guard let token else { return show(root) }
        // A screen that locks would stop the graphics work.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }
        figures = StoneBenchScrollFigures(run: token, framesPerSecond: UIScreen.main.maximumFramesPerSecond)
        write()
        do {
            for speed in Self.speeds {
                let folder = root.appendingPathComponent(speed.name)
                StonePictureStore(root: folder).clear()
                progress("\(speed.name), nothing kept")
                try await pass("\(speed.name), nothing kept", speed.speed, speed.distance, folder: folder)
                progress("keeping what it saw")
                try await keep(rows: rows(to: speed.distance))
                progress("\(speed.name), all kept")
                try await pass("\(speed.name), all kept", speed.speed, speed.distance, folder: folder)
            }
            figures.state = "done"
        } catch {
            figures.state = "failed: \(error)"
        }
        write()
        progress("\(figures.state): scroll.json")
    }

    /// New pictures over `folder`, with nothing in memory, and a list at its top.
    private func show(_ folder: URL) {
        scrollView = nil
        generation += 1
        pictures = StonePictures(open: { try await StoneEngine.open() }, store: StonePictureStore(root: folder))
    }

    /// Lets the list and its pictures go, so that the next pass starts without their memory.
    private func drop() async throws {
        pictures?.setPaused(true)
        pictures = nil
        try await Task.sleep(for: .seconds(1))
    }

    private func pass(_ name: String, _ speed: Double, _ distance: Double, folder: URL) async throws {
        try await drop()
        var found = StoneBenchScrollFigures.Pass(name: name, speed: speed, distance: distance)
        let before = StoneBenchMemory.footprint()
        let peak = try await StoneBenchMemory.peak {
            show(folder)
            // The list is on screen a moment before anyone scrolls it.
            try await Task.sleep(for: .seconds(1))
            guard let scrollView else { throw CocoaError(.featureUnsupported) }
            await scroll(scrollView, speed, distance, into: &found)
            try await arrive(scrollView, into: &found)
        }
        found.addedPeakMB = peak - before
        figures.passes.append(found)
        write()
    }

    private func scroll(
        _ view: UIScrollView, _ speed: Double, _ distance: Double, into found: inout StoneBenchScrollFigures.Pass
    ) async {
        let top = -view.adjustedContentInset.top
        var pass = found
        var start: CFTimeInterval?
        var last: CFTimeInterval = 0
        await StoneBenchFrames().run { now in
            guard let start else {
                (start, last) = (now, now)
                return true
            }
            let gap = (now - last) * 1000
            last = now
            pass.frames += 1
            if gap > 20 { pass.over20 += 1 }
            if gap > 33 { pass.over33 += 1 }
            // By the clock, so that a long frame leaves the list where a finger would have.
            let gone = min((now - start) * speed, distance * 2)
            let offset = gone <= distance ? gone : distance * 2 - gone
            if gap > pass.longestMs {
                pass.longestMs = gap
                pass.longestAtRow = Int(offset / Self.rowHeight)
                pass.longestAtSecond = now - start
                pass.longestGoingBack = gone > distance
            }
            view.contentOffset.y = top + offset
            return gone < distance * 2
        }
        found = pass
    }

    /// The stones on screen once the scroll has stopped.
    private func arrive(_ view: UIScrollView, into found: inout StoneBenchScrollFigures.Pass) async throws {
        let from = max(0, view.contentOffset.y + view.adjustedContentInset.top)
        let under = Int(((from + view.bounds.height) / Self.rowHeight).rounded(.up))
        let shown = Int(from / Self.rowHeight)..<min(Self.count, under)
        let ready = { [self] in
            shown.filter { index in
                if case .ready = pictures?.look(job(index)) { true } else { false }
            }.count
        }
        found.onScreen = shown.count
        found.readyAtEnd = ready()
        let clock = ContinuousClock()
        let start = clock.now
        while ready() < shown.count {
            // Left nil: a stone that failed, or one that never came.
            if clock.now - start > .seconds(20) { return }
            try await Task.sleep(for: .milliseconds(8))
        }
        found.msUntilAllReady = StoneBench.milliseconds(clock.now - start)
    }

    /// Has every stone of the rows the pass saw drawn and written.
    private func keep(rows: Int) async throws {
        guard let pictures else { return }
        for index in 0..<rows {
            _ = await pictures.settled(job(index), within: .seconds(10))
            try Task.checkCancellation()
        }
        while !pictures.isIdle { try await Task.sleep(for: .milliseconds(50)) }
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

/// The screen's frames, at its full rate, until `frame` answers false.
@MainActor
private final class StoneBenchFrames: NSObject {
    private var frame: ((CFTimeInterval) -> Bool)?
    private var done: CheckedContinuation<Void, Never>?

    func run(_ frame: @escaping (CFTimeInterval) -> Bool) async {
        await withCheckedContinuation { done in
            self.done = done
            self.frame = frame
            let link = CADisplayLink(target: self, selector: #selector(tick))
            let most = Float(UIScreen.main.maximumFramesPerSecond)
            link.preferredFrameRateRange = CAFrameRateRange(minimum: most, maximum: most, preferred: most)
            link.add(to: .main, forMode: .common)
        }
    }

    @objc private func tick(_ link: CADisplayLink) {
        guard frame?(link.timestamp) == false else { return }
        link.invalidate()
        frame = nil
        done?.resume()
        done = nil
    }
}

/// The `UIScrollView` under a SwiftUI `ScrollView`, whose offset moves its lazy rows.
private struct StoneBenchScrollFinder: UIViewRepresentable {
    let found: (UIScrollView) -> Void

    final class Probe: UIView {
        var found: ((UIScrollView) -> Void)?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil else { return }
            var view = superview
            while let next = view, !(next is UIScrollView) { view = next.superview }
            if let scrollView = view as? UIScrollView { found?(scrollView) }
        }
    }

    func makeUIView(context: Context) -> Probe {
        let probe = Probe()
        probe.found = found
        probe.isUserInteractionEnabled = false
        return probe
    }

    func updateUIView(_ probe: Probe, context: Context) {}
}
#endif
