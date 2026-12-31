import CoreGraphics
import SwiftUI

extension ClothPiece {
    /// The cloth's own size, in points, without the room for its shadow.
    var size: CGSize {
        switch self {
        case .band(let band): return CGSize(width: band.width, height: band.height)
        case .tongue(let tongue):
            let rule = ClothFlatRules.tongue(tongue.end)
            return CGSize(width: rule.width, height: rule.height)
        case .patch(let patch): return CGSize(width: patch.radius * 2, height: patch.radius * 2)
        case .sand(let sand): return CGSize(width: sand.side, height: sand.side)
        }
    }

    /// The room around the cloth in its picture, in points.
    var pad: Double {
        switch self {
        case .band, .tongue: ClothFlatRules.cottonPad
        case .patch: ClothFlatRules.patchPad
        case .sand: ClothFlatRules.sandPad
        }
    }

    /// The sand has none: nothing of it is drawn flat.
    fileprivate func colours(night: Bool) -> ClothFlatRules.Colours {
        if case .patch(let patch) = self { return ClothFlatRules.patch(patch.threads, night: night) }
        return ClothFlatRules.cotton(night: night)
    }
}

/// The cloth without its weave, over the whole of its picture's place: what is seen until the picture is
/// ready. It needs neither the script nor Metal, so it is there at the first frame.
struct ClothFlat: View {
    let piece: ClothPiece
    var names: [ClothName] = []
    let night: Bool
    @State private var cache = ClothFlatCache()

    var body: some View {
        let shapes = cache.shapes(of: piece, names)
        let colours = piece.colours(night: night), light = ClothFlatRules.scallopLight(night: night)
        let size = piece.size, room = piece.pad * 2
        Canvas { context, _ in
            for layer in shapes.layers { layer.draw(in: context, colours, scallop: light) }
        }
        .frame(width: size.width + room, height: size.height + room)
    }
}

/// The shapes last worked out: drawings are read and names measured once, not at each body.
private final class ClothFlatCache {
    private struct Cloth: Equatable { let piece: ClothPiece, names: [ClothName] }
    private var last: (cloth: Cloth, shapes: ClothFlatShapes)?

    func shapes(of piece: ClothPiece, _ names: [ClothName]) -> ClothFlatShapes {
        let cloth = Cloth(piece: piece, names: names)
        if let last, last.cloth == cloth { return last.shapes }
        let shapes = ClothFlatShapes(piece, names: names)
        last = (cloth, shapes)
        return shapes
    }
}

/// What a flat cloth is made of, in points, its picture's corner at 0. The numbers are the package's,
/// `ClothFlatRules`; what is done with them follows `src/plan.ts` and the shaders' edges.
struct ClothFlatShapes {
    enum Ink {
        case cloth, thread, names, hem
        /// A colour of the piece's own scallop.
        case own(ClothFlatRules.Colour)
    }

    /// Drawn one over the other.
    struct Layer {
        let path: CGPath
        let ink: Ink
        /// The width of a line. Nil: the path is filled.
        var line: Double?
        /// Nothing of the layer shows outside it.
        var inside: CGPath?
    }

    struct Thread {
        let path: CGPath
        let width: Double
    }

    private(set) var layers: [Layer] = []
    /// The drawings, for the tests: they are among the layers.
    private(set) var threads: [Thread] = []

    init(_ piece: ClothPiece, names: [ClothName] = []) {
        switch piece {
        case .band(let band): add(band, names, in: piece.size)
        case .tongue(let tongue): add(tongue)
        case .patch(let patch): add(patch)
        // Its picture is a clear layer of light and shade: the paper is whoever lays it out's, and a
        // square of the paper it is made for would be seen on any other.
        case .sand: break
        }
    }

    private mutating func add(_ band: ClothBand, _ names: [ClothName], in size: CGSize) {
        let pad = ClothFlatRules.cottonPad
        let cloth = CGRect(x: pad, y: pad, width: band.width, height: band.height)
        // Without ends, it runs past the picture.
        let seen = band.ends ? cloth : cloth.insetBy(dx: -pad, dy: 0)
        layers.append(Layer(path: CGPath(rect: seen, transform: nil), ink: .cloth))
        for mark in band.marks {
            let middle = CGPoint(x: pad + mark.x, y: pad + band.centre)
            guard let path = Self.sewn(mark.strokes ?? [], room: mark.side, at: middle) else { continue }
            let thread = Thread(path: path, width: ClothFlatRules.cottonPen(side: mark.side)
                * ClothFlatRules.stitchWidth(mark.stitch) * 2)
            threads.append(thread)
            layers.append(Layer(path: path, ink: .thread, line: thread.width))
        }
        guard let strip = band.names else { return }
        let place = CGRect(x: pad, y: pad + strip.top, width: band.width, height: strip.height)
        // A sewn name is a fine thread: the font's letters alone are as fine. The others are thickened, as
        // they are when written on the picture.
        let fine = CGMutablePath(), thick = CGMutablePath()
        for name in names {
            let isSewn = ClothAlphabet.width(name.text, size: name.size) != nil
            (isSewn ? fine : thick).addPath(ClothLetters.outline(name, in: place, perPoint: 1))
        }
        layers.append(Layer(path: fine, ink: .names))
        layers.append(Layer(path: thick, ink: .names))
        layers.append(Layer(path: thick, ink: .names, line: ClothLettering.stroke))
    }

