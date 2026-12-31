import CoreGraphics
import Foundation
import Metal
import Testing
@testable import Pebbles

private let hasMetal = MTLCreateSystemDefaultDevice() != nil

@Suite("Cloth engine", .enabled(if: hasMetal))
struct ClothEngineTests {

    /// One engine for the tests that only draw. A test about the engine's own life opens its own.
    private static let drawer = Task { try await ClothEngine.open() }

    private func draw(_ job: ClothJob) async throws -> ClothPixels {
        try ClothPixels(try await Self.drawer.value.paint(job))
    }

    private static let pieces: [String: @Sendable () throws -> ClothJob] = [
        "band": { try ClothGolden.job(ClothGolden.six) },
        "cover by night": { try ClothGolden.job(ClothGolden.cover, night: true) },
        "round tongue": { ClothGolden.job(.tongue(ClothTongue(end: .round))) },
        "split tongue": { ClothGolden.job(.tongue(ClothTongue(end: .split)), night: true) },
        "cut patch": { ClothGolden.job(try ClothGolden.patch(stitching: .cut)) },
        "bordered patch": { ClothGolden.job(try ClothGolden.patch(stitching: .border)) },
        "lined patch": { ClothGolden.job(try ClothGolden.patch(stitching: .line)) },
        "sewn patch": { ClothGolden.job(try ClothGolden.patch(scallop: [[214, 166, 74]])) },
        "sand": { ClothGolden.job(try ClothGolden.sand("type")) }
    ]

    @Test("draws every piece", arguments: pieces.keys.sorted())
    func drawsEveryPiece(name: String) async throws {
        let make = try #require(Self.pieces[name])
        let job = try make()
        let plan = try ClothScript(bundle: .main).plan(job)
        let image = try await Self.drawer.value.paint(job)
        #expect(image.width == plan.width && image.height == plan.height)
        #expect(image.alphaInfo == .premultipliedLast && image.colorSpace?.name == CGColorSpace.sRGB)
        let pixels = try ClothPixels(image)
        #expect(pixels[0, 0][3] == 0)
        let alphas = stride(from: 3, to: pixels.bytes.count, by: 4).map { pixels.bytes[$0] }
        if case .sand = job.piece {
            // A layer of light and shade: furrows, and most of the paper seen through it.
            #expect(alphas.contains { $0 > 20 } && alphas.filter { $0 < 128 }.count > alphas.count / 2)
        } else {
            #expect(pixels[pixels.width / 2, pixels.height / 2][3] == 255)
        }
        // Premultiplied: no colour above its alpha, so no bright fringe.
        let over = stride(from: 0, to: pixels.bytes.count, by: 4).filter { at in
            pixels.bytes[at..<at + 3].contains { $0 > pixels.bytes[at + 3] }
        }
        #expect(over.isEmpty)
    }

    @Test("an empty or broken drawing leaves the cloth bare", arguments: [nil, [], ["not a path"], ["M10,10 L"]])
    func drawsBareCloth(paths: [String]?) async throws {
        let strokes = paths?.map { GlyphStroke(d: $0, width: 6) }
        let mark = ClothBand.Mark(x: 100, side: 54, strokes: strokes)
        let band = ClothBand(width: 200, height: 146, centre: 76, ends: false, marks: [mark], names: nil)
        let bare = ClothBand(width: 200, height: 146, centre: 76, ends: false, marks: [], names: nil)
        #expect(try await draw(ClothGolden.job(.band(band))).bytes == draw(ClothGolden.job(.band(bare))).bytes)
    }

    /// The long band is cut in many columns, a patch of 54 points in two.
    @Test("columns leave no seam", arguments: [false, true], [false, true])
    func columnsLeaveNoSeam(night: Bool, patch: Bool) async throws {
        let job = patch
            ? ClothGolden.job(try ClothGolden.patch(), night: night)
            : try ClothGolden.job(ClothGolden.twelve, night: night)
        let joins = try ClothScript(bundle: .main).plan(job).columns.dropFirst().map(\.x)
        try #require(patch ? joins.count == 1 : joins.count > 1)
        let pixels = try await draw(job)
        /// The mean difference between a pixel column and the one before it.
        func step(_ column: Int) -> Double {
            let sum = (0..<pixels.height).reduce(0) { sum, row in
                sum + zip(pixels[column, row], pixels[column - 1, row]).reduce(0) { $0 + abs($1.0 - $1.1) }
            }
            return Double(sum) / Double(pixels.height)
        }
        for join in joins {
            let around = (step(join - 1) + step(join + 1)) / 2
            // The cloth's own threads fall on some joins. `columnsAgree` is the strict test: this one sees a gap.
            #expect(step(join) <= 2 * around, "at \(join): \(step(join)), \(around) around")
        }
    }

