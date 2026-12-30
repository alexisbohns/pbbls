#if DEBUG
import CoreGraphics
import Foundation
import JavaScriptCore

/// An approved picture: its cloth, and the patches the app lays on it.
struct ClothBenchPicture: Identifiable {
    struct Laid {
        let patch: ClothPatch
        /// Where its middle goes, from the cloth's corner, in points.
        let place: CGPoint
    }

    let title: String
    let piece: ClothPiece
    var names: [ClothName] = []
    var laid: [Laid] = []
    /// The room around the cloth, in points. Only needed under a patch.
    var pad = 0.0
    /// The board's own width, in points, with the cloth in its middle. Nil: as wide as the cloth.
    var width: Double?
    /// The files it is kept in, and whether each is the night's. Named as the web's in `build/pictures`.
    let files: [(name: String, night: Bool)]

    var id: String { files[0].name }

    /// Where each person of a band is, from its left: their name or their drawing, the wider one.
    var people: [ClosedRange<Double>] {
        guard case .band(let band) = piece else { return [] }
        return zip(band.marks, names).map { mark, name in
            let half = max(mark.side, ClothLetters.width(name.text, size: name.size)) / 2
            return name.centre - half...name.centre + half
        }
    }

    /// Drawn on nothing, or on `paper`.
    func draw(_ engine: ClothEngine, density: Double, night: Bool, paper: CGColor? = nil) async throws -> CGImage {
        let cloth = try await engine.paint(ClothJob(piece: piece, names: names, density: density, night: night))
        if laid.isEmpty && paper == nil { return cloth }
        let wide = width.map { Int($0 * density) } ?? cloth.width
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let canvas = CGContext(
                data: nil, width: wide, height: cloth.height, bitsPerComponent: 8, bytesPerRow: 0, space: space,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else { throw ClothBenchError.noCanvas }
        if let paper {
            canvas.setFillColor(paper)
            canvas.fill(CGRect(x: 0, y: 0, width: wide, height: cloth.height))
        }
        /// `middle` is in pixels from the top left. The canvas counts up from its foot.
        func lay(_ picture: CGImage, _ middle: CGPoint) {
            let size = CGSize(width: picture.width, height: picture.height)
            canvas.draw(picture, in: CGRect(
                x: middle.x - size.width / 2, y: CGFloat(canvas.height) - middle.y - size.height / 2,
                width: size.width, height: size.height))
        }
        lay(cloth, CGPoint(x: Double(wide) / 2, y: Double(cloth.height) / 2))
        let left = Double(wide - cloth.width) / 2
        for one in laid {
            let job = ClothJob(piece: .patch(one.patch), names: [], density: density, night: night)
            lay(try await engine.paint(job), CGPoint(
                x: left + (one.place.x + pad) * density, y: (one.place.y + pad) * density))
        }
        guard let picture = canvas.makeImage() else { throw ClothBenchError.noCanvas }
        return picture
    }
}

extension ClothBenchPicture {
    /// The thirty approved pictures, and the long band.
    static func all(_ inputs: ClothBenchInputs, _ package: ClothBenchPackage) throws -> [ClothBenchPicture] {
        try cotton(inputs, package) + sands(inputs) + patches(inputs)
    }

    private static func cotton(
        _ inputs: ClothBenchInputs, _ package: ClothBenchPackage
    ) throws -> [ClothBenchPicture] {
        func band(
            _ title: String, _ band: ClothBenchBand, _ files: [(name: String, night: Bool)]
        ) throws -> ClothBenchPicture {
            let (piece, names) = try band.placed(inputs)
            let laid = zip(band.people, names).compactMap { person, name in
                person.patch.map { Laid(patch: $0, place: CGPoint(x: name.centre, y: band.centre)) }
            }
            return ClothBenchPicture(
                title: title, piece: piece, names: names, laid: laid, pad: package.pad, files: files)
        }
        func tongue(_ title: String, _ end: ClothTongue.End, _ file: String, night: Bool) throws -> ClothBenchPicture {
            guard let place = package.tongues[end] else { throw ClothBenchError.unknown("\(end) tongue") }
            return ClothBenchPicture(
                title: title, piece: .tongue(ClothTongue(end: end)),
                laid: [Laid(patch: try inputs.profilePatch(radius: 60), place: place)], pad: package.pad,
                width: 224, files: [(file, night)])
        }
        return [
            try band("Band of the cover", .cover(inputs), [("b-r-couv", false)]),
            try band("Six people", .six(inputs), [("b-r-six-droit", false), ("b-r-six-droit-nuit", true)]),
            try band("Twelve people", .twelve(inputs), [("b-r-douze-droit", false)]),
            try tongue("Round tongue", .round, "b-r-langue-rond", night: false),
            try tongue("Split tongue", .split, "b-r-langue-fendu-nuit", night: true)
        ]
    }

