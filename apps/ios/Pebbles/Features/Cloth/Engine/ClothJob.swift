import CoreGraphics
import Foundation

/// What can be asked of the cloth. Its JSON is the package's `Piece` (`packages/cloth/src/types.ts`).
/// Lengths are points, never pixels.
enum ClothPiece: Encodable, Hashable, Sendable {
    case band(ClothBand)
    case tongue(ClothTongue)
    case patch(ClothPatch)
    case sand(ClothSand)

    private enum CodingKeys: String, CodingKey { case kind }

    /// The piece's own members, with its kind among them.
    func encode(to encoder: any Encoder) throws {
        var values = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case .band(let band):
            try values.encode("band", forKey: .kind)
            try band.encode(to: encoder)
        case .tongue(let tongue):
            try values.encode("tongue", forKey: .kind)
            try tongue.encode(to: encoder)
        case .patch(let patch):
            try values.encode("patch", forKey: .kind)
            try patch.encode(to: encoder)
        case .sand(let sand):
            try values.encode("sand", forKey: .kind)
            try sand.encode(to: encoder)
        }
    }
}

struct ClothBand: Encodable, Hashable, Sendable {
    /// How a drawing is sewn: the package's `Stitch`.
    enum Stitch: String, Encodable, CaseIterable, Sendable { case back, stem, satin }

    struct Mark: Encodable, Hashable, Sendable {
        let x: Double
        let side: Double
        /// Everyone starts in back stitch.
        var stitch: Stitch = .back
        /// Nil is bare cloth: a patch goes there.
        let strokes: [GlyphStroke]?
    }

    /// A name as the script reads it: the package's `Name`.
    struct NameText: Encodable, Hashable, Sendable {
        let text: String
        let x: Double
        let size: Double
    }

    /// The strip the names are written in, from the band's top. Nothing of them shows outside it.
    struct Strip: Encodable, Hashable, Sendable {
        let top: Double
        let height: Double
        /// The names the script may sew. Only `ClothJob.asked` says them, from the job's names.
        var texts: [NameText]?
    }

    let width: Double
    let height: Double
    /// The height of the drawings' middle.
    let centre: Double
    /// The cloth folds out of sight at both ends; otherwise it runs past the picture.
    let ends: Bool
    let marks: [Mark]
    var names: Strip?
}

struct ClothTongue: Encodable, Hashable, Sendable {
    enum End: String, Encodable, Sendable { case round, split }

    let end: End
}

struct ClothPatch: Encodable, Hashable, Sendable {
    enum Shape: String, Encodable, CaseIterable, Sendable { case round, pebble, pentagon, hexagon, shield }
    enum Threads: String, Encodable, CaseIterable, Sendable {
        case garance, sapin, nuit, ocre, prune, ecru, ciel, rose, encre
    }
    enum Ground: String, Encodable, CaseIterable, Sendable { case rays, plain, chevrons, waves }
    /// Each stage keeps what the one before it added.
    enum Stitching: Int, Encodable, CaseIterable, Sendable { case cut = 1, border, line, ground }

    let radius: Double
    let shape: Shape
    let threads: Threads
    let ground: Ground
    let stitching: Stitching
    /// The colours of its scallop, four at most: red, green and blue from 0 to 255.
    let scallop: [[Int]]?
    let strokes: [GlyphStroke]?
}

struct ClothSand: Encodable, Hashable, Sendable {
    struct Pebble: Encodable, Hashable, Sendable {
        let day: Int
        let intensity: Int
    }

    /// The square a month's ring is measured in (`packages/cloth/src/ring.ts`): seats are in its points.
    static let monthSide: Double = 361

    let side: Double
    let pebbles: [Pebble]
}

/// A name as it is sewn: `text` is what `ClothLetters.sewn` gave.
struct ClothName: Encodable, Hashable, Sendable {
    let text: String
    /// Its middle, from the band's left.
    let centre: Double
    let size: Double
}

/// One picture to draw.
struct ClothJob: Encodable, Hashable, Sendable {
    let piece: ClothPiece
    /// Written by the app in the band's strip, so part of what the picture is.
    let names: [ClothName]
    /// Device pixels per point, three at most.
    let density: Double
    let night: Bool
}

extension ClothJob {
    /// The job as the script reads it: the band says its names, so that the script sews those whose signs
    /// its alphabet has, and names the others for the app to write.
    var asked: ClothJob {
        guard case .band(var band) = piece, band.names != nil else { return self }
        band.names?.texts = names.map { .init(text: $0.text, x: $0.centre, size: $0.size) }
        return ClothJob(piece: .band(band), names: names, density: density, night: night)
    }
}

enum ClothError: Error {
    /// No Metal, no resources, or the engine is closed.
    case unavailable
    /// iOS refused the graphics work of an app in the background: draw again later.
    case interrupted
    case script(String)
    case gpu(String)
}

/// Whoever draws cloth: the engine, or a test's stand-in.
protocol ClothPainting: Sendable {
    func paint(_ job: ClothJob) async throws -> CGImage
    func close()
}
