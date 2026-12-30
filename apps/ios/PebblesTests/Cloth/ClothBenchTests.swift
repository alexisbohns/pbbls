import Foundation
import Testing
@testable import Pebbles

@Suite("Cloth bench")
struct ClothBenchTests {
    private static let inputsURL = ClothGolden.root.appendingPathComponent("packages/cloth/golden/inputs.json")
    private let inputs = Result { try ClothBenchInputs.load(from: inputsURL) }

    @Test("times the approved bands, as the engine's tests draw them")
    func bands() throws {
        let inputs = try inputs.get()
        for (band, recipe) in [
            (try ClothBenchBand.cover(inputs), ClothGolden.cover), (try .six(inputs), ClothGolden.six),
            (try .twelve(inputs), ClothGolden.twelve)
        ] {
            let (piece, names) = try band.placed(inputs)
            let expected = try ClothGolden.band(recipe)
            #expect(piece == expected.piece && names == expected.names)
        }
    }

    @Test("can make everything it times and every picture it keeps")
    func everything() throws {
        let inputs = try inputs.get()
        for timed in ClothBenchTimed.all { _ = try timed.make(inputs) }
        #expect(ClothBenchTimed.all.count == 11 && Set(ClothBenchTimed.all.map(\.name)).count == 11)
        // The thirty approved ones, and the band of twelve.
        let files = try ClothBenchPicture.all(inputs, ClothBenchPackage()).flatMap(\.files).map(\.name)
        #expect(files.count == 31 && Set(files).count == 31)
    }

    @Test("says which file is missing")
    func missing() {
        let url = URL(fileURLWithPath: "/nowhere/Documents/golden/inputs.json")
        do {
            _ = try ClothBenchInputs.load(from: url)
            Issue.record("a missing file was read")
        } catch {
            #expect(ClothBench.describe(error).contains("Documents/golden/inputs.json is missing"))
        }
    }

    @Test("an unread drawing is another one for the script, and the same to the eye")
    func unread() throws {
        let patch = ClothPiece.patch(try inputs.get().patch())
        guard case .patch(let one) = patch.unread(piece: 0, run: 1), case .patch(let before) = patch else {
            Issue.record("not a patch")
            return
        }
        #expect(one.strokes?.map(\.d) == before.strokes?.map(\.d))
        #expect(one.radius == before.radius && one.threads == before.threads && one.stitching == before.stitching)
    }

    @Test("no two warm runs share a drawing, not even those of two pieces")
    func neverRead() throws {
        let inputs = try inputs.get()
        var seen: Set<[GlyphStroke]> = []
        for (index, timed) in ClothBenchTimed.all.enumerated() {
            let piece = try timed.make(inputs).piece
            // 0 is the piece as it is: the untimed picture before the twenty.
            for run in 0...ClothBench.runs {
                let asked = run == 0 ? piece : piece.unread(piece: index, run: run)
                let drawings: Set<[GlyphStroke]> = switch asked {
                case .band(let band): Set(band.marks.compactMap(\.strokes))
                case .patch(let patch): Set([patch.strokes].compactMap { $0 })
                case .tongue, .sand: []
                }
                if run > 0 { #expect(seen.isDisjoint(with: drawings), "\(timed.name), run \(run)") }
                seen.formUnion(drawings)
            }
        }
        #expect(seen.count > ClothBench.runs * 6)
    }

    @Test("splits a picture's time, and gives the median and the worst of the runs")
    func figures() throws {
        let costs = (1...20).map { run in
            ClothBenchFigures.Cost(
                ClothTimings(
                    script: .milliseconds(run), letters: .milliseconds(2), gpu: .milliseconds(3),
                    cpu: .milliseconds(4)),
                total: .milliseconds(run + 10))
        }
        var figures = ClothBenchFigures()
        figures.run = "a token"
        figures.pieces["band"] = .init(order: 0, warm: .init(costs, rest: 45, peak: 50, aboveRest: 30))
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID()).json")
        defer { try? FileManager.default.removeItem(at: url) }
        try figures.write(to: url)

        // As `run.sh` looks for them.
        let written = try String(contentsOf: url, encoding: .utf8)
        #expect(written.contains(#""run" : "a token""#) && written.contains(#""state" : "running""#))
        let warm = try #require(
            try JSONDecoder().decode(ClothBenchFigures.self, from: Data(contentsOf: url)).pieces["band"]?.warm)
        #expect(warm.total?.count == 20 && warm.total?.medianMs == 21 && warm.total?.maxMs == 30)
        #expect(warm.total?.worst == "run 20" && warm.script?.maxMs == 20 && warm.letters?.medianMs == 2)
        #expect(warm.gpu?.medianMs == 3 && warm.cpu?.medianMs == 4 && warm.aboveRestMB == 30 && warm.ownRiseMB == 5)
    }

    @Test("times a kept picture, and leaves nothing of it")
    func kept() async throws {
        let root = ClothSamples.folder()
        let kept = try await ClothBenchKept.measure(
            try StoneSamples.picture(side: 200), of: ClothSamples.job(), in: root)

        #expect(kept.read?.count == ClothBench.runs && kept.draw?.count == ClothBench.runs)
        #expect(kept.drawAgain?.count == ClothBench.runs)
        #expect(kept.writeMs > 0 && kept.readFirstMs > 0 && kept.drawFirstMs > 0)
        // A header and very flat pixels.
        #expect(kept.fileKB > 0.04 && kept.fileKB < 200 * 200 * 4 / 1024)
        #expect(!FileManager.default.fileExists(atPath: root.path))
    }

    @Test("says so when a picture was not kept, and leaves nothing of it")
    func notKept() async throws {
        let root = ClothSamples.folder()
        // It has no name.
        await #expect(throws: ClothBenchError.self) {
            _ = try await ClothBenchKept.measure(
                try StoneSamples.picture(), of: ClothSamples.job(density: .nan), in: root)
        }
        #expect(!FileManager.default.fileExists(atPath: root.path))
    }
}
