import SwiftUI

/// The tag's string (#1751, board f2 "la ficelle"): a `Shape` computed from
/// the assembly's layout, never an image. Every path is in object units
/// (`size.width == 100`) and scaled to the frame it is drawn in, so the
/// object's frame and the string's agree at every size.
///
/// - With a photo: the string goes twice round the print at 40 % of its
///   height. Its two bands cross the print's face (`over`); where it turns
///   round the sides (`under`) it is drawn below the print, so a turn shows
///   only past the print's edge, coming from behind. It knots on the face
///   (`knot`: a bow, two tails) and its lead runs to the tag's eyelet and
///   through it (`lead`).
/// - Without a photo: it leaves the eyelet in a loop (`over`) and knots at
///   the eyelet (`knot`), two short tails over the tag.
///
/// The print's and the tag's tilts are applied here as the view applies them
/// (`rotationEffect` about each rect's centre), so the string lies on them.
struct TagString: Shape {
    enum Part {
        /// The turns behind the print's sides.
        case under
        /// The bands across the print, or the lone tag's loop.
        case over
        /// The bow and its tails, or the knot at the eyelet.
        case knot
        /// The run from the knot to the eyelet, and its turn through it.
        case lead
        /// The knot's core: filled, not stroked.
        case core
    }

    let geometry: Geometry
    let part: Part
    /// The strand's twist instead of the strand: short slanted hatches along
    /// `over` and `lead`, so the string reads as laid cord, not a ribbon.
    var twist = false

    func path(in rect: CGRect) -> Path {
        let scale = rect.width / 100
        let path: Path
        switch (part, twist) {
        case (.under, _): path = geometry.under
        case (.over, false): path = geometry.over
        case (.over, true): path = geometry.overTwist
        case (.knot, _): path = geometry.knot
        case (.lead, false): path = geometry.lead
        case (.lead, true): path = geometry.leadTwist
        case (.core, _): path = geometry.core
        }
        return path.applying(CGAffineTransform(translationX: rect.minX, y: rect.minY).scaledBy(x: scale, y: scale))
    }

    // MARK: - Geometry

    /// One turn round a side of the print, in the print's own units (its
    /// top-leading corner at the origin, before its tilt): from one band
    /// under the print, out past the edge to `reach`, and back under it.
    struct Turn: Equatable {
        let start: CGPoint
        let reach: CGPoint
        let end: CGPoint
    }

    /// A band across the print, in the print's own units.
    struct Band: Equatable {
        let start: CGPoint
        let end: CGPoint
    }

    struct Geometry {
        var under = Path()
        var over = Path()
        var knot = Path()
        var lead = Path()
        var core = Path()
        var overTwist = Path()
        var leadTwist = Path()
        /// The print's case: what fastens it, in the print's own units.
        var turns: [Turn] = []
        var bands: [Band] = []
        var knotOnPrint: CGPoint = .zero
        /// Where the lead ends, in object units: the eyelet's centre.
        var leadEnd: CGPoint = .zero
        /// The lone tag's loop, in object units.
        var loopStart: CGPoint = .zero
        var loopApex: CGPoint = .zero
        var loopEnd: CGPoint = .zero
    }

    /// The string for `layout`. A mirrored layout (right-to-left) is drawn
    /// with mirrored tilts, and the knot's shapes are mirrored with it.
    static func geometry(_ layout: TagAssembly.Layout, mirrored: Bool) -> Geometry {
        let sign: Double = mirrored ? -1 : 1
        let tagTilt = layout.print == nil ? 0 : sign * TagAssembly.tagTilt
        let eyelet = TagAssembly.eyeletCentre(layout, tilt: tagTilt)
        // Board px to object units: the board's tag is 176 px wide.
        let px = layout.tag.width / 100 / 1.76
        var geometry = layout.print.map {
            wrapped(print: $0, eyelet: eyelet, px: px, printTilt: sign * TagAssembly.printTilt,
                    flip: mirrored ? -1 : 1)
        } ?? loop(layout, eyelet: eyelet, px: px, flip: mirrored ? -1 : 1)
        let thickness = TagAssembly.string * layout.tag.width / 100
        geometry.overTwist = twists(along: geometry.over, thickness: thickness)
        geometry.leadTwist = twists(along: geometry.lead, thickness: thickness)
        return geometry
    }

    /// Slanted hatches across a strand of `thickness`, one every
    /// `TagAssembly.twist + twistGap` tag units along it: the cord's lay.
    static func twists(along path: Path, thickness: CGFloat) -> Path {
        let spacing = (TagAssembly.twist + TagAssembly.twistGap) / TagAssembly.string * thickness
        let half = 0.42 * thickness
        // The lay's angle to the strand: a cord's strands cross it at ~55°.
        let slant = 55.0 * .pi / 180
        var hatches = Path()
        var travelled = 0.5 * spacing
        var last: CGPoint?
        func visit(_ point: CGPoint, starts: Bool) {
            defer { last = point }
            guard !starts, let from = last else { return }
            let dx = point.x - from.x, dy = point.y - from.y
            let step = hypot(dx, dy)
            guard step > 0 else { return }
            travelled -= step
            guard travelled <= 0 else { return }
            travelled += spacing
            let angle: CGFloat = atan2(dy, dx) + CGFloat(slant)
            let ux = cos(angle) * half, uy = sin(angle) * half
            hatches.move(to: CGPoint(x: point.x - ux, y: point.y - uy))
            hatches.addLine(to: CGPoint(x: point.x + ux, y: point.y + uy))
        }
        walk(path, step: 0.05 * spacing, visit: visit)
        return hatches
    }

