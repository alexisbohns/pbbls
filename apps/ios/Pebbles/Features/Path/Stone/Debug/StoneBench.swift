#if DEBUG
import CoreGraphics
import Foundation
import ImageIO
import os
import UniformTypeIdentifiers

/// The gate of the new stones on a phone (#1900, task 5): what they cost and
/// the golden stones as this GPU draws them. One run; the view starts it.
final class StoneBench {
    static let documents = URL.documentsDirectory

    private let logger = Logger(subsystem: "app.pbbls.stones.bench", category: "bench")
    private let clock = ContinuousClock()
    private var figures = StoneBenchFigures()
    private var inputs = StoneBenchInputs()
    private let density: Double
    private let qos: DispatchQoS
    private let progress: @Sendable (String) -> Void
    private let figuresURL = documents.appendingPathComponent("figures.json")

    init(
        token: String, device: String, system: String, scale: Double, qos: String,
        progress: @escaping @Sendable (String) -> Void
    ) {
        figures.run = token
        figures.device = device
        figures.system = system
        figures.scale = scale
        density = min(scale, 3)
        figures.density = density
        self.qos = qos == "userInitiated" ? .userInitiated : .utility
        figures.qos = qos == "userInitiated" ? qos : "utility"
        self.progress = progress
    }

    func run() async {
        figures.memoryMB.beforeOpening = StoneBenchMemory.footprint()
        figures.earlierLaunches = countLaunch()
        do {
            inputs = try StoneBenchInputs.load(from: Self.documents.appendingPathComponent("golden"))
        } catch {
            note("golden files", error)
        }
        if inputs.golden.isEmpty { figures.errors.append("no golden files: no signs, no golden pictures") }
        step("measuring")
        await measureEngine()
        step("layout")
        await measureLayout()
        step("golden pictures")
        await drawGolden()
        figures.state = "done"
        step("done")
    }

    // MARK: - The engine

    private func measureEngine() async {
        do {
            let start = clock.now
            let engine = try await StoneEngine.open(qos: qos)
            figures.engineOpenMs = milliseconds(since: start)
            defer { engine.close() }
            figures.memoryMB.peakNineAt56 = await StoneBenchMemory.peak { await firstStones(engine) }
            figures.memoryMB.peakNineAt240 = await StoneBenchMemory.peak {
                for stone in inputs.nine(displayed: 240) { await paint(engine, stone, "240 pt") }
            }
            step("56 pt stones")
            await paintAt56(engine)
            await twelveStones(engine)
            for index in 0..<12 {
                // Drawings the list above has mostly not seen.
                await paint(engine, inputs.fresh(index + 6, displayed: 56), "twelve signs")
            }
            figures.memoryMB.afterTwelveSigns = StoneBenchMemory.footprint()
        } catch {
            note("engine", error)
        }
        // The close is queued on the engine's queue: give it its turn.
        try? await Task.sleep(for: .seconds(1))
        figures.memoryMB.afterClose = StoneBenchMemory.footprint()
    }

    /// Each material's pipelines, then its first stone.
    private func firstStones(_ engine: StoneEngine) async {
        for (index, stone) in inputs.nine(displayed: 56).enumerated() {
            var name = "stone \(index)"
            var material = StoneBenchFigures.Material()
            do {
                name = try await engine.material(stone)
                var start = clock.now
                try await engine.prepare(material: name)
                material.pipelinesMs = milliseconds(since: start)
                start = clock.now
                let painted = try await engine.paintMeasured(job(stone))
                material.firstStoneMs = milliseconds(since: start)
                material.totalMs = material.pipelinesMs + material.firstStoneMs
                if index == 0 { figures.sharedPipelinesMs = milliseconds(painted.timings.pipelines) }
            } catch {
                material.error = Self.describe(error)
                note(name, error)
            }
            figures.materials[name] = material
            step("prepared \(name)")
        }
    }

    private func paintAt56(_ engine: StoneEngine) async {
        var samples: [(name: String, ms: Double)] = []
        var gpu: [(name: String, ms: Double)] = []
        var cpu: [(name: String, ms: Double)] = []
        for index in 0..<36 {
            let stone = inputs.fresh(index, displayed: 56)
            do {
                let painted = try await engine.paintMeasured(job(stone))
                let material = try await engine.material(stone)
                let name = "\(material) \(index)"
                samples.append((name, milliseconds(painted.timings.drawing)))
                gpu.append((name, milliseconds(painted.timings.gpu)))
                cpu.append((name, milliseconds(painted.timings.cpu)))
            } catch {
                note("56 pt \(index)", error)
            }
        }
        figures.paintAt56 = StoneBenchFigures.Spread(samples)
        figures.gpuAt56 = StoneBenchFigures.Spread(gpu)
        figures.cpuAt56 = StoneBenchFigures.Spread(cpu)
    }

