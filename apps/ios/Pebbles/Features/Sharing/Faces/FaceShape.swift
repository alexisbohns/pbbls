import SwiftUI

// The paths are the web's, copied by script: one line each.
// swiftlint:disable line_length
/// The four outlines of the row of faces, on a 52 × 52 box. The same drawings
/// as `apps/web/components/sharing/face-shapes.ts`.
enum FaceShape: CaseIterable, Shape {
    case me, person, connections, everyone

    static let side: CGFloat = 52

    func path(in rect: CGRect) -> Path {
        let scale = min(rect.width, rect.height) / Self.side
        return drawing.applying(CGAffineTransform(translationX: rect.minX, y: rect.minY).scaledBy(x: scale, y: scale))
    }

    private var drawing: Path {
        switch self {
        case .me:          return Self.shield
        case .person:      return Self.hexagon
        case .connections: return Self.clover
        case .everyone:    return Self.cookie
        }
    }

    /// The clover is made of arcs, which `SVGPath` does not read.
    private static func parsed(_ drawing: String) -> Path {
        guard let path = SVGPathParser.parse(drawing) else {
            assertionFailure("a face outline does not parse")
            return Path(ellipseIn: CGRect(x: 0, y: 0, width: side, height: side))
        }
        return Path(path)
    }

    private static let shield = parsed("M23.4 3.2 Q26 1.6 28.6 3.2 C33 6 38.5 7.6 43.6 7.9 Q47.4 8.2 47.4 12 L47.4 24.5 C47.4 37.5 39.5 45.6 28.4 49.8 Q26 50.7 23.6 49.8 C12.5 45.6 4.6 37.5 4.6 24.5 L4.6 12 Q4.6 8.2 8.4 7.9 C13.5 7.6 19 6 23.4 3.2 Z")
    private static let hexagon = parsed("M21.6 3.3 Q26.0 0.8 30.4 3.3 L43.5 10.9 Q47.8 13.4 47.8 18.4 L47.8 33.6 Q47.8 38.6 43.5 41.1 L30.4 48.7 Q26.0 51.2 21.6 48.7 L8.5 41.1 Q4.2 38.6 4.2 33.6 L4.2 18.4 Q4.2 13.4 8.5 10.9 Z")
    private static let clover = parsed("M26 8.3 A13 13 0 1 1 43.7 26 A13 13 0 1 1 26 43.7 A13 13 0 1 1 8.3 26 A13 13 0 1 1 26 8.3 Z")
    private static let cookie = parsed("M25.3 1.0 Q26.0 0.9 26.7 1.0 Q27.4 1.1 28.1 1.5 Q28.8 1.8 29.5 2.3 Q30.1 2.8 30.7 3.3 Q31.3 3.8 31.8 4.2 Q32.4 4.6 33.0 4.9 Q33.6 5.2 34.2 5.4 Q34.8 5.5 35.5 5.6 Q36.3 5.6 37.0 5.6 Q37.8 5.6 38.6 5.6 Q39.4 5.7 40.1 5.8 Q40.9 6.0 41.5 6.4 Q42.1 6.8 42.6 7.3 Q43.1 7.9 43.4 8.6 Q43.7 9.3 43.9 10.1 Q44.1 10.8 44.2 11.6 Q44.3 12.4 44.5 13.1 Q44.6 13.7 44.9 14.3 Q45.1 14.9 45.5 15.5 Q45.9 16.0 46.5 16.5 Q47.0 16.9 47.6 17.4 Q48.2 17.9 48.8 18.5 Q49.3 19.0 49.8 19.6 Q50.2 20.3 50.5 20.9 Q50.7 21.6 50.7 22.4 Q50.7 23.1 50.5 23.8 Q50.3 24.6 50.0 25.3 Q49.6 26.0 49.2 26.7 Q48.8 27.3 48.5 28.0 Q48.2 28.6 48.0 29.2 Q47.8 29.8 47.7 30.5 Q47.7 31.1 47.8 31.8 Q47.9 32.6 48.0 33.3 Q48.2 34.1 48.3 34.9 Q48.4 35.6 48.3 36.4 Q48.3 37.2 48.0 37.9 Q47.7 38.5 47.3 39.1 Q46.8 39.7 46.2 40.1 Q45.5 40.5 44.8 40.9 Q44.1 41.2 43.3 41.4 Q42.6 41.7 42.0 42.0 Q41.3 42.2 40.8 42.6 Q40.2 42.9 39.8 43.4 Q39.3 43.9 38.9 44.5 Q38.6 45.1 38.2 45.8 Q37.8 46.4 37.4 47.1 Q36.9 47.8 36.4 48.3 Q35.9 48.9 35.2 49.2 Q34.6 49.6 33.9 49.7 Q33.1 49.9 32.4 49.8 Q31.6 49.7 30.9 49.5 Q30.1 49.2 29.4 49.0 Q28.7 48.7 28.0 48.5 Q27.3 48.3 26.6 48.2 Q26.0 48.1 25.4 48.2 Q24.7 48.3 24.0 48.5 Q23.3 48.7 22.6 49.0 Q21.9 49.2 21.1 49.5 Q20.4 49.7 19.6 49.8 Q18.9 49.9 18.1 49.7 Q17.4 49.6 16.8 49.2 Q16.1 48.9 15.6 48.3 Q15.1 47.8 14.6 47.1 Q14.2 46.4 13.8 45.8 Q13.4 45.1 13.1 44.5 Q12.7 43.9 12.2 43.4 Q11.8 42.9 11.2 42.6 Q10.7 42.2 10.0 42.0 Q9.4 41.7 8.7 41.4 Q7.9 41.2 7.2 40.9 Q6.5 40.5 5.8 40.1 Q5.2 39.7 4.7 39.1 Q4.3 38.6 4.0 37.9 Q3.7 37.2 3.7 36.4 Q3.6 35.6 3.7 34.9 Q3.8 34.1 4.0 33.3 Q4.1 32.6 4.2 31.8 Q4.3 31.1 4.3 30.5 Q4.2 29.8 4.0 29.2 Q3.8 28.6 3.5 28.0 Q3.2 27.3 2.8 26.7 Q2.4 26.0 2.0 25.3 Q1.7 24.6 1.5 23.8 Q1.3 23.1 1.3 22.4 Q1.3 21.6 1.5 20.9 Q1.8 20.3 2.2 19.6 Q2.7 19.0 3.2 18.5 Q3.8 17.9 4.4 17.4 Q5.0 16.9 5.5 16.5 Q6.1 16.0 6.5 15.5 Q6.9 14.9 7.1 14.3 Q7.4 13.7 7.5 13.1 Q7.7 12.4 7.8 11.6 Q7.9 10.8 8.1 10.1 Q8.3 9.3 8.6 8.6 Q8.9 7.9 9.4 7.3 Q9.9 6.8 10.5 6.4 Q11.1 6.0 11.9 5.8 Q12.6 5.7 13.4 5.6 Q14.2 5.6 15.0 5.6 Q15.7 5.6 16.5 5.6 Q17.2 5.5 17.8 5.4 Q18.4 5.2 19.0 4.9 Q19.6 4.6 20.2 4.2 Q20.7 3.8 21.3 3.3 Q21.9 2.8 22.5 2.3 Q23.2 1.8 23.9 1.5 Q24.6 1.1 25.3 1.0 Z")
}
// swiftlint:enable line_length