    /// The same band with more bare cloth after it is cut in other places, and must be the same as far as it goes.
    @Test("a pixel does not depend on where the columns are cut", arguments: [false, true])
    func columnsAgree(night: Bool) async throws {
        let job = try ClothGolden.job(ClothGolden.twelve, night: night)
        let band = try #require({ if case .band(let band) = job.piece { band } else { nil } }())
        let longer = ClothJob(
            piece: .band(ClothBand(
                width: band.width + 200, height: band.height, centre: band.centre, ends: band.ends, marks: band.marks,
                names: band.names)),
            names: job.names, density: job.density, night: job.night)
        let script = try ClothScript(bundle: .main)
        let joins = Set(try script.plan(job).columns.map(\.x).dropFirst())
        #expect(joins.isDisjoint(with: try script.plan(longer).columns.map(\.x)))
        let one = try await draw(job), other = try await draw(longer)
        var farthest = 0
        for row in 0..<one.height {
            let from = row * one.width * 4, start = row * other.width * 4
            // Its last pixel has nothing beside it, where the longer band goes on.
            for at in 0..<(one.width - 1) * 4 {
                farthest = max(farthest, abs(Int(one.bytes[from + at]) - Int(other.bytes[start + at])))
            }
        }
        // A rounding of the last bit, and no more.
        #expect(farthest <= 1)
    }

    @Test("each stitching has its own picture, and a job always the same one")
    func followsTheStitching() async throws {
        var pictures: Set<[UInt8]> = []
        for stitching in ClothPatch.Stitching.allCases {
            let job = ClothGolden.job(try ClothGolden.patch(stitching: stitching))
            let picture = try await draw(job).bytes
            #expect(try await draw(job).bytes == picture)
            pictures.insert(picture)
        }
        #expect(pictures.count == 4)
    }

    /// Only the strip changes with the names, and each name shows under its own person.
    @Test("the names are sewn where they belong")
    func namesInPlace() async throws {
        let job = try ClothGolden.job(ClothGolden.six)
        let flower = ClothLetters.sewn("🌸", size: 16)
        let unnamed = job.names.map { ClothName(text: flower, centre: $0.centre, size: $0.size) }
        let with = try await draw(job)
        let without = try await draw(ClothJob(piece: job.piece, names: unnamed, density: 3, night: false))
        var changed: [Int: Int] = [:]
        for row in 0..<with.height {
            for column in 0..<with.width where with.distance(column, row, to: without) > 60 {
                #expect((120 * 3..<146 * 3).contains(row))
                let place = Double(column) / 3 - 12
                let nearest = try #require(job.names.indices.min {
                    abs(job.names[$0].centre - place) < abs(job.names[$1].centre - place)
                })
                let name = job.names[nearest]
                #expect(abs(name.centre - place) <= ClothLetters.width(name.text, size: name.size) / 2 + 2)
                changed[nearest, default: 0] += 1
            }
        }
        #expect(changed.count == 6 && changed.values.allSatisfy { $0 > 200 })
    }

    /// The script sews the names its alphabet knows, and leaves the app the others alone.
    @Test("a band says its names to the script, which says which the app must still write")
    func namesGoToTheScript() throws {
        let script = try ClothScript(bundle: .main)
        func plan(_ texts: [String]) throws -> ClothPlan {
            let names = texts.enumerated().map {
                ClothName(text: $0.element, centre: 60 + 100 * Double($0.offset), size: 17)
            }
            let band = ClothBand(
                width: 393, height: 150, centre: 84, ends: false, marks: [], names: .init(top: 114, height: 26))
            return try script.plan(ClothJob(piece: .band(band), names: names, density: 3, night: false))
        }
        let sewn = try plan(["Mara", "Zoé"])
        #expect(sewn.unsewn == [])
        #expect(sewn.columns.allSatisfy { $0.letters == nil })
        #expect(sewn.thread != nil)
        let mixed = try plan(["Mara", "李娜", "Zoé 李"])
        #expect(mixed.unsewn == [1, 2])
        #expect(mixed.columns.allSatisfy { $0.letters != nil })
    }

    @Test("names without a strip to write them in are refused, not lost")
    func namesNeedAStrip() async throws {
        let engine = try await Self.drawer.value
        let name = ClothName(text: "Elio", centre: 50, size: 16)
        let job = ClothJob(piece: .tongue(ClothTongue(end: .round)), names: [name], density: 3, night: false)
        await #expect(throws: ClothError.self) { try await engine.paint(job) }
    }

    /// An L: its ink is at the left and at the foot. Mirrored either way, it would not be.
    @Test("the drawing stands the right way round")
    func drawingUpright() async throws {
        let strokes = [GlyphStroke(d: "M40,20 L40,180 L170,180", width: 6)]
        let with = try await draw(ClothGolden.job(try ClothGolden.patch(stitching: .cut, strokes: strokes)))
        let without = try await draw(ClothGolden.job(try ClothGolden.patch(stitching: .cut, strokes: [])))
        var columns: [Int] = [], rows: [Int] = []
        for row in 0..<with.height {
            for column in 0..<with.width where with.distance(column, row, to: without) > 200 {
                columns.append(column)
                rows.append(row)
            }
        }
        try #require(columns.count > 500)
        let middle = (column: (columns.min()! + columns.max()!) / 2, row: (rows.min()! + rows.max()!) / 2)
        #expect(columns.filter { $0 < middle.column }.count > columns.count * 6 / 10)
        #expect(rows.filter { $0 > middle.row }.count > rows.count * 6 / 10)
    }
}