    /// Calls `visit` at points along `path`, no further than about `step`
    /// apart on lines, 64 or 96 per curve; a move starts a new run (`starts`).
    private static func walk(_ path: Path, step: CGFloat, visit: (CGPoint, Bool) -> Void) {
        var last: CGPoint?
        path.forEach { element in
            switch element {
            case .move(let to):
                last = to
                visit(to, true)
            case .line(let to):
                let from: CGPoint = last ?? to
                let length: CGFloat = hypot(to.x - from.x, to.y - from.y)
                let count: Int = max(1, Int(length / step))
                for index in 1...count {
                    visit(lerp(from, to, CGFloat(index) / CGFloat(count)), false)
                }
                last = to
            case .quadCurve(let to, let control):
                let from: CGPoint = last ?? to
                for index in 1...64 {
                    let f: CGFloat = CGFloat(index) / 64
                    let g: CGFloat = 1 - f
                    let a: CGFloat = g * g
                    let b: CGFloat = 2 * g * f
                    let c: CGFloat = f * f
                    let x: CGFloat = a * from.x + b * control.x + c * to.x
                    let y: CGFloat = a * from.y + b * control.y + c * to.y
                    visit(CGPoint(x: x, y: y), false)
                }
                last = to
            case .curve(let to, let control1, let control2):
                let from: CGPoint = last ?? to
                for index in 1...96 {
                    let f: CGFloat = CGFloat(index) / 96
                    let g: CGFloat = 1 - f
                    let a: CGFloat = g * g * g
                    let b: CGFloat = 3 * g * g * f
                    let c: CGFloat = 3 * g * f * f
                    let d: CGFloat = f * f * f
                    let x: CGFloat = a * from.x + b * control1.x + c * control2.x + d * to.x
                    let y: CGFloat = a * from.y + b * control1.y + c * control2.y + d * to.y
                    visit(CGPoint(x: x, y: y), false)
                }
                last = to
            case .closeSubpath:
                break
            }
        }
    }

    private static func lerp(_ from: CGPoint, _ to: CGPoint, _ f: CGFloat) -> CGPoint {
        let x: CGFloat = from.x + (to.x - from.x) * f
        let y: CGFloat = from.y + (to.y - from.y) * f
        return CGPoint(x: x, y: y)
    }

    /// Twice round the print, knotted on its face, then to the eyelet.
    private static func wrapped(print: CGRect, eyelet: CGPoint, px: CGFloat, printTilt: Double,
                                flip: CGFloat) -> Geometry {
        var geometry = Geometry()
        let width = print.width, height = print.height
        let top = 0.4 * height
        // Two strands of a 2.6 px string, 5 px apart (board f2).
        let gap = 5 * px
        let bottom = top + gap
        // The bands pass the edges by a hair, so the turn joins them with no seam.
        let overshoot = 0.4 * px
        // A turn starts and ends under the print and reaches past its side.
        let tuck = 2.2 * px
        let bulge = 8 * px
        geometry.bands = [Band(start: CGPoint(x: -overshoot, y: top), end: CGPoint(x: width + overshoot, y: top)),
                          Band(start: CGPoint(x: -overshoot, y: bottom),
                               end: CGPoint(x: width + overshoot, y: bottom))]
        let middle = (top + bottom) / 2
        let leading = Turn(start: CGPoint(x: tuck, y: top),
                           reach: CGPoint(x: 0.5 * tuck - 0.5 * bulge, y: middle),
                           end: CGPoint(x: tuck, y: bottom))
        let trailing = Turn(start: CGPoint(x: width - tuck, y: top),
                            reach: CGPoint(x: width - 0.5 * tuck + 0.5 * bulge, y: middle),
                            end: CGPoint(x: width - tuck, y: bottom))
        geometry.turns = [leading, trailing]

        // The knot two thirds across the face, between the bands (leading-to-trailing).
        let knotX = flip > 0 ? 0.62 * width : 0.38 * width
        let knot = CGPoint(x: knotX, y: middle)
        geometry.knotOnPrint = knot

        var under = Path()
        for (turn, control) in [(leading, -bulge), (trailing, width + bulge)] {
            under.move(to: turn.start)
            under.addQuadCurve(to: turn.end, control: CGPoint(x: control, y: middle))
        }
        var over = Path()
        for band in geometry.bands {
            over.move(to: band.start)
            over.addLine(to: band.end)
        }
        // Into the object's units, the print's tilt applied about its centre.
        let toObject = placement(print, degrees: printTilt)
        geometry.under = under.applying(toObject)
        geometry.over = over.applying(toObject)
        geometry.knot = bow(at: knot, px: px, flip: flip).applying(toObject)
        let knotInObject = knot.applying(toObject)
        geometry.core = Path(ellipseIn: CGRect(x: knotInObject.x - 3.2 * px, y: knotInObject.y - 3.2 * px,
                                               width: 6.4 * px, height: 6.4 * px))
        geometry.lead = lead(from: knotInObject, to: eyelet, px: px, flip: flip)
        geometry.leadEnd = eyelet
        return geometry
    }

