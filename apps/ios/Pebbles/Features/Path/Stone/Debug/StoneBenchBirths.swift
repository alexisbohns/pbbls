#if DEBUG
import CoreGraphics
import Foundation

/// The births on a phone (#1939): how soon each of the 23 pairs of a stone and a birth gives its first image, how many
/// it gives in a second, and what it holds. Then five images of each, as `births-page.ts` draws and names the web's.
/// Writes `births.json` and `births/`.
@MainActor
struct StoneBenchBirths {
    private struct Golden: Decodable {
        struct Birth: Decodable { let input: Input }
        struct Input: Decodable {
            let positiveness, intensity: Int
            let families: [String]
            let sign: String?
        }
        let drawings: [String: [GlyphStroke]]
        let births: [Birth]
    }

    private struct Pair: Encodable {
        var name = ""
        /// Milliseconds: what it needs built, then ready to draw, then its first image. The last is the stone at rest.
        var prepare = 0.0
        var open = 0.0
        var first = 0.0
        var last = 0.0
        /// Until its first image, opened again.
        var again = 0.0
        /// While it plays, an image a frame of the screen at most.
        var imagesPerSecond = 0.0
        var draw: StoneBenchFigures.Spread?
        var memoryMB = 0.0
    }

    private struct Figures: Encodable {
        let run: String
        let device: String
        let density: Double
        let displayed: Int
        var state = "running"
        var thermalBefore = ProcessInfo.processInfo.thermalState.rawValue
        var thermalAfter = 0
        var pairs: [Pair] = []
        var pictures = 0
        var errors: [String] = []
    }

    let token: String
    let device: String
    let density: Double
    let say: (String) -> Void

    private static let pairs = 23
    /// The widest a stone is during the ceremony.
    private static let hero = 168
    private static let compared = (displayed: 96, density: 2.0)
    /// The film is played this much faster, so that the run takes two minutes: its images cost the same.
    private static let hurry = 2.0
    private static let clock = ContinuousClock()

    func run() async {
        var figures = Figures(run: token, device: device, density: density, displayed: Self.hero)
        do {
            for (row, inputs) in try stones(Self.hero).enumerated() {
                do {
                    let pair = try await play(inputs)
                    figures.pairs.append(pair)
                    say("\(row) \(pair.name): \(Int(pair.imagesPerSecond)) images a second")
                } catch {
                    figures.errors.append("birth \(row): \(StoneBench.describe(error))")
                }
                figures.thermalAfter = ProcessInfo.processInfo.thermalState.rawValue
                write(figures)
            }
            say("pictures")
            let stones = try stones(Self.compared.displayed)
            figures.pictures = try await Task.detached { try Self.draw(stones) }.value
        } catch {
            figures.errors.append(StoneBench.describe(error))
        }
        figures.state = "done"
        write(figures)
        say("done")
    }

    /// A new engine for each: what is built for one must not serve another.
    private func play(_ inputs: StoneInputs) async throws -> Pair {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let job = StoneJob(inputs: inputs, density: density, night: false)
        var pair = Pair()
        let before = StoneBenchMemory.footprint()
        pair.prepare = try await Self.timed { try await engine.prepareBirth(like: inputs) }.milliseconds
        let (birth, open) = try await Self.timed { try await engine.birth(job) }
        pair.open = open
        pair.name = "\(try await engine.material(inputs)) \(birth.film.id)"
        pair.first = try await Self.timed { try await birth.draw(at: 0) }.milliseconds

        var draws: [(name: String, ms: Double)] = []
        let ends = birth.film.clock.ends
        let start = Self.clock.now
        while true {
            let seconds = StoneBench.milliseconds(Self.clock.now - start) / 1000 * Self.hurry
            guard seconds < ends else { break }
            let began = Self.clock.now
            let drawn = try await Self.timed { try await birth.draw(at: seconds) }.milliseconds
            draws.append((String(format: "%.1f s", seconds), drawn))
            try await Task.sleep(until: began + .microseconds(16_600), tolerance: .zero, clock: Self.clock)
        }
        pair.imagesPerSecond = Double(draws.count) / (StoneBench.milliseconds(Self.clock.now - start) / 1000)
        pair.draw = StoneBenchFigures.Spread(draws)
        pair.last = try await Self.timed { try await birth.draw(at: ends) }.milliseconds
        pair.memoryMB = StoneBenchMemory.footprint() - before
        birth.close()

        let (second, again) = try await Self.timed {
            let second = try await engine.birth(job)
            _ = try await second.draw(at: 0)
            return second
        }
        second.close()
        pair.again = again
        return pair
    }

    /// With all their samples, at the density of the web's. Not the engine: it draws the film's own, smaller.
    nonisolated private static func draw(_ stones: [StoneInputs]) throws -> Int {
        let folder = StoneBench.documents.appendingPathComponent("births")
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let (script, painter) = (try StoneScript(bundle: .main), try StonePainter(bundle: .main))
        var count = 0
        for (row, inputs) in stones.enumerated() {
            try autoreleasepool {
                let sheet = try script.birthSheet(
                    StoneJob(inputs: inputs, density: 2, night: false),
                    holdsShape: painter.holdsShape, holdsSign: painter.holdsSign)
                let birth = try painter.keepBirth(sheet)
                let clock = birth.film.clock
                let after = clock.ends - clock.closes
                let moments = [clock.begins * 0.7, (clock.begins + clock.closes) / 2, clock.closes + after * 0.45,
                               clock.closes + after * 0.9, clock.ends]
                for (index, seconds) in moments.enumerated() {
                    let pair = "\(sheet.stone.plan.material)-\(birth.film.id)"
                    let name = String(format: "%02d", row) + "-\(pair)-\(index).png"
                    try StoneBench.write(
                        painter.drawWhole(birth, at: seconds), to: folder.appendingPathComponent(name))
                    count += 1
                }
            }
        }
        return count
    }

    private func stones(_ displayed: Int) throws -> [StoneInputs] {
        let folder = StoneBench.documents.appendingPathComponent("golden")
        func read<T: Decodable>(_ type: T.Type, _ name: String) throws -> T {
            try JSONDecoder().decode(type, from: Data(contentsOf: folder.appendingPathComponent(name)))
        }
        let golden = try read(Golden.self, "births.json")
        let people = try read([String: [GlyphStroke]].self, "drawings.json")
        let signs = try read([String: [String]].self, "signs.json")
            .mapValues { $0.map { GlyphStroke(d: $0, width: 6) } }
        let drawings = golden.drawings.merging(people) { one, _ in one }.merging(signs) { one, _ in one }
        return golden.births.prefix(Self.pairs).map(\.input).map { input in
            StoneInputs(
                positiveness: input.positiveness, intensity: input.intensity, families: input.families,
                strokes: input.sign.flatMap { drawings[$0] },
                pebbleId: UUID(uuidString: "3f2504e0-4f89-41d3-9a0c-0305e82c3301") ?? UUID(), displayed: displayed)
        }
    }

    private static func timed<T>(_ work: () async throws -> T) async throws -> (value: T, milliseconds: Double) {
        let start = clock.now
        let value = try await work()
        return (value, StoneBench.milliseconds(clock.now - start))
    }

    private func write(_ figures: Figures) {
        do {
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
            let file = StoneBench.documents.appendingPathComponent("births.json")
            try encoder.encode(figures).write(to: file, options: .atomic)
        } catch {
            say("births.json was not written: \(error.localizedDescription)")
        }
    }
}
#endif
