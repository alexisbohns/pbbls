#if DEBUG
import Foundation

enum ClothBenchError: LocalizedError {
    case noInputs(URL)
    case unknown(String)
    case noCanvas
    case notKept

    var errorDescription: String? {
        switch self {
        case .noInputs(let url):
            "Nothing to draw: \(url.pathComponents.suffix(3).joined(separator: "/")) is missing. "
                + "Copy packages/cloth/golden/inputs.json there."
        case .unknown(let name): "Not found: \(name)."
        case .noCanvas: "No canvas to draw on."
        case .notKept: "The store did not keep the picture, or gave another."
        }
    }
}

/// The drawings and months of the approved pictures: the package's `golden/inputs.json`, copied to
/// `Documents/golden`, never bundled. What is drawn from them follows `packages/cloth/scripts/pictures-set.ts`.
struct ClothBenchInputs: Decodable, Sendable {
    private struct Pebble: Decodable, Sendable { let day: Int, intensity: Int }
    private struct Month: Decodable, Sendable { let pebbles: [Pebble] }

    private let people: [String: [GlyphStroke]]
    private let hard: [String: [GlyphStroke]]
    private let months: [String: Month]

    static func load(from url: URL) throws -> ClothBenchInputs {
        guard FileManager.default.fileExists(atPath: url.path) else { throw ClothBenchError.noInputs(url) }
        return try JSONDecoder().decode(ClothBenchInputs.self, from: Data(contentsOf: url))
    }

    func drawing(_ who: String) throws -> [GlyphStroke] {
        guard let strokes = people[who] ?? hard[who] else { throw ClothBenchError.unknown("\(who) in inputs.json") }
        return strokes
    }

    func sand(_ month: String) throws -> ClothPiece {
        guard let pebbles = months[month]?.pebbles else { throw ClothBenchError.unknown("\(month) in inputs.json") }
        return .sand(ClothSand(side: 361, pebbles: pebbles.map { .init(day: $0.day, intensity: $0.intensity) }))
    }

    /// The approved patch, but for what is given.
    func patch(
        radius: Double = 54, shape: ClothPatch.Shape = .pentagon, threads: ClothPatch.Threads = .garance,
        ground: ClothPatch.Ground = .rays, stitching: ClothPatch.Stitching = .ground, scallop: [[Int]]? = nil,
        of who: String = "toi"
    ) throws -> ClothPatch {
        ClothPatch(
            radius: radius, shape: shape, threads: threads, ground: ground, stitching: stitching, scallop: scallop,
            strokes: try drawing(who))
    }

    /// The patch of a profile, on its tongue or alone.
    func profilePatch(radius: Double) throws -> ClothPatch {
        try patch(radius: radius, scallop: [[238, 224, 198], [70, 100, 132]])
    }
}

/// A band's people, and the room they are given. Its width comes from the names, unless it is given.
struct ClothBenchBand {
    struct Someone {
        let name: String
        /// Whose drawing is sewn on the cloth. Nil once they are connected: their patch is laid there.
        var sewn: String?
        var patch: ClothPatch?
    }

    var people: [Someone]
    var width: Double?
    var height = 146.0
    var centre = 76.0
    var side = 54.0
    var gap = 26.0
    var ends = false
    /// The names' strip, from the band's top.
    var names = 108.0
}

extension ClothBenchBand {
    static func six(_ inputs: ClothBenchInputs) throws -> ClothBenchBand {
        ClothBenchBand(people: [
            .init(name: "Alexandre", sewn: "hugo"),
            try mara(inputs),
            .init(name: "Grand-Maman", sewn: "dora"),
            .init(name: "Elio", sewn: "elio"),
            .init(
                name: "Béa",
                patch: try inputs.patch(radius: 29, shape: .hexagon, threads: .ciel, stitching: .line, of: "bea")),
            .init(name: "Bruno", sewn: "bruno")
        ])
    }

    /// No picture of it was approved: it is there for its length.
    static func twelve(_ inputs: ClothBenchInputs) throws -> ClothBenchBand {
        var band = try six(inputs)
        band.people += [
            ("Jules", "jules"), ("Inès", "ines"), ("Maximilienne", "hugo"), ("Zoé", "dora"), ("Bartholomé", "elio"),
            ("Marguerite", "bruno")
        ].map { Someone(name: $0, sewn: $1) }
        return band
    }

