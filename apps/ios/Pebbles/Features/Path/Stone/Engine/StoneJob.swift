import Foundation

/// What a stone is made from, as the package's `PebbleInputs`.
struct StoneInputs: Codable, Hashable, Sendable {
    let positiveness: Int
    let intensity: Int
    /// Category slugs of the emotions, the main one first.
    let families: [String]
    let strokes: [GlyphStroke]?
    let pebbleId: UUID
    /// The size it is shown at: points of its longest side.
    let displayed: Int

    /// The script reads the id as the database writes it, in lower case.
    func encode(to encoder: any Encoder) throws {
        var values = encoder.container(keyedBy: CodingKeys.self)
        try values.encode(positiveness, forKey: .positiveness)
        try values.encode(intensity, forKey: .intensity)
        try values.encode(families, forKey: .families)
        try values.encodeIfPresent(strokes, forKey: .strokes)
        try values.encode(pebbleId.uuidString.lowercased(), forKey: .pebbleId)
        try values.encode(displayed, forKey: .displayed)
    }
}

extension StoneInputs {
    /// The same stone at another size.
    func shown(at displayed: Int) -> StoneInputs {
        StoneInputs(positiveness: positiveness, intensity: intensity, families: families, strokes: strokes,
                    pebbleId: pebbleId, displayed: displayed)
    }
}

/// One picture to draw.
struct StoneJob: Encodable, Hashable, Sendable {
    let inputs: StoneInputs
    /// Device pixels per point.
    let density: Double
    let night: Bool
}

enum StoneEngineError: Error {
    /// No Metal, no resources, or the engine is closed.
    case unavailable
    /// iOS refused the graphics work of an app in the background: draw again later.
    case interrupted
    case script(String)
    case gpu(String)
}
