import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// The approved pictures' recipes, as `packages/cloth/scripts/pictures-set.ts` has them, with their
/// drawings read through `#filePath` (the simulator shares the Mac's files).
enum ClothGolden {
    private struct Pebble: Decodable { let day: Int, intensity: Int }
    private struct Month: Decodable { let pebbles: [Pebble] }
    private struct Inputs: Decodable {
        let people: [String: [GlyphStroke]]
        let hard: [String: [GlyphStroke]]
        let months: [String: Month]
    }

    private static let inputs = Result {
        let url = root.appendingPathComponent("packages/cloth/golden/inputs.json")
        return try JSONDecoder().decode(Inputs.self, from: Data(contentsOf: url))
    }

    static let root = (0..<5).reduce(URL(fileURLWithPath: #filePath)) { url, _ in url.deletingLastPathComponent() }

    static func drawing(_ who: String) throws -> [GlyphStroke] { try #require(try inputs.get().people[who]) }
    static func hard(_ name: String) throws -> [GlyphStroke] { try #require(try inputs.get().hard[name]) }

    /// A band as the board made it: its width comes from the names, unless it is given.
    struct Recipe {
        var people: [(name: String, sewn: String?)]
        var width: Double?
        var height = 146.0
        var centre = 76.0
        var side = 54.0
        var gap = 26.0
        var ends = false
        /// The names' strip, from the band's top.
        var names = 108.0
    }

    /// Two of the six are connected: their place is bare, for a patch.
    static let six = Recipe(people: [
        ("Alexandre", "hugo"), ("Mara", nil), ("Grand-Maman", "dora"), ("Elio", "elio"), ("Béa", nil),
        ("Bruno", "bruno")
    ])
    static let twelve = Recipe(people: six.people + [
        ("Jules", "jules"), ("Inès", "ines"), ("Maximilienne", "hugo"), ("Zoé", "dora"), ("Bartholomé", "elio"),
        ("Marguerite", "bruno")
    ])
    static let cover = Recipe(
        people: [("Mara", nil), ("Elio", "elio"), ("Jules", "jules")],
        width: 367, height: 112, centre: 43, side: 52, gap: 38, ends: true, names: 73)

    /// Placed as the approved pictures' page places them.
    static func band(_ recipe: Recipe) throws -> (piece: ClothPiece, names: [ClothName]) {
        let slots = recipe.people.map { max(recipe.side + 14, ClothLetters.width($0.name, size: ClothLettering.size)) }
        let long = slots.reduce(0, +) + recipe.gap * Double(slots.count - 1)
        let width = recipe.width ?? max(393, (long + 52).rounded(.up))
        var left = (width - long) / 2
        var marks: [ClothBand.Mark] = []
        var names: [ClothName] = []
        for (person, slot) in zip(recipe.people, slots) {
            let centre = left + slot / 2
            marks.append(.init(x: centre, side: recipe.side, strokes: try person.sewn.map(drawing)))
            names.append(ClothName(text: person.name, centre: centre, size: ClothLettering.size))
            left += slot + recipe.gap
        }
        let band = ClothBand(
            width: width, height: recipe.height, centre: recipe.centre, ends: recipe.ends, marks: marks,
            names: .init(top: recipe.names, height: ClothLettering.strip))
        return (.band(band), names)
    }

    static func job(_ recipe: Recipe, night: Bool = false) throws -> ClothJob {
        let (piece, names) = try band(recipe)
        return ClothJob(piece: piece, names: names, density: 3, night: night)
    }

    static func job(_ piece: ClothPiece, density: Double = 3, night: Bool = false) -> ClothJob {
        ClothJob(piece: piece, names: [], density: density, night: night)
    }

    static func patch(
        radius: Double = 54, shape: ClothPatch.Shape = .pentagon, threads: ClothPatch.Threads = .garance,
        ground: ClothPatch.Ground = .rays, stitching: ClothPatch.Stitching = .ground, scallop: [[Int]]? = nil,
        strokes: [GlyphStroke]? = nil
    ) throws -> ClothPiece {
        .patch(ClothPatch(
            radius: radius, shape: shape, threads: threads, ground: ground, stitching: stitching, scallop: scallop,
            strokes: try strokes ?? drawing("toi")))
    }

    static func sand(_ month: String) throws -> ClothPiece {
        let pebbles = try #require(try inputs.get().months[month]).pebbles
        return .sand(ClothSand(side: 361, pebbles: pebbles.map { .init(day: $0.day, intensity: $0.intensity) }))
    }
}

/// A picture's bytes, RGBA, row 0 at the top.
struct ClothPixels {
    let width: Int
    let height: Int
    let bytes: [UInt8]

    init(_ image: CGImage) throws {
        let data = try #require(image.dataProvider?.data) as Data
        let row = image.bytesPerRow
        width = image.width
        height = image.height
        // Without what a row may have after its last pixel.
        bytes = (0..<image.height).flatMap { data[$0 * row..<$0 * row + image.width * 4] }
    }

    /// Red, green, blue and alpha.
    subscript(column: Int, row: Int) -> [Int] {
        let at = (row * width + column) * 4
        return bytes[at..<at + 4].map(Int.init)
    }

    func distance(_ column: Int, _ row: Int, to other: ClothPixels) -> Int {
        zip(self[column, row], other[column, row]).reduce(0) { $0 + abs($1.0 - $1.1) }
    }
}
