import CoreGraphics
import Foundation
import Metal
import Testing
@testable import Pebbles

private let hasMetal = MTLCreateSystemDefaultDevice() != nil

private struct Pixel {
    let r, g, b, a: Int

    func distance(to other: Pixel) -> Int { abs(r - other.r) + abs(g - other.g) + abs(b - other.b) }
}

/// A drawn picture's bytes, RGBA, row 0 at the top.
private struct Pixels {
    let side: Int
    let bytes: [UInt8]

    init(_ image: CGImage) throws {
        side = image.width
        let data = try #require(image.dataProvider?.data) as Data
        try #require(image.width == image.height && image.bytesPerRow == image.width * 4)
        bytes = [UInt8](data)
    }

    subscript(column: Int, row: Int) -> Pixel {
        let at = (row * side + column) * 4
        return Pixel(r: Int(bytes[at]), g: Int(bytes[at + 1]), b: Int(bytes[at + 2]), a: Int(bytes[at + 3]))
    }
}

@Suite("Stone engine", .enabled(if: hasMetal))
struct StoneEngineTests {

    private static let materials = Array(StoneGolden.materialRows.keys).sorted()

    private func job(_ inputs: StoneInputs, night: Bool = false) -> StoneJob {
        StoneJob(inputs: inputs, density: 3, night: night)
    }

