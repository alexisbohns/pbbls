import CoreGraphics
import Foundation
import Metal
import Testing
@testable import Pebbles

@Suite("Stone births", .enabled(if: MTLCreateSystemDefaultDevice() != nil))
struct StoneBirthTests {
    private static let engine = Task { try await StoneEngine.open() }

    /// The 23 pairs of a stone and a birth: the golden births' first rows.
    private static let pairs = 0..<23

    private func job(_ inputs: StoneInputs) -> StoneJob { StoneJob(inputs: inputs, density: 3, night: false) }

    @Test("a birth is the package's: its name, its stone and its clock")
    func birthMatchesGolden() throws {
        let script = try StoneScript(bundle: .main)
        let births = try StoneGolden.births()
        try #require(births.count == 30)
        #expect(Set(births[Self.pairs].map { "\($0.material) \($0.id)" }).count == 23)
        for (row, golden) in births.enumerated() {
            let sheet = try script.birthSheet(job(golden.inputs), holdsShape: { _ in false }, holdsSign: { _ in false })
            let clock = sheet.birth.clock
            #expect(sheet.birth.id == golden.id && sheet.stone.plan.material == golden.material, "birth \(row)")
            #expect(try script.birthShaders(golden.inputs).light == sheet.birth.light)

            func check(_ name: String, _ found: [Double], _ want: Any?) throws {
                let want = try #require(want as? [Double] ?? (want as? Double).map { [$0] })
                #expect(found.count == want.count && zip(found, want).allSatisfy { abs($0 - $1) <= 2e-6 },
                        "birth \(row) \(name)")
            }
            try check("begins", [clock.begins], golden.clock["begins"])
            try check("closes", [clock.closes], golden.clock["closes"])
            try check("ends", [clock.ends], golden.clock["ends"])
            try check("shocks", clock.shocks, golden.clock["shocks"])
            try check("pressure", clock.pressure, golden.clock["pressure"])
            let strokes = try #require(golden.clock["strokes"] as? [[Double]])
            try check("strokes", clock.strokes.flatMap { [$0.at, $0.lasts] }, strokes.flatMap { $0.prefix(2) })

            // Nothing is cut before the tool, everything after it.
            #expect(sheet.image(at: 0).y == 0 && sheet.image(at: -1) == sheet.image(at: 0))
            #expect(sheet.image(at: clock.closes + 0.02).y == 1)
            #expect(sheet.image(at: clock.ends + 9) == SIMD4(1, 1, 0, 0))
        }
    }

    /// The picture is the middle of the birth's last image, which has more room around the stone.
    @Test("a birth ends on the stone's picture", arguments: pairs)
    func endsOnThePicture(row: Int) async throws {
        let engine = try await Self.engine.value
        let golden = try StoneGolden.births()[row]
        let picture = try Pixels(try await engine.paint(job(golden.inputs)))
        try await engine.prepareBirth(like: golden.inputs)
        let birth = try await engine.birth(job(golden.inputs))
        defer { birth.close() }
        let first = try Pixels(try await birth.draw(at: 0))
        let last = try Pixels(try await birth.draw(at: birth.film.clock.ends))
        #expect((picture.side, last.side, first.side) == (225, 285, 190))
        #expect(Self.difference(picture, last, room: 30) < 0.2)

        #expect(first[95, 95].a == 255 && first[0, 0].a == 0)
        // Just before its end it is the same stone, with fewer samples.
        let nearly = try Pixels(try await birth.draw(at: birth.film.clock.ends - 0.01))
        #expect(nearly.side == first.side)
        #expect(Self.distance(nearly, last) < 6)
        #expect(Self.distance(first, last) > Self.distance(nearly, last))
    }

    @Test("a birth that is closed draws no more and keeps nothing, and the engine goes on")
    func closedMidBirth() async throws {
        let engine = try await StoneEngine.open()
        defer { engine.close() }
        let inputs = try StoneGolden.births()[7].inputs
        let birth = try await engine.birth(job(inputs))
        _ = try await birth.draw(at: 1)
        birth.close()
        await #expect(throws: StoneEngineError.self) { try await birth.draw(at: 1.1) }
        _ = try await engine.paint(job(inputs))

        weak var kept: StonePainter.Birth?
        try autoreleasepool {
            let (script, painter) = (try StoneScript(bundle: .main), try StonePainter(bundle: .main))
            let sheet = try script.birthSheet(job(inputs), holdsShape: painter.holdsShape, holdsSign: painter.holdsSign)
            let made = try painter.keepBirth(sheet)
            kept = made
            _ = try painter.draw(made, at: 1)
        }
        #expect(kept == nil)
    }

    @Test("a birth outlived by its engine says so")
    func engineClosed() async throws {
        let engine = try await StoneEngine.open()
        let birth = try await engine.birth(job(try StoneGolden.births()[1].inputs))
        engine.close()
        await #expect(throws: StoneEngineError.self) { try await birth.draw(at: 0) }
    }

    /// The mean distance of a pixel's channels, `one` against the part of `other` that lies `room` in.
    private static func difference(_ one: Pixels, _ other: Pixels, room: Int) -> Double {
        var sum = 0
        for row in 0..<one.side {
            for column in 0..<one.side { sum += one[column, row].distance(to: other[column + room, row + room]) }
        }
        return Double(sum) / Double(one.side * one.side * 3)
    }

    /// The same over two images of the same frame, whatever their sizes.
    private static func distance(_ one: Pixels, _ other: Pixels) -> Double {
        var sum = 0
        for row in 0..<one.side {
            for column in 0..<one.side {
                let at = { (index: Int) in (2 * index + 1) * other.side / (2 * one.side) }
                sum += one[column, row].distance(to: other[at(column), at(row)])
            }
        }
        return Double(sum) / Double(one.side * one.side * 3)
    }
}