/// Picked, can be picked, a person not picked, Other, "+N".
enum FaceTone { case lit, open, faded, add, count }

/// One shape of the row with its drawing inside. Decorative: the words beside
/// it name it. Its size is the drawing's, not the text's.
struct FaceMark<Content: View>: View {
    let shape: FaceShape
    let tone: FaceTone
    var side: CGFloat = 50
    /// Overlapped by its neighbour: a rim in the bar's colour keeps them apart.
    var isStacked = false
    /// Draws in the colour and at the size it is given.
    @ViewBuilder let content: (Color, CGFloat) -> Content

    var body: some View {
        ZStack {
            shape.fill(fill)
            shape.stroke(stroke, style: StrokeStyle(
                lineWidth: isStacked ? 2 : 1.25, dash: tone == .add ? [4, 3.5] : []))
            content(ink, side * 0.46)
        }
        .frame(width: side, height: side)
        .dynamicTypeSize(.large)
        .accessibilityHidden(true)
    }

    private var fill: Color {
        switch tone {
        case .lit:   Color.pebbles.primary
        case .open:  Color.pebbles.surfaceContainerLowest
        case .faded: Color.pebbles.surfaceContainerLowest.opacity(0.4)
        case .add:   Color.pebbles.surfaceContainerLowest.opacity(0)
        case .count: Color.pebbles.primaryContainer
        }
    }

    private var stroke: Color {
        if isStacked { return Color.pebbles.surfaceContainerLow }
        switch tone {
        case .lit:          return Color.pebbles.primary
        case .open, .faded: return Color.pebbles.outlineVariant
        case .add:          return Color.pebbles.outline
        case .count:        return Color.pebbles.primaryContainer
        }
    }

    private var ink: Color {
        switch tone {
        case .lit:         Color.pebbles.onPrimary
        case .open:        Color.pebbles.onSurface
        case .faded, .add: Color.pebbles.onSurfaceVariant
        case .count:       Color.pebbles.onPrimaryContainer
        }
    }
}

extension MomentAudience {
    var face: FaceShape {
        switch self {
        case .secret: .me
        case .people: .person
        case .connections: .connections
        case .public: .everyone
        }
    }
}

/// A person's hexagon, with the sign they wear, or a figure without one.
struct PersonFace: View {
    let connection: Connection?
    let tone: FaceTone
    var side: CGFloat = 50
    var isStacked = false

    var body: some View {
        FaceMark(shape: .person, tone: tone, side: side, isStacked: isStacked) { ink, size in
            if let glyph = connection?.peer.glyph {
                // A sign is drawn for a stone: at this size its line would be a
                // hairline beside the lock and the globe.
                let side = size * 1.25
                GlyphThumbnail(strokes: glyph.strokes.map { GlyphStroke(d: $0.d, width: max($0.width, 1.6 * 200 / side)) },
                               side: side, strokeColor: ink)
            } else {
                PbblsGlyphView(.person, size: size, style: AnyShapeStyle(ink))
            }
        }
    }
}

/// Me, Connections or Public.
struct LevelFace: View {
    let level: MomentAudience
    let isOn: Bool
    var side: CGFloat = 50

    var body: some View {
        FaceMark(shape: level.face, tone: isOn ? .lit : .open, side: side) { ink, size in
            PbblsGlyphView(level.glyph, size: size, style: AnyShapeStyle(ink))
        }
    }
}

/// "+5", at the end of a stack.
struct CountFace: View {
    let more: Int
    var side: CGFloat = 50

    var body: some View {
        FaceMark(shape: .person, tone: .count, side: side, isStacked: true) { ink, size in
            Text(verbatim: "+\(more)").font(.system(size: size * 0.72, weight: .semibold)).foregroundStyle(ink)
        }
    }
}
