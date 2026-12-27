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
    private let progress: @Sendable (String) -> Void
    private let figuresURL = documents.appendingPathComponent("figures.json")

    init(
        token: String, device: String, system: String, scale: Double,
        progress: @escaping @Sendable (String) -> Void
    ) {
        figures.run = token
        figures.device = device
        figures.system = system
        figures.scale = scale
        density = min(scale, 3)
        figures.density = density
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
            let engine = try await StoneEngine.open()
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
        for index in 0..<36 {
            let stone = inputs.fresh(index, displayed: 56)
            do {
                let painted = try await engine.paintMeasured(job(stone))
                let material = try await engine.material(stone)
                samples.append(("\(material) \(index)", milliseconds(painted.timings.drawing)))
            } catch {
                note("56 pt \(index)", error)
            }
        }
        figures.paintAt56 = StoneBenchFigures.Spread(samples)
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

    /// A script of its own, at the engine's priority, with nothing cached for what it times.
    private func measureLayout() async {
        let inputs = inputs
        guard !inputs.signs.isEmpty else { return }
        let found: Result<([(String, Double)], [String: Double]), Error> = await withCheckedContinuation { done in
            DispatchQueue(label: "app.pbbls.stones.bench.layout", qos: .utility).async {
                done.resume(returning: Result { try Self.layoutTimes(inputs) })
            }
        }
        do {
            let (signs, dense) = try found.get()
            figures.layoutOfSigns = StoneBenchFigures.Spread(signs.map { (name: $0.0, ms: $0.1) })
            figures.layoutOfDenseDrawings = dense
        } catch {
            note("layout", error)
        }
    }

    private static func layoutTimes(_ inputs: StoneBenchInputs) throws -> ([(String, Double)], [String: Double]) {
        let script = try StoneScript(bundle: .main)
        let clock = ContinuousClock()
        var made = 0

        /// Laid out and copied out, as the engine does before it draws.
        func time(_ stone: StoneInputs, strokes: [GlyphStroke]?) throws -> (material: String, ms: Double) {
            made += 1
            // A width of its own per sample, too small to be seen: the script reads the drawing anew.
            let unseen = strokes?.map { GlyphStroke(d: $0.d, width: $0.width + Double(made) * 1e-6) }
            let fresh = StoneInputs(
                positiveness: stone.positiveness, intensity: stone.intensity, families: stone.families,
                strokes: unseen, pebbleId: UUID(), displayed: stone.displayed)
            let start = clock.now
            let plan = try script.plan(StoneJob(inputs: fresh, density: 3, night: false))
            for pass in ["matter", "right", "left", "up", "down", "geometry", "light"] { _ = try script.pass(pass) }
            if let key = plan.sign {
                _ = try script.pass("sign")
                _ = try script.sign(key)
            }
            return (plan.material, Self.milliseconds(clock.now - start))
        }

        let five = inputs.fiveOutlines()
        // The outlines' fields are unpacked, and the code read once, before anything is timed.
        for stone in five {
            _ = try time(stone, strokes: nil)
            _ = try time(stone, strokes: StoneBenchInputs.tree)
        }
        var signs: [(String, Double)] = []
        for sign in inputs.signs {
            for stone in five {
                let found = try time(stone, strokes: sign.strokes)
                signs.append(("\(sign.name) on \(found.material)", found.ms))
            }
        }
        var dense: [String: Double] = [:]
        for golden in inputs.golden where ["hatched", "scribble"].contains(golden.sign ?? "") {
            _ = try time(golden.inputs, strokes: nil)
            let found = try time(golden.inputs, strokes: golden.inputs.strokes)
            dense["\(golden.sign ?? "") on \(found.material), row \(golden.row)"] = found.ms
        }
        return (signs, dense)
    }

    // MARK: - Golden pictures

    /// Named as `golden-page.ts` names the web's.
    private func drawGolden() async {
        guard !inputs.golden.isEmpty else { return }
        let folder = Self.documents.appendingPathComponent("pictures")
        do {
            try? FileManager.default.removeItem(at: folder)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let engine = try await StoneEngine.open()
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

    private static func milliseconds(_ duration: Duration) -> Double {
        let (seconds, attoseconds) = duration.components
        return Double(seconds) * 1000 + Double(attoseconds) / 1e15
    }
}
#endif