    private mutating func add(_ tongue: ClothTongue) {
        let rule = ClothFlatRules.tongue(tongue.end), pad = ClothFlatRules.cottonPad
        let left = pad, right = pad + rule.width, middle = pad + rule.width / 2, foot = pad + rule.height
        let cloth = CGMutablePath()
        // It hangs from above, past the picture.
        cloth.move(to: CGPoint(x: right, y: 0))
        if rule.cut > 0 {
            cloth.addLines(between: [
                CGPoint(x: right, y: 0), CGPoint(x: right, y: foot), CGPoint(x: middle, y: foot - rule.cut),
                CGPoint(x: left, y: foot), CGPoint(x: left, y: 0)
            ])
        } else {
            let centre = CGPoint(x: middle, y: foot - rule.width / 2)
            // Clockwise to the eye: y goes down.
            cloth.addArc(center: centre, radius: rule.width / 2, startAngle: 0, endAngle: .pi, clockwise: false)
            cloth.addLine(to: CGPoint(x: left, y: 0))
        }
        cloth.closeSubpath()
        layers.append(Layer(path: cloth, ink: .cloth))
    }

    private mutating func add(_ patch: ClothPatch) {
        let radius = patch.radius, middle = radius + ClothFlatRules.patchPad
        let centre = CGPoint(x: middle, y: middle)
        let scallop = (patch.scallop ?? []).filter { $0.count == 3 }.map { rgb in
            ClothFlatRules.Colour(red: Double(rgb[0]) / 255, green: Double(rgb[1]) / 255, blue: Double(rgb[2]) / 255)
        }
        let distances = ClothFlatRules.edge(patch.shape, scalloped: !scallop.isEmpty).map { $0 * radius }
        let edge = Self.around(centre, distances)
        let isBound = scallop.isEmpty && patch.stitching != .cut
        // Under a border the cloth stops halfway, so that none of it is seen around.
        var ground = isBound
            ? Self.around(centre, distances.map { $0 * (1 - ClothFlatRules.border / 2) }) : edge
        if !scallop.isEmpty {
            for (path, colour) in Self.lobes(of: patch.shape, around: centre, reach: radius * 2, colours: scallop) {
                layers.append(Layer(path: path, ink: .own(colour), inside: edge))
            }
            let plain = ClothFlatRules.edge(patch.shape, scalloped: false)
            ground = Self.around(centre, plain.map { $0 * radius * ClothFlatRules.scallopGround })
        }
        layers.append(Layer(path: ground, ink: .cloth))
        let place = CGPoint(x: middle, y: middle + radius * ClothFlatRules.drop(patch.shape))
        let room = radius * ClothFlatRules.room(patch.stitching)
        if let path = Self.sewn(patch.strokes ?? [], room: room, at: place) {
            let thread = Thread(path: path, width: ClothFlatRules.patchPen(radius: radius) * 2)
            threads.append(thread)
            layers.append(Layer(path: path, ink: .thread, line: thread.width, inside: ground))
        }
        // The border is wound over what comes near the edge. A cut piece has none.
        if isBound {
            let border = 2 * radius * ClothFlatRules.border
            layers.append(Layer(path: edge, ink: .hem, line: border, inside: edge))
        }
    }

    /// A shape by its distances from the centre, clockwise from the right.
    private static func around(_ centre: CGPoint, _ distances: [Double]) -> CGPath {
        let path = CGMutablePath()
        path.addLines(between: distances.enumerated().map { index, far in
            let angle = Double(index) / Double(distances.count) * 2 * .pi
            return CGPoint(x: centre.x + far * cos(angle), y: centre.y + far * sin(angle))
        })
        path.closeSubpath()
        return path
    }