    private static func sands(_ inputs: ClothBenchInputs) throws -> [ClothBenchPicture] {
        [
            ClothBenchPicture(
                title: "Ordinary month, 24 pebbles", piece: try inputs.sand("type"),
                files: [("seul-type", false), ("seul-type-nuit", true)]),
            ClothBenchPicture(
                title: "Light month, 3 pebbles", piece: try inputs.sand("leger"), files: [("seul-leger", false)]),
            ClothBenchPicture(
                title: "Full month, 62 pebbles", piece: try inputs.sand("charge"), files: [("seul-charge", false)])
        ]
    }

    private static func patches(_ inputs: ClothBenchInputs) throws -> [ClothBenchPicture] {
        let grounds: [(String, ClothPatch.Ground)] = [
            ("uni", .plain), ("chevrons", .chevrons), ("vagues", .waves), ("soleil", .rays)
        ]
        let shapes: [(String, ClothPatch.Shape)] = [
            ("rond", .round), ("galet", .pebble), ("hexagone", .hexagon), ("ecu", .shield)
        ]
        let hard: [(String, (shape: ClothPatch.Shape, threads: ClothPatch.Threads))] = [
            ("trait", (.round, .sapin)), ("point", (.pebble, .garance)), ("fouillis", (.pentagon, .nuit)),
            ("mot", (.hexagon, .ocre)), ("coin", (.round, .prune)), ("spirale", (.shield, .ecru)),
            ("long", (.round, .ciel)), ("points", (.pebble, .rose)), ("epais", (.pentagon, .encre))
        ]
        func picture(_ title: String, _ file: String, _ patch: ClothPatch) -> ClothBenchPicture {
            ClothBenchPicture(title: title, piece: .patch(patch), files: [(file, false)])
        }
        return try ClothPatch.Stitching.allCases.map {
            picture("Stitching \($0.rawValue)", "e-palier\($0.rawValue)", try inputs.patch(stitching: $0))
        } + grounds.map { name, ground in
            picture("Ground: \(ground.rawValue)", "e-fond-\(name)", try inputs.patch(ground: ground))
        } + shapes.map { name, shape in
            picture(
                "Shape: \(shape.rawValue)", "e-forme-\(name)",
                try inputs.patch(radius: 50, shape: shape, stitching: .line))
        } + hard.map { name, look in
            picture(
                "Difficult drawing: \(name)", "e-dur-\(name)",
                try inputs.patch(radius: 46, shape: look.shape, threads: look.threads, stitching: .line, of: name))
        }
    }
}

/// What the bench needs of the package that the engine has no use for, read from its script.
struct ClothBenchPackage {
    /// The approved boards' paper.
    let paper: (day: CGColor, night: CGColor)
    /// The middle of the patch on each tongue, from its corner.
    let tongues: [ClothTongue.End: CGPoint]
    /// The room around every piece of cotton, where its shadow falls, in points.
    let pad: Double
    let version: String

    init(bundle: Bundle = .main) throws {
        guard let script = bundle.url(forResource: "cloth", withExtension: "js"),
              let version = bundle.url(forResource: "cloth-version", withExtension: "json"),
              let context = JSContext()
        else { throw ClothError.unavailable }
        context.evaluateScript(try String(contentsOf: script, encoding: .utf8))
        let versions = try JSONDecoder().decode([String: String].self, from: Data(contentsOf: version))
        guard let engine = versions["engine"], !engine.isEmpty else {
            throw ClothBenchError.unknown("engine in cloth-version.json")
        }
        self.version = engine
        let tongue = #"{"piece":{"kind":"tongue","end":"round"},"density":1,"night":false}"#
        let plan = context.objectForKeyedSubscript("clothPlan")?.call(withArguments: [tongue])
        guard let pad = plan?.forProperty("pad")?.toDouble(), pad.isFinite else {
            throw ClothError.script("cloth: no room around the cotton")
        }
        self.pad = pad

        func paper(night: Bool) throws -> CGColor {
            // Flat, a sand is the paper it is made for.
            let sand = #"{"kind":"sand","side":1,"pebbles":[]}"#
            let flat = context.objectForKeyedSubscript("clothFlat")?.call(withArguments: [sand, night])
            guard let rgb = flat?.forProperty("cloth")?.toArray() as? [Double], rgb.count == 3 else {
                throw ClothError.script("cloth: no paper")
            }
            return CGColor(srgbRed: rgb[0], green: rgb[1], blue: rgb[2], alpha: 1)
        }
        self.paper = (try paper(night: false), try paper(night: true))

        let sizes = context.objectForKeyedSubscript("clothTongues")?.call(withArguments: [])
        var tongues: [ClothTongue.End: CGPoint] = [:]
        for end in [ClothTongue.End.round, .split] {
            guard let size = sizes?.forProperty(end.rawValue),
                  let width = size.forProperty("width")?.toDouble(),
                  let centre = size.forProperty("patchCentre")?.toDouble(), width.isFinite, centre.isFinite
            else { throw ClothError.script("cloth: no \(end.rawValue) tongue") }
            tongues[end] = CGPoint(x: width / 2, y: centre)
        }
        self.tongues = tongues
    }
}
#endif
