import Foundation
import SwiftUI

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

extension StoneInputs {
    /// Stands for the family of an emotion while the palettes are not loaded. The script
    /// does not know it and draws grey, as with none; such a picture is never kept.
    static let unloadedFamily = "unloaded"

    /// A grey drawn only because the palettes had not come.
    var isProvisional: Bool { families.contains(Self.unloadedFamily) }

    /// Stands for every stone of one material: the package's `materialFor` reads the
    /// valence, the size and the families, and nothing else.
    static func kind(positiveness: Int, intensity: Int, families: [String]) -> StoneInputs {
        StoneInputs(positiveness: positiveness, intensity: intensity, families: families, strokes: nil,
                    pebbleId: UUID(uuid: (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)), displayed: 0)
    }
}

/// One picture to draw.
struct StoneJob: Encodable, Hashable, Sendable {
    let inputs: StoneInputs
    /// Device pixels per point.
    let density: Double
    let night: Bool
}

extension StoneJob {
    /// The picture a view shows: the screen's own density, three at most.
    init(inputs: StoneInputs, displayScale: CGFloat, colorScheme: ColorScheme) {
        self.init(inputs: inputs, density: Double(min(displayScale, 3)), night: colorScheme == .dark)
    }
}

enum StoneEngineError: Error {
    /// No Metal, no resources, or the engine is closed.
    case unavailable
    /// iOS refused the graphics work of an app in the background: draw again later.
    case interrupted
    case script(String)
    case gpu(String)
}
