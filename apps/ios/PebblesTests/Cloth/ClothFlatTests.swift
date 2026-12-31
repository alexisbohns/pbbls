import CoreGraphics
import Foundation
import JavaScriptCore
import Metal
import SwiftUI
import Testing
@testable import Pebbles

private let hasMetal = MTLCreateSystemDefaultDevice() != nil

@Suite("Flat cloth")
@MainActor
struct ClothFlatTests {
    private static let drawer = Task { try await ClothEngine.open() }

    /// The flat cloth in the picture's own pixels, on nothing.
    private func flat(_ job: ClothJob) throws -> ClothPixels {
        let renderer = ImageRenderer(content: ClothFlat(piece: job.piece, names: job.names, night: job.night))
        renderer.scale = job.density
        let drawn = try #require(renderer.cgImage)
        return try ClothPixels(try #require(ReferenceImage.normalized(drawn)))
    }

    // MARK: - Against the script

    /// The package's script, as the app ships it.
    private struct Script {
        let context: JSContext

        init() throws {
            let url = try #require(Bundle.main.url(forResource: "cloth", withExtension: "js"))
            context = try #require(JSContext())
            context.evaluateScript(try String(contentsOf: url, encoding: .utf8))
        }

        func call(_ name: String, _ arguments: [Any] = []) throws -> [String: Any] {
            let value = try #require(context.objectForKeyedSubscript(name)?.call(withArguments: arguments))
            return try #require(value.toDictionary() as? [String: Any], "\(name) gave nothing")
        }

        func flat(_ piece: ClothPiece, night: Bool = false) throws -> [String: Any] {
            try call("clothFlat", [String(bytes: JSONEncoder().encode(piece), encoding: .utf8) ?? "", night])
        }

        func pad(_ piece: ClothPiece) throws -> Double {
            let job = try JSONEncoder().encode(ClothJob(piece: piece, names: [], density: 1, night: false))
            let plan = try call("clothPlan", [String(bytes: job, encoding: .utf8) ?? ""])
            return try #require(plan["pad"] as? Double)
        }
    }

    private func expect(_ found: ClothFlatRules.Colours, _ want: [String: Any], _ what: String) throws {
        for (colour, name) in [
            (found.cloth, "cloth"), (found.thread, "thread"), (found.names, "names"), (found.hem, "hem")
        ] {
            guard let colour else { continue }
            let want = try #require(want[name] as? [Double])
            for (mine, theirs) in zip([colour.red, colour.green, colour.blue], want) {
                #expect(abs(mine - theirs) <= 0.0001, "\(what), \(name)")
            }
        }
    }

    @Test("the colours and the edges are the script's")
    func rulesAreTheScripts() throws {
        let script = try Script()
        for night in [false, true] {
            let tongue = try script.flat(.tongue(ClothTongue(end: .round)), night: night)
            try expect(ClothFlatRules.cotton(night: night), tongue, "cotton, night \(night)")
            for threads in ClothPatch.Threads.allCases {
                let patch = try script.flat(try ClothGolden.patch(threads: threads), night: night)
                try expect(ClothFlatRules.patch(threads, night: night), patch, "\(threads), night \(night)")
            }
        }
        for shape in ClothPatch.Shape.allCases {
            for scallop in [nil, [[1, 2, 3]]] {
                let patch = try script.flat(try ClothGolden.patch(radius: 60, shape: shape, scallop: scallop))
                let want = try #require(patch["outline"] as? [[Double]])
                let edge = ClothFlatRules.edge(shape, scalloped: scallop != nil)
                try #require(edge.count == want.count)
                for (index, point) in want.enumerated() {
                    let angle = Double(index) / Double(edge.count) * 2 * .pi
                    #expect(abs(edge[index] * 60 * cos(angle) - point[0]) <= 0.01)
                    #expect(abs(edge[index] * 60 * sin(angle) - point[1]) <= 0.01)
                }
            }
        }
    }

    @Test("the tongues' sizes and the room around each cloth are the script's")
    func sizesAreTheScripts() throws {
        let script = try Script()
        let sizes = try script.call("clothTongues")
        for end in [ClothTongue.End.round, .split] {
            let want = try #require(sizes[end.rawValue] as? [String: Double])
            let tongue = ClothFlatRules.tongue(end), piece = ClothPiece.tongue(ClothTongue(end: end))
            #expect([tongue.width, tongue.height, tongue.cut] == [want["width"], want["height"], want["cut"]])
            #expect(piece.size == CGSize(width: tongue.width, height: tongue.height))
        }
        let band = try ClothGolden.band(ClothGolden.cover).piece
        #expect(band.size == CGSize(width: 367, height: 112))
        #expect(try ClothGolden.patch(radius: 31).size == CGSize(width: 62, height: 62))
        #expect(try ClothGolden.sand("type").size == CGSize(width: 361, height: 361))
        for piece in [
            band, .tongue(ClothTongue(end: .split)), try ClothGolden.patch(), try ClothGolden.sand("leger")
        ] {
            #expect(piece.pad == (try script.pad(piece)))
        }
    }

    // MARK: - The drawings

    private static let drawings: [String: @Sendable () throws -> [GlyphStroke]] = {
        var all: [String: @Sendable () throws -> [GlyphStroke]] = [
            "tiny": { [GlyphStroke(d: "M90,90 L110,90 L110,100", width: 6)] },
            "a stray move": { [GlyphStroke(d: "M0,0 M50,50 L150,60 M190,190", width: 6)] },
            "a dot beside a line": {
                [GlyphStroke(d: "M20,100 L180,100", width: 6), GlyphStroke(d: "M100,20 Z", width: 6)]
            },
            "closed, then on": { [GlyphStroke(d: "M20,20 L120,20 L120,90 Z L60,180", width: 6)] }
        ]
        for who in ["mara", "elio", "jules", "bruno", "dora"] { all[who] = { try ClothGolden.drawing(who) } }
        for name in ["trait", "point", "fouillis", "mot", "coin", "spirale", "long", "points", "epais"] {
            all[name] = { try ClothGolden.hard(name) }
        }
        return all
    }()

    /// `sewnIn` in `flat.ts` says where the engine sews each.
    @Test("a drawing lies where the engine sews it, as large and as thick", arguments: drawings.keys.sorted())
    func drawingsLieWhereTheyAreSewn(name: String) throws {
        let read = try #require(Self.drawings[name])
        let strokes = try read()
        let sewn: [(Double, ClothBand.Stitch)] = [(60, .back), (30, .stem), (54, .satin)]
        let marks = sewn.enumerated().map { at, one in
            ClothBand.Mark(x: 50 + 90 * Double(at), side: one.0, stitch: one.1, strokes: strokes)
        }
        var pieces = [ClothPiece.band(
            ClothBand(width: 280, height: 146, centre: 76, ends: false, marks: marks, names: nil))]
        for shape in ClothPatch.Shape.allCases { pieces.append(try ClothGolden.patch(shape: shape, strokes: strokes)) }
        for stitching in ClothPatch.Stitching.allCases {
            pieces.append(try ClothGolden.patch(radius: 20, stitching: stitching, strokes: strokes))
        }
        let script = try Script()
        for piece in pieces {
            let want = try #require(try script.flat(piece)["drawings"] as? [[String: Double]])
            let found = ClothFlatShapes(piece).threads
            try #require(found.count == want.count)
            for (thread, sewn) in zip(found, want) {
                let box = thread.path.boundingBoxOfPath
                let mine = [box.midX - piece.pad, box.midY - piece.pad, box.width / 2, box.height / 2, thread.width / 2]
                let theirs = try ["x", "y", "halfWidth", "halfHeight", "pen"].map { try #require(sewn[$0]) }
                #expect(zip(mine, theirs).allSatisfy { abs($0 - $1) <= 0.1 }, "\(mine) for \(theirs)")
            }
        }
    }

    @Test("an empty or broken drawing leaves the cloth bare", arguments: [
        nil, [], ["not a path"], ["M10,10 L"], ["M10,10"], ["M1e999,0 L5,5"]
    ])
    func brokenDrawings(paths: [String]?) throws {
        let strokes = paths?.map { GlyphStroke(d: $0, width: 6) }
        let mark = ClothBand.Mark(x: 100, side: 54, strokes: strokes)
        let band = ClothPiece.band(
            ClothBand(width: 200, height: 146, centre: 76, ends: false, marks: [mark], names: nil))
        #expect(ClothFlatShapes(band).threads.isEmpty)
        #expect(ClothFlatShapes(try ClothGolden.patch(strokes: strokes ?? [])).threads.isEmpty)
    }

    // MARK: - The names

    @Test("a name is written as large and in the same place as it is sewn", arguments: [
        "Grand-Maman", "Nguyễn Thị Ánh", "محمد", "Ẫj", String(repeating: "W", count: 40)
    ])
    func namesInPlace(name: String) throws {
        let sewn = ClothName(text: ClothLetters.sewn(name, size: 16), centre: 196.5, size: 16)
        let band = ClothPiece.band(ClothBand(
            width: 393, height: 146, centre: 76, ends: false, marks: [], names: .init(top: 108, height: 26)))
        let bare = try flat(ClothJob(piece: band, names: [], density: 3, night: false))
        let named = try flat(ClothJob(piece: band, names: [sewn], density: 3, night: false))
        var ink = CGRect.null
        for row in 0..<named.height {
            for column in 0..<named.width where named.distance(column, row, to: bare) > 150 {
                ink = ink.union(CGRect(x: column, y: row, width: 1, height: 1))
            }
        }
        let strip = CGRect(x: 12, y: 120, width: 393, height: 26)
        let place = try #require(ClothLetters.written([sewn], strip: strip, perPoint: 3)?.first?.place)
        // The place is with a stroke's room on every side.
        for (mine, theirs) in [
            (ink.minX, place.minX), (ink.maxX, place.maxX), (ink.minY, place.minY), (ink.maxY, place.maxY)
        ] {
            #expect(abs(mine - theirs) <= 3, "\(ink) in \(place)")
        }
    }

    // MARK: - Against the picture

    private static let pieces: [String: @Sendable () throws -> ClothJob] = {
        var all: [String: @Sendable () throws -> ClothJob] = [
            "band": { try ClothGolden.job(ClothGolden.six) },
            "cover": { try ClothGolden.job(ClothGolden.cover) },
            "round tongue": { ClothGolden.job(.tongue(ClothTongue(end: .round))) },
            "split tongue": { ClothGolden.job(.tongue(ClothTongue(end: .split))) }
        ]
        for shape in ClothPatch.Shape.allCases {
            all["\(shape) patch"] = { ClothGolden.job(try ClothGolden.patch(shape: shape)) }
            all["\(shape) scalloped patch"] = {
                ClothGolden.job(try ClothGolden.patch(shape: shape, scallop: [[238, 224, 198], [70, 100, 132]]))
            }
        }
        return all
    }()

    /// What is within `reach` pixels of the cloth, sideways and up or down.
    private func spread(_ cloth: [Bool], width: Int, reach: Int) -> [Bool] {
        func along(_ cells: [Bool], lines: Int, line: Int, step: Int, next: Int) -> [Bool] {
            var out = cells
            for start in stride(from: 0, to: lines * next, by: next) {
                for back in [false, true] {
                    var since = reach + 1
                    for index in 0..<line {
                        let at = start + (back ? line - 1 - index : index) * step
                        since = cells[at] ? 0 : since + 1
                        if since <= reach { out[at] = true }
                    }
                }
            }
            return out
        }
        let height = cloth.count / width
        let rows = along(cloth, lines: height, line: width, step: 1, next: width)
        return along(rows, lines: width, line: height, step: width, next: 1)
    }

    @Test("its outline is the picture's, within 2 points", .enabled(if: hasMetal), arguments: pieces.keys.sorted())
    func outlineIsThePictures(name: String) async throws {
        let make = try #require(Self.pieces[name])
        let job = try make()
        let picture = try ClothPixels(try await Self.drawer.value.paint(job)), flat = try flat(job)
        try #require(picture.width == flat.width && picture.height == flat.height)
        func cloth(_ pixels: ClothPixels, over alpha: UInt8) -> [Bool] {
            stride(from: 3, to: pixels.bytes.count, by: 4).map { pixels.bytes[$0] > alpha }
        }
        // The shadow is never as dense as the cloth.
        let drawn = cloth(picture, over: 245), stand = cloth(flat, over: 127)
        #expect(stand.contains(true))
        let (nearDrawn, nearStand) = (
            spread(drawn, width: flat.width, reach: 4), spread(stand, width: flat.width, reach: 4))
        // Four pixels each way: under 2 points, even aslant.
        #expect(!zip(stand, nearDrawn).contains { $0 && !$1 })
        #expect(!zip(drawn, nearStand).contains { $0 && !$1 })
    }

    /// Over what both cover, so by the parts each colour takes.
    @Test("its colours are near enough to the picture's for the change to be quiet",
          .enabled(if: hasMetal), arguments: [false, true])
    func coloursAreThePictures(night: Bool) async throws {
        var jobs = [
            ClothGolden.job(.tongue(ClothTongue(end: .round)), night: night),
            try ClothGolden.job(ClothGolden.cover, night: night),
            ClothGolden.job(try ClothGolden.patch(scallop: [[238, 224, 198], [70, 100, 132]]), night: night)
        ]
        for threads in ClothPatch.Threads.allCases {
            jobs.append(ClothGolden.job(try ClothGolden.patch(threads: threads, stitching: .border), night: night))
        }
        for job in jobs {
            let picture = try ClothPixels(try await Self.drawer.value.paint(job)), flat = try flat(job)
            var apart = [0, 0, 0], count = 0
            for at in stride(from: 0, to: flat.bytes.count, by: 4)
            where flat.bytes[at + 3] == 255 && picture.bytes[at + 3] == 255 {
                for channel in 0..<3 {
                    apart[channel] += Int(flat.bytes[at + channel]) - Int(picture.bytes[at + channel])
                }
                count += 1
            }
            try #require(count > 0)
            #expect(apart.allSatisfy { abs($0 / count) <= 16 }, "\(apart.map { $0 / count }) for \(job.piece)")
        }
    }

    @Test("nothing stands for the sand: its picture is a clear layer, and the paper is the caller's")
    func sandIsClear() throws {
        let flat = try flat(ClothGolden.job(try ClothGolden.sand("type")))
        #expect(flat.width == 361 * 3 && flat.bytes.allSatisfy { $0 == 0 })
    }
}

extension ClothFlatTests {
    /// The waiting cloth must not jump when the thread takes its place.
    @Test("a sewn name waits where its thread will lie, as wide", .enabled(if: hasMetal),
          arguments: ["Grand-Maman", "Zoé", "Maximilienne"], [17.0, 25.5])
    func sewnNamesInPlace(name: String, size: Double) async throws {
        let band = ClothPiece.band(ClothBand(
            width: 393, height: 163, centre: 84, ends: false, marks: [],
            names: .init(top: 114, height: 26 * size / 17)))
        let bare = ClothJob(piece: band, names: [], density: 3, night: false)
        let named = ClothJob(
            piece: band, names: [ClothName(text: name, centre: 196.5, size: size)], density: 3, night: false)
        func ink(_ named: ClothPixels, _ bare: ClothPixels, over least: Int) -> CGRect {
            var ink = CGRect.null
            for row in 0..<named.height {
                for column in 0..<named.width where named.distance(column, row, to: bare) > least {
                    ink = ink.union(CGRect(x: column, y: row, width: 1, height: 1))
                }
            }
            return ink
        }
        let waiting = ink(try flat(named), try flat(bare), over: 150)
        let drawer = try await Self.drawer.value
        let sewn = ink(
            try ClothPixels(try await drawer.paint(named)), try ClothPixels(try await drawer.paint(bare)), over: 90)
        // A point and a half: the thread's shadow reaches farther than the letter.
        for (mine, theirs) in [
            (waiting.minX, sewn.minX), (waiting.maxX, sewn.maxX), (waiting.minY, sewn.minY), (waiting.maxY, sewn.maxY)
        ] {
            #expect(abs(mine - theirs) <= 4.5, "\(waiting) for \(sewn)")
        }
    }
}