/// The engine's own life.
extension ClothEngineTests {
    private static let tongue = ClothGolden.job(.tongue(ClothTongue(end: .round)), density: 1)

    @Test("a task cancelled while it waits behind another picture does not draw")
    func cancelledInTheQueue() async throws {
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        let release = engine.holdQueue()
        let first = Task { try await engine.paint(Self.tongue) }
        await engine.waitForAsks(1)
        let second = Task { try await engine.paint(Self.tongue) }
        await engine.waitForAsks(2)
        second.cancel()
        release.signal()
        _ = try await first.value
        await #expect(throws: CancellationError.self) { try await second.value }
    }

    @Test("closing finishes what was asked, frees the script and the painter, and refuses what comes after")
    func closed() async throws {
        let engine = try await ClothEngine.open()
        let held = try await engine.watchCore()
        #expect(held.script != nil && held.painter != nil)
        let release = engine.holdQueue()
        let before = Task { try await engine.paint(Self.tongue) }
        await engine.waitForAsks(2)
        engine.close()
        engine.close()
        release.signal()
        #expect(try await before.value.width == 196)
        do {
            _ = try await engine.paint(Self.tongue)
            Issue.record("a closed engine answered")
        } catch ClothError.unavailable {}
        #expect(held.script == nil && held.painter == nil)
    }

    /// Its memory is what the GPU drew in: nothing drawn later may land there, and it must outlive the engine.
    @Test("a picture is its own, whatever is drawn after it and once the engine is gone")
    func pictureKeepsItsMemory() async throws {
        let engine = try await ClothEngine.open()
        let held = try await engine.watchCore()
        let picture = try await engine.paint(Self.tongue)
        let bytes = try ClothPixels(picture).bytes
        #expect(bytes.contains { $0 != 0 })
        for night in [true, false, true] {
            _ = try await engine.paint(ClothGolden.job(.tongue(ClothTongue(end: .round)), density: 1, night: night))
        }
        engine.close()
        await #expect(throws: ClothError.self) { try await engine.paint(Self.tongue) }
        #expect(held.painter == nil)
        #expect(try ClothPixels(picture).bytes == bytes)
    }

    @Test("a refused job says why, and the next one is drawn")
    func refused() async throws {
        let engine = try await Self.drawer.value
        do {
            _ = try await engine.paint(ClothGolden.job(.tongue(ClothTongue(end: .round)), density: 9))
            Issue.record("a density of nine was drawn")
        } catch ClothError.script(let why) {
            #expect(why.contains("density"))
        }
        // Not a number JSON can hold: refused before the script, and the same way.
        do {
            _ = try await engine.paint(ClothGolden.job(.tongue(ClothTongue(end: .round)), density: .nan))
            Issue.record("a density of no number was drawn")
        } catch ClothError.script {}
        // Wider than a phone's textures.
        let endless = ClothBand(width: 6000, height: 146, centre: 76, ends: false, marks: [], names: nil)
        // The job's fault, not the graphics': whoever counts the graphics' failures must not count it.
        do {
            _ = try await engine.paint(ClothGolden.job(.band(endless)))
            Issue.record("a band of 6,000 points was drawn")
        } catch ClothError.script {}
        _ = try await engine.paint(Self.tongue)
    }

    @Test("the engine tells what a picture cost")
    func measured() async throws {
        let timings = try await Self.drawer.value.paintMeasured(try ClothGolden.job(ClothGolden.cover)).timings
        #expect(timings.script > .zero && timings.letters > .zero && timings.gpu > .zero && timings.cpu > .zero)
    }

    @Test("the background's refusal is told apart from other failures of the graphics")
    func failures() {
        func failure(_ code: MTLCommandBufferError.Code) -> ClothError {
            ClothPainter.failure(NSError(domain: MTLCommandBufferErrorDomain, code: Int(code.rawValue)))
        }
        if case .interrupted = failure(.notPermitted) {} else { Issue.record("not interrupted") }
        if case .gpu = failure(.timeout) {} else { Issue.record("not a gpu error") }
        if case .gpu = ClothPainter.failure(nil) {} else { Issue.record("not a gpu error") }
    }
}

private extension ClothEngine {
    /// Returns once `count` calls have been handed to the queue.
    func waitForAsks(_ count: Int) async {
        while asks < count { await Task.yield() }
    }
}