    static func cover(_ inputs: ClothBenchInputs) throws -> ClothBenchBand {
        ClothBenchBand(
            people: [try mara(inputs), .init(name: "Elio", sewn: "elio"), .init(name: "Jules", sewn: "jules")],
            width: 367, height: 112, centre: 43, side: 52, gap: 38, ends: true, names: 73)
    }

    /// Six copies of the drawing with the most segments of them all, 248. The script reads it once for the
    /// six, so this is the GPU's worst case, not the script's.
    static func dense(_ inputs: ClothBenchInputs) throws -> ClothBenchBand {
        var band = try six(inputs)
        band.people = band.people.map { Someone(name: $0.name, sewn: "fouillis") }
        return band
    }

    private static func mara(_ inputs: ClothBenchInputs) throws -> Someone {
        let patch = try inputs.patch(
            radius: 30, shape: .pebble, threads: .sapin, scallop: [[214, 166, 74]], of: "mara")
        return Someone(name: "Mara", patch: patch)
    }

    /// Placed as the approved pictures' page places them. It measures the names, so it needs the font.
    func placed(_ inputs: ClothBenchInputs) throws -> (piece: ClothPiece, names: [ClothName]) {
        let size = ClothLettering.size
        let sewn = people.map { ClothLetters.sewn($0.name, size: size) }
        let slots = sewn.map { max(side + 14, ClothLetters.width($0, size: size)) }
        let long = slots.reduce(0, +) + gap * Double(slots.count - 1)
        let width = width ?? max(393, (long + 52).rounded(.up))
        var left = (width - long) / 2
        var marks: [ClothBand.Mark] = []
        var written: [ClothName] = []
        for (index, slot) in slots.enumerated() {
            let middle = left + slot / 2
            marks.append(.init(x: middle, side: side, strokes: try people[index].sewn.map(inputs.drawing)))
            written.append(ClothName(text: sewn[index], centre: middle, size: size))
            left += slot + gap
        }
        let band = ClothBand(
            width: width, height: height, centre: centre, ends: ends, marks: marks,
            names: .init(top: names, height: ClothLettering.strip))
        return (.band(band), written)
    }
}

/// A piece the bench times. It is made when its turn comes: placing names is part of what a first one costs.
struct ClothBenchTimed: Sendable {
    typealias Asked = (piece: ClothPiece, names: [ClothName])

    let name: String
    let make: @Sendable (ClothBenchInputs) throws -> Asked

    static let all: [ClothBenchTimed] = [
        .init(name: "band of the cover") { try ClothBenchBand.cover($0).placed($0) },
        .init(name: "band of six") { try ClothBenchBand.six($0).placed($0) },
        .init(name: "band of twelve") { try ClothBenchBand.twelve($0).placed($0) },
        .init(name: "band of six dense drawings") { try ClothBenchBand.dense($0).placed($0) },
        .init(name: "patch of radius 31") { (.patch(try $0.profilePatch(radius: 31)), []) },
        .init(name: "patch of radius 60") { (.patch(try $0.profilePatch(radius: 60)), []) },
        .init(name: "round tongue") { _ in (.tongue(ClothTongue(end: .round)), []) },
        .init(name: "split tongue") { _ in (.tongue(ClothTongue(end: .split)), []) },
        .init(name: "sand of a light month") { (try $0.sand("leger"), []) },
        .init(name: "sand of an ordinary month") { (try $0.sand("type"), []) },
        .init(name: "sand of a full month") { (try $0.sand("charge"), []) }
    ]
}

extension ClothPiece {
    /// The same piece to the eye, with drawings the script has not read yet: it keeps the last 64, whatever
    /// piece they were for. `piece` is its place in `ClothBenchTimed.all`, `run` counts from one.
    func unread(piece: Int, run: Int) -> ClothPiece {
        let wider = Double(piece * ClothBench.runs + run) * 1e-6
        func fresh(_ strokes: [GlyphStroke]?) -> [GlyphStroke]? {
            strokes?.map { GlyphStroke(d: $0.d, width: $0.width + wider) }
        }
        switch self {
        case .band(let band):
            return .band(ClothBand(
                width: band.width, height: band.height, centre: band.centre, ends: band.ends,
                marks: band.marks.map { .init(x: $0.x, side: $0.side, strokes: fresh($0.strokes)) },
                names: band.names))
        case .patch(let patch):
            return .patch(ClothPatch(
                radius: patch.radius, shape: patch.shape, threads: patch.threads, ground: patch.ground,
                stitching: patch.stitching, scallop: patch.scallop, strokes: fresh(patch.strokes)))
        case .tongue, .sand: return self
        }
    }
}
#endif
