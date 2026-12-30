#if DEBUG
import Foundation
import os
import UIKit

/// The first reading of the cloth on a phone (#1934): what each piece costs, then the approved
/// pictures as this GPU draws them. One run; the view starts it.
final class ClothBench {
    static let inputsURL = URL.documentsDirectory.appendingPathComponent("golden/inputs.json")
    private static let figuresURL = URL.documentsDirectory.appendingPathComponent("cloth-figures.json")
    private static let picturesURL = URL.documentsDirectory.appendingPathComponent("pictures")
    static let runs = 20

    private let logger = Logger(subsystem: "app.pbbls.cloth.bench", category: "bench")
    private let clock = ContinuousClock()
    private var figures = ClothBenchFigures()
    private let density: Double
    private let night: Bool
    private let progress: @Sendable (String) -> Void

    init(
        token: String, device: String, system: String, density: Double, night: Bool, fromGallery: Bool,
        progress: @escaping @Sendable (String) -> Void
    ) {
        figures.run = token
        figures.device = device
        figures.system = system
        figures.density = density
        figures.night = night
        figures.fromGallery = fromGallery
        figures.measuredBefore = FileManager.default.fileExists(atPath: Self.figuresURL.path)
        self.density = density
        self.night = night
        self.progress = progress
    }

    /// Returns what to tell whoever started it.
    func run() async -> String {
        step("settling")
        // The app's own launch is over, so that rest is rest.
        try? await Task.sleep(for: .seconds(1))
        figures.memoryMB.beforeOpening = StoneBenchMemory.footprint()
        do {
            let inputs = try ClothBenchInputs.load(from: Self.inputsURL)
            await measureFirsts(inputs)
            await measureWarm(inputs)
            await measureKept(inputs)
            await keepPictures(inputs)
        } catch {
            note("inputs", error)
        }
        figures.state = figures.errors.isEmpty ? .done : .failed
        let failure = figures.errors.sorted { $0.key < $1.key }.first.map { ": \($0.key): \($0.value)" } ?? ""
        let summary = "\(figures.state.rawValue)\(failure)"
        step(summary)
        return [summary, figures.keptLines].filter { !$0.isEmpty }.joined(separator: "\n")
    }

    // MARK: - The first of each

    /// An engine for each, as the app opens one when it needs cloth: what comes first has neither
    /// pipelines nor drawings. Nothing may be drawn, and no name measured, before this.
    private func measureFirsts(_ inputs: ClothBenchInputs) async {
        var compiled: Set<String> = []
        for (index, timed) in ClothBenchTimed.all.enumerated() {
            step("first: \(timed.name)")
            var piece = ClothBenchFigures.Piece(order: index)
            do {
                var first = ClothBenchFigures.First()
                let start = clock.now
                let job = try job(timed, inputs)
                first.placingMs = (clock.now - start).milliseconds
                first.compilesShaders = compiled.insert(job.piece.material).inserted
                try await measureFirst(job, &first)
                if index == 0 {
                    figures.openingMs = first.openingMs
                    figures.memoryMB.afterOpening = first.openedMB
                }
                piece.first = first
            } catch {
                note(timed.name, error)
            }
            figures.pieces[timed.name] = piece
            // The engine frees itself on its own queue, and its memory goes back a little later: the next rest waits.
            try? await Task.sleep(for: .seconds(1))
        }
    }

    private func measureFirst(_ job: ClothJob, _ first: inout ClothBenchFigures.First) async throws {
        first.restMB = StoneBenchMemory.footprint()
        let start = clock.now
        let engine = try await ClothEngine.open()
        first.openingMs = (clock.now - start).milliseconds
        defer { engine.close() }
        first.openedMB = StoneBenchMemory.footprint()
        var cost: ClothBenchFigures.Cost?
        first.peakMB = try await StoneBenchMemory.peak { cost = try await self.cost(engine, job) }
        first.cost = cost
        first.aboveRestMB = aboveRest(first.peakMB)
        first.ownRiseMB = first.peakMB - first.restMB
    }

    // MARK: - Twenty more

