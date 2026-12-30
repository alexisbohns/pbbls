#if DEBUG
import Foundation

/// What the bench found, written to `Documents/cloth-figures.json` as it goes. Times are milliseconds,
/// memory is megabytes of `phys_footprint` (`StoneBenchMemory`).
struct ClothBenchFigures: Codable {
    enum State: String, Codable { case running, done, failed }

    /// One picture. What the total has more than the four is the wait for the GPU to take the work and give it back.
    struct Cost: Codable {
        let scriptMs: Double
        let lettersMs: Double
        let gpuMs: Double
        let cpuMs: Double
        let totalMs: Double

        init(_ timings: ClothTimings, total: Duration) {
            scriptMs = timings.script.milliseconds
            lettersMs = timings.letters.milliseconds
            gpuMs = timings.gpu.milliseconds
            cpuMs = timings.cpu.milliseconds
            totalMs = total.milliseconds
        }
    }

    /// Its first picture, by an engine just opened: no pipeline built, no drawing read.
    struct First: Codable {
        /// The first of its material in this launch. Its shaders are compiled here only when `measuredBefore`
        /// is false. For the others iOS still has them, as when the app opens an engine again.
        var compilesShaders = false
        /// The names measured and the people placed, before the engine is asked. The launch's first loads the font.
        var placingMs = 0.0
        var openingMs = 0.0
        var cost: Cost?
        /// Just before its engine is opened, once opened, and the highest until its picture is there.
        var restMB = 0.0
        var openedMB = 0.0
        var peakMB = 0.0
        /// The peak above the launch's own rest.
        var aboveRestMB = 0.0
        /// The peak above `restMB`: this picture's, its engine included. It can be understated, when it
        /// reuses memory that `restMB` still held: `aboveRestMB` is the figure for the limit.
        var ownRiseMB = 0.0
    }

    /// Twenty more on one engine, its pipelines built, each with drawings the script has not read.
    /// Each median is taken on its own, so they do not add up to the total's.
    struct Warm: Codable {
        let total: StoneBenchFigures.Spread?
        let script: StoneBenchFigures.Spread?
        let letters: StoneBenchFigures.Spread?
        let gpu: StoneBenchFigures.Spread?
        let cpu: StoneBenchFigures.Spread?
        /// Just before the twenty, its engine open and its pipelines built.
        let restMB: Double
        let peakMB: Double
        let aboveRestMB: Double
        /// The peak above `restMB`. It can be understated, as a first's: `aboveRestMB` is the figure for the limit.
        let ownRiseMB: Double

        init(_ costs: [Cost], rest: Double, peak: Double, aboveRest: Double) {
            func spread(_ part: KeyPath<Cost, Double>) -> StoneBenchFigures.Spread? {
                .init(costs.enumerated().map { (name: "run \($0 + 1)", ms: $1[keyPath: part]) })
            }
            total = spread(\.totalMs)
            script = spread(\.scriptMs)
            letters = spread(\.lettersMs)
            gpu = spread(\.gpuMs)
            cpu = spread(\.cpuMs)
            restMB = rest
            peakMB = peak
            aboveRestMB = aboveRest
            ownRiseMB = peak - rest
        }
    }

    struct Piece: Codable {
        /// Its place in the run.
        let order: Int
        var first: First?
        var warm: Warm?
        var kept: ClothBenchKept?
    }

    struct Memory: Codable {
        /// The launch's rest, which every `aboveRestMB` counts from.
        var beforeOpening = 0.0
        var afterOpening = 0.0
        var highestAboveRest = 0.0
        /// One second after the last engine of the measures was closed.
        var afterClosing = 0.0
    }

    var state = State.running
    /// The token of the launch, so that an earlier file is not taken for this one.
    var run = ""
    var device = ""
    var system = ""
    /// The engine's version, from `cloth-version.json`.
    var cloth = ""
    var density = 0.0
    var night = false
    /// The bench had already measured on this install: iOS may have kept the shaders.
    var measuredBefore = false
    /// Started from the page, whose gallery had drawn before: no first is a first.
    var fromGallery = false
    var openingMs = 0.0
    var pieces: [String: Piece] = [:]
    var memoryMB = Memory()
    var pictures = 0
    /// By piece, by picture's file, or by step.
    var errors: [String: String] = [:]

    /// What the store costs, a line for each piece, in their order.
    var keptLines: String {
        pieces.sorted { $0.value.order < $1.value.order }
            .compactMap { name, piece in piece.kept.map { "\(name): \($0.line)" } }.joined(separator: "\n")
    }

    func write(to url: URL) throws {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        try encoder.encode(self).write(to: url, options: .atomic)
    }
}

extension Duration {
    var milliseconds: Double { self / .milliseconds(1) }
}
#endif