    /// Slices wider than the patch, a path for each colour of its scallop, the first at the top.
    private static func lobes(
        of shape: ClothPatch.Shape, around centre: CGPoint, reach: Double, colours: [ClothFlatRules.Colour]
    ) -> [(CGPath, ClothFlatRules.Colour)] {
        let starts = ClothFlatRules.lobes(shape)
        return colours.enumerated().map { index, colour in
            let path = CGMutablePath()
            for lobe in stride(from: index, to: starts.count, by: colours.count) {
                path.move(to: centre)
                for turn in [starts[lobe], starts[(lobe + 1) % starts.count]] {
                    let angle = turn * 2 * .pi
                    path.addLine(to: CGPoint(x: centre.x + reach * cos(angle), y: centre.y + reach * sin(angle)))
                }
                path.closeSubpath()
            }
            return (path, colour)
        }
    }
}

/// A person's drawing, placed as `threadOf` and the stones' `signFrom` place it.
extension ClothFlatShapes {
    /// The drawing in its room, its box's middle at `place`. Nil when there is nothing in it.
    /// A stroke with a mistake in it is left out whole by the app's parser, while the engine sews what comes
    /// before the mistake: such a drawing is barer here, and may be placed otherwise, until its picture comes.
    private static func sewn(_ strokes: [GlyphStroke], room: Double, at place: CGPoint) -> CGPath? {
        let lines: [(path: CGPath, width: Double)] = strokes.flatMap { stroke in
            (SVGPathParser.parse(stroke.d).map(parts) ?? []).map { ($0, stroke.width) }
        }
        let box = lines.reduce(CGRect.null) { $0.union($1.path.boundingBoxOfPath) }
        let side = max(box.width, box.height)
        guard !lines.isEmpty, side.isFinite, box.midX.isFinite, box.midY.isFinite else { return nil }
        let scale = room / max(side, ClothFlatRules.smallDrawing)
        let sewn = CGMutablePath()
        func dot(_ middle: CGPoint) {
            let radius = ClothFlatRules.dot * side * scale
            let round = CGRect(origin: middle, size: .zero).insetBy(dx: -radius, dy: -radius)
            // With its middle, so that the thread leaves no hole.
            sewn.addLines(between: [middle, CGPoint(x: round.maxX, y: middle.y)])
            sewn.addEllipse(in: round)
        }
        // No larger than the pen that drew it: the whole drawing is one dot.
        if side <= lines.map(\.width).max() ?? 0 {
            dot(.zero)
        } else {
            for line in lines {
                let own = line.path.boundingBoxOfPath
                if max(own.width, own.height) <= line.width / 2 {
                    dot(CGPoint(x: own.midX * scale, y: own.midY * scale))
                } else {
                    sewn.addPath(line.path, transform: CGAffineTransform(scaleX: scale, y: scale))
                }
            }
        }
        // Its middle is taken last: a dot at the edge is wider than what was drawn.
        let whole = sewn.boundingBoxOfPath
        var move = CGAffineTransform(translationX: place.x - whole.midX, y: place.y - whole.midY)
        return sewn.copy(using: &move)
    }

    /// The path's lines one by one. A move that draws nothing is none.
    private static func parts(of path: CGPath) -> [CGPath] {
        var lines: [CGPath] = []
        var line: CGMutablePath?
        var start = CGPoint.zero
        func drawing() -> CGMutablePath {
            if let line { return line }
            let new = CGMutablePath()
            new.move(to: start)
            line = new
            return new
        }
        func end() {
            if let line { lines.append(line) }
            line = nil
        }
        path.applyWithBlock { element in
            let points = element.pointee.points
            switch element.pointee.type {
            case .moveToPoint:
                end()
                start = points[0]
            case .addLineToPoint: drawing().addLine(to: points[0])
            case .addQuadCurveToPoint: drawing().addQuadCurve(to: points[1], control: points[0])
            case .addCurveToPoint: drawing().addCurve(to: points[2], control1: points[0], control2: points[1])
            case .closeSubpath:
                drawing().addLine(to: start)
                end()
            @unknown default: break
            }
        }
        end()
        return lines
    }
}

extension ClothFlatShapes.Layer {
    fileprivate func draw(in context: GraphicsContext, _ colours: ClothFlatRules.Colours, scallop light: Double) {
        var context = context
        if let inside { context.clip(to: Path(inside)) }
        let colour: ClothFlatRules.Colour? = switch ink {
        case .cloth: colours.cloth
        case .thread: colours.thread
        case .names: colours.names
        case .hem: colours.hem
        case .own(let own):
            ClothFlatRules.Colour(red: own.red * light, green: own.green * light, blue: own.blue * light)
        }
        guard let colour else { return }
        let shading = GraphicsContext.Shading.color(Color(cgColor: CGColor(
            srgbRed: colour.red, green: colour.green, blue: colour.blue, alpha: 1)))
        if let line {
            let style = StrokeStyle(lineWidth: line, lineCap: .round, lineJoin: .round)
            context.stroke(Path(path), with: shading, style: style)
        } else {
            context.fill(Path(path), with: shading)
        }
    }
}