    /// The bow on the print's face (board f2): two loops either side of the knot, two tails.
    private static func bow(at knot: CGPoint, px: CGFloat, flip: CGFloat) -> Path {
        func at(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: knot.x + flip * x * px, y: knot.y + y * px) }
        var bow = Path()
        bow.move(to: knot)
        bow.addCurve(to: at(-18, 1), control1: at(-14, -12), control2: at(-26, -6))
        bow.addCurve(to: knot, control1: at(-13, 5), control2: at(-6, 2))
        bow.addCurve(to: at(22, -5), control1: at(8, -12), control2: at(24, -14))
        bow.addCurve(to: knot, control1: at(20, 1), control2: at(8, 1))
        bow.move(to: knot)
        bow.addCurve(to: at(-22, 14), control1: at(-6, 6), control2: at(-14, 12))
        bow.move(to: knot)
        bow.addCurve(to: at(-6, 20), control1: at(3, 7), control2: at(1, 14))
        return bow
    }

    /// The lead: from the knot, sagging a little, to the eyelet; then through it and round its rim.
    private static func lead(from knot: CGPoint, to eyelet: CGPoint, px: CGFloat, flip: CGFloat) -> Path {
        let dx = eyelet.x - knot.x, dy = eyelet.y - knot.y
        var lead = Path()
        lead.move(to: knot)
        lead.addCurve(to: eyelet,
                      control1: CGPoint(x: knot.x + 0.375 * dx, y: knot.y + 0.29 * dy),
                      control2: CGPoint(x: knot.x + 0.69 * dx, y: knot.y + 0.65 * dy))
        func rim(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: eyelet.x + flip * x * px, y: eyelet.y + y * px) }
        lead.addCurve(to: rim(1, -10), control1: rim(5, -2), control2: rim(6, -8))
        lead.addCurve(to: rim(-5, -2), control1: rim(-4, -12), control2: rim(-8, -6))
        return lead
    }

    /// The lone tag's loop, rising from the eyelet and back, knotted there.
    private static func loop(_ layout: TagAssembly.Layout, eyelet: CGPoint, px: CGFloat, flip: CGFloat) -> Geometry {
        var geometry = Geometry()
        let t = layout.tag.width / 100
        func at(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: eyelet.x + flip * x * t, y: eyelet.y + y * t) }
        // The apex sits a string's thickness under the object's top.
        let apexY = layout.tag.minY - (TagAssembly.loopRise - 1.6) * t
        let start = at(-1.3, -0.6)
        let end = at(1.4, -0.9)
        let apex = CGPoint(x: eyelet.x - flip * 1.5 * t, y: apexY)
        var over = Path()
        over.move(to: start)
        over.addCurve(to: apex, control1: at(-12, -13), control2: CGPoint(x: eyelet.x - flip * 11 * t, y: apexY))
        over.addCurve(to: end, control1: CGPoint(x: eyelet.x + flip * 8 * t, y: apexY), control2: at(10, -14))
        geometry.over = over
        geometry.loopStart = start
        geometry.loopApex = apex
        geometry.loopEnd = end

        // The knot at the eyelet: a turn round its rim, then two short tails over the tag.
        func board(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: eyelet.x + flip * x * px, y: eyelet.y + y * px) }
        var knot = Path()
        knot.move(to: board(-4, 2))
        knot.addCurve(to: board(4, 8), control1: board(-6, 8), control2: board(0, 12))
        knot.addCurve(to: board(2, -2), control1: board(7, 4), control2: board(4, -1))
        knot.move(to: eyelet)
        knot.addCurve(to: board(20, 4), control1: board(7, 2), control2: board(14, 0))
        knot.addCurve(to: board(30, 14), control1: board(25, 7), control2: board(25, 12))
        knot.move(to: eyelet)
        knot.addCurve(to: board(8, 15), control1: board(4, 6), control2: board(3, 12))
        geometry.knot = knot
        geometry.core = Path(ellipseIn: CGRect(x: eyelet.x - 3 * px, y: eyelet.y - 3 * px,
                                               width: 6 * px, height: 6 * px))
        return geometry
    }

    /// The print's own units into the object's: moved to its corner, turned about its centre.
    static func placement(_ rect: CGRect, degrees: Double) -> CGAffineTransform {
        let centre = CGPoint(x: rect.midX, y: rect.midY)
        return CGAffineTransform(translationX: centre.x, y: centre.y)
            .rotated(by: degrees * .pi / 180)
            .translatedBy(x: rect.minX - centre.x, y: rect.minY - centre.y)
    }
}