    /// A list's worth, as a screen would ask for it.
    private func twelveStones(_ engine: StoneEngine) async {
        let stones = (0..<12).map { inputs.fresh($0, displayed: 56) }
        let start = clock.now
        for stone in stones { await paint(engine, stone, "list") }
        figures.twelveStonesMs = milliseconds(since: start)
    }

    private func paint(_ engine: StoneEngine, _ stone: StoneInputs, _ what: String) async {
        do {
            _ = try await engine.paint(job(stone))
        } catch {
            note(what, error)
        }
    }

    // MARK: - Layout

    /// Scripts of their own, at the engine's priority, with nothing cached for what they time.
    private func measureLayout() async {
        let inputs = inputs
        let qos = qos
        guard !inputs.signs.isEmpty else { return }
        let found: Result<StoneBenchLayout, Error> = await withCheckedContinuation { done in
            DispatchQueue(label: "app.pbbls.stones.bench.layout", qos: qos).async {
                done.resume(returning: Result { try StoneBenchLayout.measure(inputs) })
            }
        }
        do {
            let layout = try found.get()
            let all = layout.signs.flatMap { material, samples in
                samples.map { (name: "\($0.name) on \(material)", ms: $0.ms) }
            }
            figures.layoutOfSigns = StoneBenchFigures.Spread(all)
            figures.layoutOfSignsByMaterial = layout.signs.compactMapValues(StoneBenchFigures.Spread.init)
            figures.layoutOfDenseDrawings = layout.dense
        } catch {
            note("layout", error)
        }
    }

    // MARK: - Golden pictures

    /// Named as `golden-page.ts` names the web's.
    private func drawGolden() async {
        guard !inputs.golden.isEmpty else { return }
        let folder = Self.documents.appendingPathComponent("pictures")
        do {
            try? FileManager.default.removeItem(at: folder)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let engine = try await StoneEngine.open(qos: qos)
            defer { engine.close() }
            for golden in inputs.golden {
                do {
                    let material = try await engine.material(golden.inputs)
                    let picture = try await engine.paint(
                        StoneJob(inputs: golden.inputs, density: density, night: golden.night))
                    let shown = golden.inputs.displayed
                    let size = shown <= 40 ? 44 : shown <= 140 ? 96 : 240
                    let name = String(format: "%02d", golden.row) + "-\(material)-\(golden.sign ?? "plain")-\(size).png"
                    try Self.write(picture, to: folder.appendingPathComponent(name))
                    figures.goldenPictures += 1
                } catch {
                    note("golden row \(golden.row)", error)
                }
            }
        } catch {
            note("golden pictures", error)
        }
    }

    private static func write(_ image: CGImage, to url: URL) throws {
        guard let out = CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil) else {
            throw CocoaError(.fileWriteUnknown)
        }
        CGImageDestinationAddImage(out, image, nil)
        guard CGImageDestinationFinalize(out) else { throw CocoaError(.fileWriteUnknown) }
    }

    // MARK: - Small things

    static func describe(_ error: Error) -> String {
        switch error {
        case StoneEngineError.unavailable: "unavailable"
        case StoneEngineError.interrupted: "interrupted (MTLCommandBufferError.notPermitted)"
        case StoneEngineError.script(let message): "script: \(message)"
        case StoneEngineError.gpu(let message): "gpu: \(message)"
        default: String(describing: error)
        }
    }

    private func job(_ stone: StoneInputs) -> StoneJob {
        StoneJob(inputs: stone, density: density, night: false)
    }

    private func note(_ what: String, _ error: Error) {
        let message = "\(what): \(Self.describe(error))"
        logger.error("\(message, privacy: .public)")
        figures.errors.append(message)
    }

    /// Says where the run is, and keeps what it has found so far.
    private func step(_ name: String) {
        logger.notice("\(name, privacy: .public)")
        progress(name)
        do {
            try figures.write(to: figuresURL)
        } catch {
            logger.error("figures not written: \(error.localizedDescription, privacy: .public)")
        }
    }

    /// A file, not `UserDefaults`, which the privacy manifest would have to declare.
    private func countLaunch() -> Int {
        let url = Self.documents.appendingPathComponent("launches.txt")
        let earlier = (try? String(contentsOf: url, encoding: .utf8)).flatMap { Int($0) } ?? 0
        do {
            try String(earlier + 1).write(to: url, atomically: true, encoding: .utf8)
        } catch {
            note("launch counter", error)
        }
        return earlier
    }

    private func milliseconds(since start: ContinuousClock.Instant) -> Double {
        Self.milliseconds(clock.now - start)
    }

    private func milliseconds(_ duration: Duration) -> Double { Self.milliseconds(duration) }

    static func milliseconds(_ duration: Duration) -> Double {
        let (seconds, attoseconds) = duration.components
        return Double(seconds) * 1000 + Double(attoseconds) / 1e15
    }
}
#endif