    @Test("paints a stone", arguments: materials)
    func paintsAStone(material: String) async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let inputs = try StoneGolden.inputs(of: material)
        #expect(try await engine.material(inputs) == material)
        try await engine.prepare(material: material)
        let image = try await engine.paint(job(inputs))
        #expect(image.alphaInfo == .premultipliedLast)
        #expect(image.colorSpace?.name == CGColorSpace.sRGB)
        let pixels = try Pixels(image)
        #expect(pixels.side == 432) // 1.5 × 96 points × 3
        #expect(pixels[216, 216].a == 255)
        #expect(pixels[0, 0].a == 0)
        // Premultiplied: no colour above its alpha, so no bright fringe.
        let over = stride(from: 0, to: pixels.bytes.count, by: 4).filter { at in
            pixels.bytes[at..<at + 3].contains { Int($0) > Int(pixels.bytes[at + 3]) + 1 }
        }
        #expect(over.isEmpty)
    }

    /// The opaque pixels are about the cells inside the outline's field, and not the field flipped.
    @Test("the stone stands the right way up", arguments: materials)
    func upright(material: String) async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let inputs = try StoneGolden.inputs(of: material)
        let pixels = try Pixels(try await engine.paint(job(inputs)))
        let script = try StoneScript(bundle: .main)
        let plan = try script.plan(job(inputs))
        let field = try script.field(plan.outline).withUnsafeBytes { Array($0.bindMemory(to: Float.self)) }

        /// The distance to the outline at a point in stone units, positive inside. Row 0 at the lowest y.
        func inside(_ x: Double, _ y: Double) -> Float {
            let column = min(255, max(0, Int((x + 1.6) / 3.2 * 256)))
            let row = min(255, max(0, Int((y + 1.6) / 3.2 * 256)))
            return field[(row * 256 + column) * 2]
        }

        var wrong = 0, flipped = 0
        for row in stride(from: 0, to: pixels.side, by: 3) {
            for column in stride(from: 0, to: pixels.side, by: 3) {
                let x = (Double(column) + 0.5) / Double(pixels.side) * 3 - 1.5
                let y = 1.5 - (Double(row) + 0.5) / Double(pixels.side) * 3
                let opaque = pixels[column, row].a == 255
                // The edge is nicked and antialiased: only cells well clear of it are asked about.
                if inside(x, y) > 0.06 && !opaque { wrong += 1 }
                if inside(x, y) < -0.06 && opaque { wrong += 1 }
                if (inside(x, -y) > 0.06 && !opaque) || (inside(x, -y) < -0.06 && opaque) { flipped += 1 }
            }
        }
        // Broken stones bite into their outline, so a few cells disagree; flipped, many more do.
        #expect(wrong * 3 < flipped, "\(wrong) wrong, \(flipped) flipped")
    }

    /// An L: its ink is at the left and at the bottom. Mirrored either way, it would not be.
    @Test("the sign stands the right way round")
    func signUpright() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let strokes = [GlyphStroke(d: "M40,20 L40,180 L170,180", width: 6)]
        let signed = try StoneGolden.inputs(of: "nicolo", displayed: 200, strokes: strokes)
        let bare = try StoneGolden.inputs(of: "nicolo", displayed: 200, keepSign: false)
        let with = try Pixels(try await engine.paint(job(signed)))
        let without = try Pixels(try await engine.paint(job(bare)))

        var changed: [(column: Int, row: Int)] = []
        for row in 0..<with.side {
            for column in 0..<with.side where with[column, row].distance(to: without[column, row]) > 90 {
                changed.append((column, row))
            }
        }
        try #require(changed.count > 500)
        let columns = changed.map(\.column), rows = changed.map(\.row)
        let middle = (column: (columns.min()! + columns.max()!) / 2, row: (rows.min()! + rows.max()!) / 2)
        #expect(changed.filter { $0.column < middle.column }.count > changed.count * 6 / 10)
        #expect(changed.filter { $0.row > middle.row }.count > changed.count * 6 / 10)
    }

    @Test("day and night differ")
    func dayAndNight() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let inputs = try StoneGolden.inputs(of: "onyx")
        let day = try Pixels(try await engine.paint(job(inputs)))
        let night = try Pixels(try await engine.paint(job(inputs, night: true)))
        #expect(day.bytes != night.bytes)
    }

    @Test("thirteen signs in turn are drawn, and the first again, the same")
    func moreSignsThanAreKept() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let jobs = try (0..<13).map { i in
            let strokes = [GlyphStroke(d: "M20,\(20 + i * 12) L180,\(180 - i * 12)", width: 6)]
            return job(try StoneGolden.inputs(of: "veined-pebble", displayed: 34, strokes: strokes))
        }
        var pictures: [[UInt8]] = []
        for job in jobs { pictures.append(try Pixels(try await engine.paint(job)).bytes) }
        #expect(Set(pictures).count == 13)
        #expect(try Pixels(try await engine.paint(jobs[0])).bytes == pictures[0])
    }

    @Test("a cancelled task does not draw")
    func cancelled() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let asked = job(try StoneGolden.inputs(of: "onyx"))
        let task = Task {
            withUnsafeCurrentTask { $0?.cancel() }
            return try await engine.paint(asked)
        }
        await #expect(throws: CancellationError.self) { try await task.value }
        _ = try await engine.paint(asked)
    }

    @Test("a closed engine refuses every call")
    func closed() async throws {
        let engine = try await StoneEngine.open()
        let asked = job(try StoneGolden.inputs(of: "onyx"))
        _ = try await engine.paint(asked)
        engine.close()
        engine.close()
        func refused(_ call: () async throws -> Void) async {
            do {
                try await call()
                Issue.record("a closed engine answered")
            } catch StoneEngineError.unavailable {
            } catch {
                Issue.record(error)
            }
        }
        await refused { _ = try await engine.paint(asked) }
        await refused { _ = try await engine.material(asked.inputs) }
        await refused { try await engine.prepare(material: "onyx") }
    }

    @Test("a picture can be asked for before anything was prepared, and a shader that is not there is an error")
    func outOfOrder() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        await #expect(throws: StoneEngineError.self) { try await engine.prepare(material: "amber") }
        _ = try await engine.paint(job(try StoneGolden.inputs(of: "hot-crack", displayed: 34)))
    }

    @Test("the engine tells what a painting cost")
    func measured() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let asked = job(try StoneGolden.inputs(of: "malachite"))
        let first = try await engine.paintMeasured(asked).timings
        let second = try await engine.paintMeasured(asked).timings
        #expect(first.layout > .zero && first.drawing > .zero && first.pipelines > .zero)
        #expect(second.pipelines == .zero)
    }

    @Test("the background's refusal is told apart from other failures of the graphics")
    func failures() {
        func failure(_ code: MTLCommandBufferError.Code) -> StoneEngineError {
            StonePainter.failure(NSError(domain: MTLCommandBufferErrorDomain, code: Int(code.rawValue)))
        }
        if case .interrupted = failure(.notPermitted) {} else { Issue.record("not interrupted") }
        if case .gpu = failure(.timeout) {} else { Issue.record("not a gpu error") }
        if case .gpu = StonePainter.failure(nil) {} else { Issue.record("not a gpu error") }
    }
}
