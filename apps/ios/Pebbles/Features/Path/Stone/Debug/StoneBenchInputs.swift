#if DEBUG
import Foundation

/// The parts of the package's `stones.json` the bench draws from.
private struct StoneBenchGoldenFile: Decodable {
    struct Entry: Decodable {
        let input: StoneBenchGoldenInput
    }
    let stones: [Entry]
}

private struct StoneBenchGoldenInput: Decodable {
    let positiveness, intensity, displayed: Int
    let families: [String]
    let pebbleId: UUID
    let sign: String?
    let night: Bool
}

/// What the bench draws: nine stones built in code, one a material, and the
/// package's golden files when `Documents/golden` holds them.
struct StoneBenchInputs {
    private struct Moment {
        let positiveness, intensity: Int
        let families: [String]
    }

    struct Golden {
        /// The row in `stones.json`, which names the web's picture of it.
        let row: Int
        let sign: String?
        let night: Bool
        let inputs: StoneInputs
    }

    /// Empty without the files.
    private(set) var golden: [Golden] = []
    /// The eighteen domains' drawings, by name, in the file's order made stable.
    private(set) var signs: [(name: String, strokes: [GlyphStroke])] = []

    /// A moment of each material: positiveness, intensity and families decide it.
    private static let moments: [Moment] = [
        Moment(positiveness: 1, intensity: 2, families: ["pride"]),
        Moment(positiveness: 1, intensity: 2, families: ["fear", "peace"]),
        Moment(positiveness: 1, intensity: 2, families: ["sadness", "shame"]),
        Moment(positiveness: 0, intensity: 2, families: ["peace", "pride"]),
        Moment(positiveness: 0, intensity: 2, families: ["sadness", "peace"]),
        Moment(positiveness: -1, intensity: 2, families: ["joy", "pride"]),
        Moment(positiveness: -1, intensity: 2, families: ["peace", "fear"]),
        Moment(positiveness: -1, intensity: 2, families: ["fear", "shame"]),
        Moment(positiveness: -1, intensity: 3, families: ["fear", "anger"])
    ]

    /// Five outlines, each of another material: what the layout finds for one serves no other.
    private static let outlines: [Moment] = [
        Moment(positiveness: 1, intensity: 1, families: ["anger"]),
        Moment(positiveness: 1, intensity: 3, families: ["peace", "joy"]),
        Moment(positiveness: 0, intensity: 2, families: ["peace", "pride"]),
        Moment(positiveness: -1, intensity: 1, families: ["sadness"]),
        Moment(positiveness: -1, intensity: 3, families: ["fear", "anger"])
    ]

    /// Stands in for a person's sign when the golden files are not there, and
    /// warms the layout up without being one of the signs timed.
    static let tree = [
        GlyphStroke(d: "M100,30 L100,170", width: 6),
        GlyphStroke(d: "M60,70 L100,100 L140,60", width: 6),
        GlyphStroke(d: "M55,120 L100,145 L150,115", width: 6)
    ]

    /// The nine, in one order. The same id gives the same stone at every size.
    func nine(displayed: Int) -> [StoneInputs] {
        Self.moments.enumerated().map { index, moment in
            let strokes = signs.isEmpty ? Self.tree : signs[index].strokes
            return StoneInputs(
                positiveness: moment.positiveness, intensity: moment.intensity, families: moment.families,
                strokes: strokes,
                pebbleId: UUID(uuid: (9, 9, 9, 9, 9, 9, 0x49, 9, 0x89, 9, 9, 9, 9, 9, 9, UInt8(index))),
                displayed: displayed)
        }
    }

    /// One stone on each of five outlines, bare.
    func fiveOutlines() -> [StoneInputs] {
        Self.outlines.map { moment in
            StoneInputs(
                positiveness: moment.positiveness, intensity: moment.intensity, families: moment.families,
                strokes: nil, pebbleId: UUID(), displayed: 56)
        }
    }

    /// Stone `index` of an endless list, each with a new id, so that no cache answers for it.
    func fresh(_ index: Int, displayed: Int) -> StoneInputs {
        let stone = nine(displayed: displayed)[index % Self.moments.count]
        let strokes = signs.isEmpty ? stone.strokes : signs[index % signs.count].strokes
        return StoneInputs(
            positiveness: stone.positiveness, intensity: stone.intensity, families: stone.families,
            strokes: strokes, pebbleId: UUID(), displayed: displayed)
    }

    /// Nil when the folder has no golden files; throws when they cannot be read.
    static func load(from folder: URL) throws -> StoneBenchInputs {
        var inputs = StoneBenchInputs()
        let stonesURL = folder.appendingPathComponent("stones.json")
        guard FileManager.default.fileExists(atPath: stonesURL.path) else { return inputs }
        let decoder = JSONDecoder()
        func read<T: Decodable>(_ type: T.Type, _ name: String) throws -> T {
            try decoder.decode(type, from: Data(contentsOf: folder.appendingPathComponent(name)))
        }
        var drawings = try read([String: [GlyphStroke]].self, "drawings.json")
        let paths = try read([String: [String]].self, "signs.json")
        let signs = paths.mapValues { $0.map { GlyphStroke(d: $0, width: 6) } }
        inputs.signs = signs.sorted { $0.key < $1.key }.map { ($0.key, $0.value) }
        drawings.merge(signs) { drawing, _ in drawing }

        let entries = try read(StoneBenchGoldenFile.self, "stones.json").stones
        inputs.golden = entries.enumerated().compactMap { row, entry in
            let input = entry.input
            // A drawing made by code has no file: `golden:jsc` covers those stones.
            if let sign = input.sign, drawings[sign] == nil { return nil }
            return Golden(row: row, sign: input.sign, night: input.night, inputs: StoneInputs(
                positiveness: input.positiveness, intensity: input.intensity, families: input.families,
                strokes: input.sign.flatMap { drawings[$0] }, pebbleId: input.pebbleId,
                displayed: input.displayed))
        }
        return inputs
    }
}
#endif
