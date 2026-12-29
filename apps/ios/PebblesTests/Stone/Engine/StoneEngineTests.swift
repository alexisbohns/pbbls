import CoreGraphics
import Foundation
import Metal
import Testing
@testable import Pebbles

private extension StoneEngine {
    /// Returns once `count` calls have been handed to the queue since `holdQueue`.
    func waitForAsks(_ count: Int) async {
        while asks < count { await Task.yield() }
    }
}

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

    /// One engine for the tests that only draw, so that each material's pipelines are
    /// built once. A test about the engine's own life opens its own.
    private static let drawer = Task { try await StoneEngine.open() }

    private static let materials = Array(StoneGolden.materialRows.keys).sorted()

    private func job(_ inputs: StoneInputs, night: Bool = false) -> StoneJob {
        StoneJob(inputs: inputs, density: 3, night: night)
    }

    @Test("paints a stone", arguments: materials)
    func paintsAStone(material: String) async throws {
        let engine = try await Self.drawer.value
        let inputs = try StoneGolden.inputs(of: material)
        #expect(try await engine.material(inputs) == material)
        try await engine.prepare(material: material)
        let image = try await engine.paint(job(inputs))
        #expect(image.alphaInfo == .premultipliedLast)
        #expect(image.colorSpace?.name == CGColorSpace.sRGB)
        let pixels = try Pixels(image)
        #expect(pixels.side == 198) // 1.5 × 44 points × 3
        #expect(pixels[99, 99].a == 255)
        #expect(pixels[0, 0].a == 0)
        // Premultiplied: no colour above its alpha, so no bright fringe.
        let over = stride(from: 0, to: pixels.bytes.count, by: 4).filter { at in
            pixels.bytes[at..<at + 3].contains { Int($0) > Int(pixels.bytes[at + 3]) + 1 }
        }
        #expect(over.isEmpty)
    }

    /// At rest the light gives the picture itself. While it moves, the same stone in the same place.
    @Test("a light drawn at rest is the picture, and a lean changes it", arguments: materials)
    func lights(material: String) async throws {
        let engine = try await Self.drawer.value
        let job = job(try StoneGolden.inputs(of: material))
        let picture = try Pixels(try await engine.paint(job))
        let light = try await engine.light(job)
        let still = try Pixels(try await light.draw(lean: .zero, moving: false))
        #expect(still.bytes == picture.bytes)
        let moving = try Pixels(try await light.draw(lean: .zero, moving: true))
        #expect(moving.side == picture.side * 2 / 3)
        #expect(Self.difference(moving, picture) < 8)
        #expect(Self.difference(moving, picture, flipped: true) > Self.difference(moving, picture) * 2)
        let leaning = try Pixels(try await light.draw(lean: SIMD2(1, 0), moving: false))
        #expect(Self.difference(leaning, picture) > 0.5)
        light.close()
        await #expect(throws: StoneEngineError.self) { try await light.draw(lean: .zero, moving: false) }
    }

    /// The mean distance of a pixel's channels, 0 to 255, each of `one` against the pixel of
    /// `other` at the same place, or at the place upside down.
    private static func difference(_ one: Pixels, _ other: Pixels, flipped: Bool = false) -> Double {
        var sum = 0
        for row in 0..<one.side {
            for column in 0..<one.side {
                let at = { (index: Int) in (2 * index + 1) * other.side / (2 * one.side) }
                let from = flipped ? one.side - 1 - row : row
                sum += one[column, row].distance(to: other[at(column), at(from)])
            }
        }
        return Double(sum) / Double(one.side * one.side * 4)
    }

    /// The opaque pixels are about the cells inside the outline's field, and not the field flipped.
    @Test("the stone stands the right way up", arguments: materials)
    func upright(material: String) async throws {
        let engine = try await Self.drawer.value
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
        let engine = try await Self.drawer.value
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

    @Test("a task cancelled while it waits behind another stone does not draw")
    func cancelledInTheQueue() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let asked = job(try StoneGolden.inputs(of: "onyx"))
        let release = engine.holdQueue()
        let first = Task { try await engine.paint(asked) }
        await engine.waitForAsks(1)
        let second = Task { try await engine.paint(asked) }
        await engine.waitForAsks(2)
        second.cancel()
        release.signal()
        _ = try await first.value
        await #expect(throws: CancellationError.self) { try await second.value }
    }

    @Test("closing finishes what was already asked, and refuses what comes after")
    func closedWithWorkQueued() async throws {
        let engine = try await StoneEngine.open()
        let asked = job(try StoneGolden.inputs(of: "onyx"))
        let release = engine.holdQueue()
        let before = Task { try await engine.paint(asked) }
        await engine.waitForAsks(1)
        engine.close()
        let after = Task { try await engine.paint(asked) }
        await engine.waitForAsks(2)
        release.signal()
        #expect(try await before.value.width == 198)
        await #expect(throws: StoneEngineError.self) { try await after.value }
    }

    @Test("closing frees the script and the painter")
    func closeFrees() async throws {
        let engine = try await StoneEngine.open()
        let asked = job(try StoneGolden.inputs(of: "onyx"))
        _ = try await engine.paint(asked)
        let held = try await engine.watchCore()
        #expect(held.script != nil && held.painter != nil)
        engine.close()
        // Queued behind the close, so it has run once this is refused.
        await #expect(throws: StoneEngineError.self) { try await engine.material(asked.inputs) }
        #expect(held.script == nil && held.painter == nil)
    }

    /// The means of the web's golden pictures of these rows, drawn at density 2: inside
    /// the stone, and over its half-transparent pixels. A red and blue swap moves the
    /// first, an alpha multiplied twice (on the GPU or by a wrong `CGImage`) the second.
    private static let webColours: [String: (opaque: [Double], half: [Double])] = [
        "starry-opal": ([171.0, 146.2, 160.7], [52.7, 44.7, 44.6]),
        "onyx": ([158.3, 149.3, 154.3], [89.9, 83.3, 84.9]),
        "malachite": ([73.3, 91.7, 137.0], [41.9, 50.8, 73.7]),
        "veined-pebble": ([100.9, 102.0, 98.1], [55.5, 55.2, 51.9]),
        "nicolo": ([84.6, 93.0, 100.8], [16.1, 19.2, 19.9]),
        "night-opal": ([67.8, 50.0, 36.7], [51.1, 43.7, 35.0]),
        "mended-basalt": ([52.0, 56.0, 56.8], [31.9, 32.9, 35.2]),
        "labradorite": ([44.5, 41.2, 48.0], [23.4, 21.5, 24.4]),
        "hot-crack": ([52.6, 38.3, 45.6], [7.2, 4.9, 5.8])
    ]

    @Test("the colours are the web's", arguments: materials)
    func colours(material: String) async throws {
        let engine = try await Self.drawer.value
        let row = try #require(StoneGolden.materialRows[material])
        let stone = try StoneGolden.stones()[row]
        let image = try await engine.paint(StoneJob(inputs: stone.inputs, density: 2, night: stone.night))
        // Drawn as a screen would, so that what the picture says of its alpha counts too.
        let side = image.width
        var bytes = [UInt8](repeating: 0, count: side * side * 4)
        let space = try #require(CGColorSpace(name: CGColorSpace.sRGB))
        bytes.withUnsafeMutableBytes { target in
            CGContext(
                data: target.baseAddress, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4,
                space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )?.draw(image, in: CGRect(x: 0, y: 0, width: side, height: side))
        }
        func mean(_ alphas: ClosedRange<UInt8>) -> [Double] {
            var sum = [0.0, 0.0, 0.0], count = 0.0
            for at in stride(from: 0, to: bytes.count, by: 4) where alphas.contains(bytes[at + 3]) {
                count += 1
                for channel in 0..<3 { sum[channel] += Double(bytes[at + channel]) }
            }
            return sum.map { $0 / max(count, 1) }
        }
        let want = try #require(Self.webColours[material])
        for (found, expected) in [(mean(255...255), want.opaque), (mean(128...254), want.half)] {
            #expect(zip(found, expected).allSatisfy { abs($0 - $1) <= 4 }, "\(found) ≠ \(expected)")
        }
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
        let engine = try await StoneEngine.open(qos: .userInitiated)
        defer { engine.close() }
        let asked = job(try StoneGolden.inputs(of: "malachite"))
        let first = try await engine.paintMeasured(asked).timings
        let second = try await engine.paintMeasured(asked).timings
        #expect(first.layout > .zero && first.drawing > .zero && first.pipelines > .zero)
        #expect(second.pipelines == .zero)
        // The GPU's own time and the CPU's, both parts of the drawing.
        #expect(second.gpu > .zero && second.cpu > .zero)
        #expect(second.gpu < second.drawing && second.cpu < second.drawing)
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

extension StoneEngineTests {

    @Test("pipelines asked for together are each built once, and one that is missing fails them all")
    func pipelinesSideBySide() throws {
        let resources = try StoneResources(bundle: .main)
        let wanted: [StoneResources.Request] = [
            .init("onyx_bake", [.rgba16Float, .rgba16Float]), .init("onyx_bake", [.rg16Float])
        ]
        let built = try resources.pipelines(wanted)
        #expect(built.count == 2 && built[0] !== built[1])
        let spent = resources.buildTime
        #expect(spent > .zero)
        let again = try resources.pipelines(wanted)
        #expect(zip(built, again).allSatisfy { $0 === $1 })
        #expect(resources.buildTime == spent)
        #expect(throws: StoneEngineError.self) {
            try resources.pipelines([.init("onyx_light", [.rgba8Unorm]), .init("amber_light", [.rgba8Unorm])])
        }
        // A format the shader cannot write into is the driver's refusal, not a crash.
        #expect(throws: StoneEngineError.self) { try resources.pipelines([.init("onyx_light", [.r32Uint])]) }
        // Refused by the driver among others, it loses none of those built with it.
        let kept = StoneResources.Request("nicolo_light", [.rgba8Unorm])
        #expect(throws: StoneEngineError.self) {
            try resources.pipelines([kept, .init("nicolo_light", [.r32Uint])])
        }
        let afterRefusal = resources.buildTime
        _ = try resources.pipelines([kept])
        #expect(resources.buildTime == afterRefusal)
    }
}