    private func measureWarm(_ inputs: ClothBenchInputs) async {
        do {
            let engine = try await ClothEngine.open()
            defer { engine.close() }
            for (index, timed) in ClothBenchTimed.all.enumerated() {
                step("\(Self.runs) more: \(timed.name)")
                do {
                    let job = try job(timed, inputs)
                    // Untimed: it builds the pipelines.
                    _ = try await engine.paint(job)
                    // Its memory goes back a little later: rest is read after.
                    try? await Task.sleep(for: .seconds(1))
                    var costs: [ClothBenchFigures.Cost] = []
                    let rest = StoneBenchMemory.footprint()
                    let peak = try await StoneBenchMemory.peak {
                        for run in 1...Self.runs {
                            let unread = ClothJob(
                                piece: job.piece.unread(piece: index, run: run), names: job.names,
                                density: density, night: night)
                            costs.append(try await cost(engine, unread))
                        }
                    }
                    let warm = ClothBenchFigures.Warm(
                        costs, rest: rest, peak: peak, aboveRest: aboveRest(peak))
                    figures.pieces[timed.name]?.warm = warm
                } catch {
                    note("\(timed.name), again", error)
                }
            }
        } catch {
            note("engine", error)
        }
        try? await Task.sleep(for: .seconds(1))
        figures.memoryMB.afterClosing = StoneBenchMemory.footprint()
    }

    // MARK: - Once kept

    private func measureKept(_ inputs: ClothBenchInputs) async {
        for timed in ClothBenchTimed.all {
            step("kept: \(timed.name)")
            do {
                let job = try job(timed, inputs)
                figures.pieces[timed.name]?.kept = try await ClothBenchKept.measure(
                    try await drawn(job), of: job, in: ClothBenchKept.folder)
            } catch {
                note("\(timed.name), kept", error)
            }
        }
    }

    /// Its engine is closed before the store is timed.
    private func drawn(_ job: ClothJob) async throws -> CGImage {
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        return try await engine.paint(job)
    }

    private func cost(_ engine: ClothEngine, _ job: ClothJob) async throws -> ClothBenchFigures.Cost {
        let start = clock.now
        let timings = try await engine.paintMeasured(job).timings
        return .init(timings, total: clock.now - start)
    }

    private func job(_ timed: ClothBenchTimed, _ inputs: ClothBenchInputs) throws -> ClothJob {
        let (piece, names) = try timed.make(inputs)
        return ClothJob(piece: piece, names: names, density: density, night: night)
    }

    /// A peak above the launch's rest, kept when it is the highest so far.
    private func aboveRest(_ peak: Double) -> Double {
        let above = peak - figures.memoryMB.beforeOpening
        figures.memoryMB.highestAboveRest = max(figures.memoryMB.highestAboveRest, above)
        return above
    }

    // MARK: - The pictures

    /// A sand is kept on its paper, as the web's are.
    private func keepPictures(_ inputs: ClothBenchInputs) async {
        step("pictures")
        do {
            let package = try ClothBenchPackage()
            figures.cloth = package.version
            try FileManager.default.createDirectory(at: Self.picturesURL, withIntermediateDirectories: true)
            let engine = try await ClothEngine.open()
            defer { engine.close() }
            for picture in try ClothBenchPicture.all(inputs, package) {
                for file in picture.files {
                    do {
                        let paper = file.night ? package.paper.night : package.paper.day
                        let drawn = try await picture.draw(
                            engine, density: density, night: file.night,
                            paper: picture.piece.material == "sand" ? paper : nil)
                        guard let png = UIImage(cgImage: drawn).pngData() else { throw CocoaError(.fileWriteUnknown) }
                        try png.write(to: Self.picturesURL.appendingPathComponent("\(file.name).png"))
                        figures.pictures += 1
                    } catch {
                        note(file.name, error)
                    }
                }
            }
        } catch {
            note("pictures", error)
        }
    }

    // MARK: - Small things

    private func note(_ what: String, _ error: Error) {
        let message = Self.describe(error)
        logger.error("\(what, privacy: .public): \(message, privacy: .public)")
        figures.errors[what] = message
    }

    static func describe(_ error: Error) -> String {
        (error as? ClothBenchError)?.errorDescription ?? String(describing: error)
    }

    /// Says where the run is, and keeps what it has found so far.
    private func step(_ name: String) {
        logger.notice("\(name, privacy: .public)")
        progress(name)
        do {
            try figures.write(to: Self.figuresURL)
        } catch {
            logger.error("figures not written: \(error.localizedDescription, privacy: .public)")
        }
    }
}

extension ClothPiece {
    /// Pieces of one material share their shaders.
    var material: String {
        switch self {
        case .band, .tongue: "cotton"
        case .patch: "patch"
        case .sand: "sand"
        }
    }
}
#endif
